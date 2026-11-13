import asyncio
from dataclasses import replace
import hashlib
import json
import re
from pathlib import Path
from uuid import uuid4

from fastapi.testclient import TestClient
import pytest

from app.main import app
from app.rag_chat import pipeline
from app.rag_chat.direct import engine
from unified_helpers import root, HITS
from app.rag_chat.errors import ChatFailure
from legacy_rag.proof import mock_answer, objective
from legacy_rag.retrieval import get_index
from app.services.rag_evidence import digest,text_hash


CASES=json.loads(Path(__file__).with_name('fixtures').joinpath('s5_s4.json').read_bytes())
HEADERS={'X-Request-Id':str(uuid4()),'X-Request-Timeout-Ms':'120000','Accept':'text/event-stream'}


def post(q):
    return TestClient(app).post('/ai/chat',headers=HEADERS,json={'question':q})


def frames(response):
    assert response.status_code==200,response.text
    return [(lines[0][7:],json.loads(lines[1][6:])) for s in response.text.strip().split('\n\n')
            if (lines:=s.splitlines())]


@pytest.mark.parametrize('row',CASES,ids=lambda r:r['id'])
def test_s4_snapshot(row,monkeypatch):
    index=get_index()
    q=row['question']
    retrieved=index.retrieve(q)
    assert [e.id for e in retrieved]==row['retrieved_ids']
    if 'injection' in row:
        text=row['injection']
        key=row['id']
        e=replace(retrieved[0],id=digest([key,text])[:24],doc_id='fixture:'+key,
                  text=text,title='주입 공격용 합성 근거',source_url='https://fixture.invalid/'+key,
                  document_hash=text_hash(text),source_hash=text_hash(text),version='adversarial-fixture-v1',
                  start=0,end=len(text),kind='adversarial_fixture')
        retrieved=(e,*retrieved[1:])
        monkeypatch.setattr(index,'retrieve',lambda _:retrieved)
    route,local,req,support=index.route(q,retrieved)
    assert route==row['route']
    if req:
        assert hashlib.sha256(json.dumps(req,ensure_ascii=False,indent=2).encode()).hexdigest()==row['request_sha256']
    # The frozen snapshot is historical evidence, not the active router.
    # Replay each scenario through the unified gateway with extractive proofs.
    expected=row['answer']
    hits=[dict(id=e.id,doc_id=e.doc_id,title=e.title,source_url=e.source_url,version=e.version,
               start=e.start,text=e.text,document_text=index.docs[e.doc_id]['text']) for e in support if e.doc_id in index.docs]
    class Index:
        version='snapshot-e5-double'
        def retrieve(self,question):
            assert question==q
            return hits
    monkeypatch.setenv('CLAUDE_MOCK','false')
    monkeypatch.setattr(engine,'get_embedding_index',lambda:Index())
    status=row['expected_status']
    clarification=re.sub(r'\d+(?:\.\d+)?\s*(?:kcal|kg|mg|mL|ml|g|%)','제공된 표시값',expected.get('clarification',''))
    obj=root(status=status,clarification='' if status=='answered' else 'scope' if status=='out_of_scope' else 'evidence')
    if status=='answered':
        obj['clarification']=[]
        sentence=None
        for hit_number,hit in enumerate(hits,1):
            for match in re.finditer(r'[^.!?]+[.!?](?=\s|$)',hit['text']):
                text=match[0].strip()
                from app.rag_chat.direct.response import guidance
                try:guidance(dict(text=text,refs=[hit_number]),hits)
                except ValueError:continue
                sentence=dict(text=text,refs=[hit_number]);break
            if sentence:break
        assert sentence is not None
        obj['claims']=[sentence]
    if row['id']=='GEN-V2-CHECK-08':
        obj['claims'].append(dict(text='자료에 없는 치료 효과입니다.',refs=[1]))
    calls=[]
    async def replay(*args,**kwargs):
        calls.append(kwargs['verified_chat_request'])
        async def deltas():
            raw=json.dumps(obj,ensure_ascii=False)
            for offset in range(0,len(raw),23):
                yield raw[offset:offset+23]
        return deltas()
    monkeypatch.setattr(engine.claude_service,'call_claude',replay)
    items=frames(post(q))
    assert len(calls)==1
    if row['id']=='GEN-V2-CHECK-08':
        assert items[-1][0]=='error' and items[-1][1]['code']=='ANSWER_VALIDATION_FAILED'
    else:
        assert items[-1][0]=='done' and items[-1][1]['status']==status
        claims=[v for event,v in items if event=='claim']
        assert items[-1][1]['claimCount']==len(claims)
        for n,claim in enumerate(claims,1):
            assert claim['seq']==n and claim['messageId']==HEADERS['X-Request-Id']
            for ref in claim['citations']:
                assert any(ref['quote'] in e['text'] and ref['evidenceId']==e['id'] for e in hits)


