import asyncio
from dataclasses import replace
import hashlib
import json
from pathlib import Path
from uuid import uuid4

from fastapi.testclient import TestClient
import pytest

from app.main import app
from app.rag_chat import pipeline
from app.rag_chat.errors import ChatFailure
from app.rag_chat.proof import mock_answer, objective
from app.rag_chat.retrieval import get_index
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
    by_id={e.id:e for e in support}
    expected=row['answer']
    def check(response,actual):
        items=frames(response)
        prefix,last=items[:-1],items[-1]
        for n,(kind,claim) in enumerate(prefix,1):
            assert kind=='claim' and claim['seq']==n and claim['messageId']==HEADERS['X-Request-Id']
            if actual:
                assert claim['text']==expected['claims'][n-1]['text']
            for ref in claim['citations']:
                assert ref['quote'] in index.originals[ref['evidenceId']].text
                assert any(ref['quote'] in e.text for e in by_id.values())
                assert ref['version'] in {s.version for s in index.originals.values()}
                assert any(ref['quote'] in s.text and s.doc_id==ref['documentId'] and s.source_url==ref['sourceUrl']
                           for s in index.originals.values())
        if actual and row['id']=='GEN-V2-CHECK-08':
            assert last[0]=='error' and last[1]['code']=='ANSWER_VALIDATION_FAILED'
            assert last[1]['lastSeq']==len(prefix)
            return
        assert last[0]=='done' and last[1]['status']==row['expected_status']
        assert last[1]['claimCount']==len(prefix) and last[1]['pipelineVersion']==index.version
        if actual:
            assert len(prefix)==len(expected['claims']) and last[1]['clarification']==expected['clarification']
    check(post(q),not req)
    if req:
        async def replay(*args,**kwargs):
            async def deltas():
                raw=json.dumps({'result':expected},ensure_ascii=False)
                for offset in range(0,len(raw),23):
                    yield raw[offset:offset+23]
            return deltas()
        monkeypatch.setattr(pipeline.claude_service,'call_claude',replay)
        check(post(q),True)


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


def test_example_and_alternate_wording():
    for q in ('시간과 예산을 아끼려면 냉동 채소와 통조림 콩을 어떻게 활용할 수 있나요?',
              '식사 일기에 어떤 내용을 기록하나요?'):
        assert frames(post(q))[-1][1]['status']=='answered'


def test_tampered_snapshot(monkeypatch):
    get_index.cache_clear()
    read=Path.read_text
    monkeypatch.setattr(Path,'read_text',lambda p,*a,**kw:'changed' if p.name=='instructions.txt' else read(p,*a,**kw))
    try:
        r=post('질문')
        assert r.status_code==503 and r.json()['code']=='RAG_NOT_READY'
    finally:
        get_index.cache_clear()


@pytest.mark.parametrize('second',[True,False])
@pytest.mark.parametrize('fault',['unknown_id','wrong_source','causation','provider','timeout'])
def test_failure_boundary(fault,second,monkeypatch):
    q=CASES[0]['question']
    evidence=get_index().retrieve(q)
    first=mock_answer(objective(q),evidence)['claims'][0]
    bad=dict(first)
    if fault=='unknown_id': bad['citation_ids']=['invalid-id']
    if fault=='wrong_source': bad['citation_ids']=[next(e.id for e in evidence if first['text'] not in e.text)]
    if fault=='causation': bad['text']+=' 그래서 질병이 치료됩니다.'
    async def fake(*args,**kwargs):
        async def chunks():
            yield '{"result":{"status":"answered","claims":['
            if second: yield json.dumps(first)+','
            if fault=='provider': raise ChatFailure('GENERATION_FAILED')
            if fault=='timeout': raise TimeoutError()
            yield json.dumps(bad)
        return chunks()
    monkeypatch.setattr(pipeline.claude_service,'call_claude',fake)
    response=post(q)
    code={'provider':'GENERATION_FAILED','timeout':'CHAT_TIMEOUT'}.get(fault,'ANSWER_VALIDATION_FAILED')
    if second:
        items=frames(response)
        assert [k for k,_ in items]==['claim','error']
        assert items[1][1]['lastSeq']==1 and items[1][1]['code']==code
    else:
        assert response.status_code==(504 if fault=='timeout' else 502) and response.json()['code']==code
    assert '질병이 치료됩니다' not in response.text
