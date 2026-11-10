"""Cancellation and deadline tests at the ASGI and raw Responses transport boundaries."""
import asyncio
from dataclasses import replace
import json

import httpx
import pytest

from app.rag_chat import pipeline
from app.rag_chat.errors import ChatFailure
from app.rag_chat.proof import citation
from app.services.claude_service import call_claude
from app.rag_chat.retrieval import get_index
from app.routers.chat import ChatStream
from app.server_config import load_settings
from app.services.openai_service import MODEL

MID='00000000-0000-4000-8000-000000000002'


@pytest.mark.parametrize('phase',['before','after'])
@pytest.mark.parametrize('condition',['disconnect','timeout','stalled_error','disconnect_reporting'])
def test_release_resources(phase,condition,monkeypatch):
    async def run():
        closed=asyncio.Event()
        ready=asyncio.Event()
        incoming=asyncio.Queue()
        messages=[]
        await incoming.put({'type':'http.request','body':b'{"question":"value"}'})
        async def answer(q):
            try:
                if phase=='after':
                    yield 'claim',{'seq':1}
                ready.set()
                if condition in ('stalled_error','disconnect_reporting'): raise ChatFailure('GENERATION_FAILED')
                await asyncio.Future()
            finally: closed.set()
        async def send(msg):
            if condition in ('stalled_error','disconnect_reporting') and (msg.get('status')==502 or b'event: error' in msg.get('body',b'')):
                await asyncio.Future()
            messages.append(msg)
        monkeypatch.setattr(pipeline,'answer',answer)
        scope={'type':'http','method':'POST','path':'/ai/chat','headers':[
               (b'content-type',b'application/json'),(b'x-request-id',MID.encode()),(b'x-request-timeout-ms',b'10000' if condition=='disconnect_reporting' else b'100')]}
        job=asyncio.create_task(ChatStream()(scope,incoming.get,send))
        await asyncio.wait_for(ready.wait(),.5)
        if condition in ('disconnect','disconnect_reporting'): await incoming.put({'type':'http.disconnect'})
        await asyncio.wait_for(job,.5)
        assert closed.is_set()
        if condition=='timeout':
            if phase=='after':
                assert b'"code":"CHAT_TIMEOUT"' in messages[-1]['body'] and b'"lastSeq":1' in messages[-1]['body']
            else: assert messages[0]['status']==504
        if condition=='disconnect':
            assert not any(b'event: done' in m.get('body',b'') or b'event: error' in m.get('body',b'') for m in messages)
    asyncio.run(run())


@pytest.mark.parametrize('fault',['incomplete_message','incomplete_response','truncated_frame','forged_completion','annotations','over_budget'])
def test_provider_completion(fault):
    async def run():
        settings=replace(load_settings(),claude_mock=False,llm_provider='openai',openai_api_key='unit-test')
        calls=[]
        def handle(req):
            calls.append(req.url.path)
            if calls==['/v1/responses/input_tokens']:
                return httpx.Response(200,json={'object':'response.input_tokens','input_tokens':6001 if fault=='over_budget' else 2})
            body={'id':'r','model':MODEL}
            content={'type':'output_text','text':'abc','annotations':[]}
            msg={'id':'m','type':'message','role':'assistant','status':'completed','content':[content]}
            completed={**body,'status':'completed','output':[msg]}
            if fault=='incomplete_message': msg['status']='incomplete'
            if fault=='incomplete_response': completed['incomplete_details']={'reason':'max_output_tokens'}
            if fault=='forged_completion': content['text']='def'
            if fault=='annotations': content['annotations']=[{'type':'url_citation'}]
            packets=[{'type':'response.created','response':body},{'type':'response.output_text.delta','output_index':0,
                     'content_index':0,'item_id':'m','delta':'abc'},{'type':'response.completed','response':completed}]
            data=''.join('data: '+json.dumps(v)+'\n\n' for v in packets)
            return httpx.Response(200,content=data[:-1] if fault=='truncated_frame' else data,
                                  headers={'content-type':'text/event-stream'})
        payload=dict(model=MODEL,instructions='test',input='test',text={},reasoning={})
        with pytest.raises(ChatFailure) as error:
            source = await call_claude("",settings=settings,chat_payload=payload,transport=httpx.MockTransport(handle))
            async for _ in source: pass
        assert error.value.code==('INPUT_LIMIT_EXCEEDED' if fault=='over_budget' else 'GENERATION_FAILED')
        assert calls==(['/v1/responses/input_tokens'] if fault=='over_budget' else ['/v1/responses/input_tokens','/v1/responses'])
    asyncio.run(run())


def test_invalid_source_interval():
    idx=get_index()
    e=next(iter(idx.originals.values()))
    with pytest.raises(ChatFailure):
        citation(replace(e,start=e.start+1),e.text,idx)


def test_personal_lookup_never_calls_model(monkeypatch):
    from fastapi.testclient import TestClient
    from app.main import app
    def forbidden(*args,**kwargs): pytest.fail('personal lookup reached provider')
    monkeypatch.setattr(pipeline.claude_service,'call_claude',forbidden)
    r=TestClient(app).post('/ai/chat',json={'question':'내 계정에 저장된 식사 기록을 보여 주세요.'},
                          headers={'X-Request-Id':MID,'X-Request-Timeout-Ms':'3000'})
    assert r.status_code==200 and '"status":"out_of_scope"' in r.text


def test_prompt_stays_frozen_and_manifest_must_be_complete(monkeypatch):
    from pathlib import Path
    from app.rag_chat.request import instructions
    idx=get_index()
    prompt=instructions()
    read=Path.read_text
    monkeypatch.setattr(Path,'read_text',lambda p,*a,**kw:'changed' if p.name=='instructions.txt' else read(p,*a,**kw))
    q='식사 일기에 무엇을 기록하나요?'
    assert idx.route(q,idx.retrieve(q))[2]['instructions']==prompt
    read_bytes=Path.read_bytes
    monkeypatch.setattr(Path,'read_bytes',lambda p:b'{}' if p.name=='manifest.json' else read_bytes(p))
    get_index.cache_clear()
    with pytest.raises(ChatFailure) as error:
        get_index()
    assert error.value.code=='RAG_NOT_READY'


def test_openapi_matches_http_boundary():
    from app.main import app
    from pathlib import Path
    schema=app.openapi()
    checked_in=json.loads((Path(__file__).resolve().parents[2]/'contracts'/'ai-openapi.json').read_bytes())
    assert schema==checked_in
    responses=schema['paths']['/ai/chat']['post']['responses']
    assert set(responses['200']['content'])=={'text/event-stream'}
    assert all(set(r['content'])=={'application/json'} for code,r in responses.items() if code!='200')


def test_unknown_proof_rule_uses_no_provider(monkeypatch):
    from fastapi.testclient import TestClient
    from app.main import app
    def forbidden(*args,**kwargs): pytest.fail('unverifiable intent reached provider')
    monkeypatch.setattr(pipeline.claude_service,'call_claude',forbidden)
    r=TestClient(app).post('/ai/chat',json={'question':'영양표의 글씨 크기와 제품 가격의 관계를 알려 주세요.'},
                          headers={'X-Request-Id':MID,'X-Request-Timeout-Ms':'3000'})
    assert r.status_code==200 and '"status":"insufficient_evidence"' in r.text and 'event: claim' not in r.text