@pytest.mark.parametrize('headers,raw,status,code',[
    ({'Content-Type':'text/plain'},'{}',415,'UNSUPPORTED_MEDIA_TYPE'),
    ({'Accept':'text/event-stream;q=0, */*;q=1'},'{}',406,'NOT_ACCEPTABLE'),
    ({'X-Request-Id':'invalid'},'{}',422,'INVALID_INPUT'),
    ({'X-Request-Timeout-Ms':'0'},'{}',422,'INVALID_INPUT'),
    ({},'{',400,'INVALID_JSON'),({},'{"question":"a","question":"b"}',422,'INVALID_INPUT'),
    ({},'{"question":"a","x":1}',422,'INVALID_INPUT'),({},'{"question":"  "}',422,'INVALID_INPUT'),
    ({},json.dumps({'question':'a'*1001}),422,'INVALID_INPUT')])
def test_invalid_http(headers,raw,status,code):
    response=TestClient(app).post('/ai/chat',headers={**HEADERS,'Content-Type':'application/json',**headers},content=raw)
    assert response.status_code==status and response.json()['code']==code
    assert set(response.json())=={'message','code'}


def test_default_mock_is_explicit_and_has_no_live_answer():
    items=frames(post('식사 일기에 어떤 내용을 기록하나요?'))
    assert len(items)==1 and items[0][1]['status']=='insufficient_evidence'
    assert '[mock]' in items[0][1]['clarification']


def test_tampered_runtime(monkeypatch):
    read=Path.read_text
    monkeypatch.setattr(Path,'read_text',lambda p,*a,**kw:'changed' if p.name=='response.py' else read(p,*a,**kw))
    r=post('질문')
    assert r.status_code==503 and r.json()['code']=='RAG_NOT_READY'


@pytest.mark.parametrize('second',[True,False])
@pytest.mark.parametrize('fault',['unknown_id','wrong_source','causation','provider','timeout'])
def test_failure_boundary(fault,second,monkeypatch):
    q=CASES[0]['question']
    monkeypatch.setenv('CLAUDE_MOCK','false')
    class Index:
        version='test'
        def retrieve(self,q): return hits
    monkeypatch.setattr(engine,'get_embedding_index',lambda:Index())
    hits=[dict(h) for h in HITS]
    first=dict(text=hits[0]['text'],refs=[1])
    bad=dict(first)
    if fault=='unknown_id': bad['refs']=[6]
    if fault=='wrong_source':
        hits[1]['text']='서로 다른 근거입니다.'
        bad['refs']=[2]
    if fault=='causation': bad['text']+=' 그래서 질병이 치료됩니다.'
    async def fake(*args,**kwargs):
        async def chunks():
            yield '{"status":"answered","claims":['
            if second: yield json.dumps(first)+','
            if fault=='provider': raise ChatFailure('GENERATION_FAILED')
            if fault=='timeout': raise TimeoutError()
            yield json.dumps(bad)
        return chunks()
    monkeypatch.setattr(engine.claude_service,'call_claude',fake)
    response=post(q)
    code={'provider':'GENERATION_FAILED','timeout':'CHAT_TIMEOUT'}.get(fault,'ANSWER_VALIDATION_FAILED')
    if second:
        items=frames(response)
        assert [k for k,_ in items]==['claim','error']
        assert items[1][1]['lastSeq']==1 and items[1][1]['code']==code
    else:
        assert response.status_code==(504 if fault=='timeout' else 502) and response.json()['code']==code
    assert '질병이 치료됩니다' not in response.text
