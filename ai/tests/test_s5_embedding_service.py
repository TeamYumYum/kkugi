import asyncio
from dataclasses import replace
import json
from pathlib import Path
from uuid import uuid4

import httpx
import pytest
from fastapi.testclient import TestClient

from app.main import app
from app.server_config import load_settings
from app.rag_chat.errors import ChatFailure
from app.rag_chat.direct import engine, embedding
from app.rag_chat.direct.verification import MODEL
from app.services import claude_service

from unified_helpers import HITS, QUESTION, OBJ, root, completion, consume, packet, chunk
from app.rag_chat.direct.response import calculation as validate_calculation


def live(monkeypatch):
    monkeypatch.setenv('CLAUDE_MOCK','false')
    monkeypatch.setenv('LLM_PROVIDER','openai')
    monkeypatch.setenv('OPENAI_API_KEY','test-placeholder')


def post(question=QUESTION, budget=120000):
    return TestClient(app).post('/ai/chat',json={'question':question},headers={
        'X-Request-Id':str(uuid4()),'X-Request-Timeout-Ms':str(budget),'Accept':'text/event-stream'})


def test_actual_route_embeds_and_generates_exactly_once(monkeypatch):
    live(monkeypatch)
    calls=[]
    class Index:
        version='test-index'
        def retrieve(self,q):
            calls.append(('embedding',q))
            return HITS
    monkeypatch.setattr(engine,'get_embedding_index',lambda:Index())
    original=claude_service.call_claude
    def respond(request):
        calls.append(('provider', request.url.path))
        payload=json.loads(request.content)
        assert payload['model']==MODEL and payload['max_completion_tokens']==650
        assert json.loads(payload['messages'][1]['content'])['question']==QUESTION
        return httpx.Response(200,content=completion(),headers={'content-type':'text/event-stream'})
    async def gateway(*args,**kwargs):
        return await original(*args,**kwargs,transport=httpx.MockTransport(respond))
    monkeypatch.setattr(claude_service,'call_claude',gateway)
    response=post()
    assert response.status_code==200 and '30g입니다' in response.text
    assert calls==[('embedding',QUESTION),('provider','/v1/chat/completions')]
    assert response.text.count('event: done')==1 and response.text.count('event: claim')==1
    assert 'test-index' in response.text and HITS[0]['text'] in response.text


@pytest.mark.parametrize('bad',[
    {**OBJ,'expression':'31'}, {**OBJ,'refs':[6]}, {**OBJ,'refs':[True]},
    {**OBJ,'missing':['공백 미측정']}, {**OBJ,'need':'추가 질문'},
    {**OBJ,'basis':'bad'}, {**OBJ,'unit':'mL'}, {**OBJ,'refs':[]}])
def test_ungrounded_or_inconsistent_outputs_blocked(bad):
    with pytest.raises((ValueError,KeyError)):
        validate_calculation(QUESTION,bad,HITS)


def test_missing_assets_and_retired_key_never_enable_local_generation(monkeypatch):
    live(monkeypatch)
    monkeypatch.setenv('S5_LOCAL_MODEL_KEY','retired-placeholder')
    assert not hasattr(load_settings(),'s5_local_model_key')
    response=post()
    assert response.status_code==503 and response.json()['code']=='RAG_NOT_READY'


def test_mock_never_loads_embedding_or_calls_provider(monkeypatch):
    def fail(*args,**kwargs):
        pytest.fail('mock called a live component')
    monkeypatch.setattr(engine,'get_embedding_index',fail)
    assert post().status_code==200


def test_provider_failure_is_single_call_and_sanitized(monkeypatch):
    live(monkeypatch)
    calls=[]
    def respond(request):
        calls.append(request.url.path)
        return httpx.Response(429,json={'error':'private provider diagnostics'})
    with pytest.raises(ChatFailure) as error:
        asyncio.run(consume(claude_service.call_claude('',verified_chat_request=engine.request(QUESTION,HITS),
            transport=httpx.MockTransport(respond))))
    assert error.value.code=='GENERATION_FAILED' and calls==['/v1/chat/completions']
    assert 'private' not in error.value.message


@pytest.mark.parametrize('fault',['model','truncated','refusal','missing_done','extra_after_done'])
def test_wrong_model_truncated_or_refused_completion_rejected(monkeypatch,fault):
    live(monkeypatch)
    body=chunk(json.dumps(root(calculation=OBJ),ensure_ascii=False))
    finish=chunk(reason='stop')
    if fault=='model': body['model']='another-model'
    if fault=='truncated': finish['choices'][0]['finish_reason']='length'
    if fault=='refusal': body['choices'][0]['delta']['refusal']='refused'
    data=packet(body)+packet(finish)
    if fault!='missing_done': data+=packet('[DONE]')
    if fault=='extra_after_done': data+=packet(chunk('extra'))
    with pytest.raises(ChatFailure):
        asyncio.run(consume(claude_service.call_claude('',verified_chat_request=engine.request(QUESTION,HITS),
            transport=httpx.MockTransport(lambda _:httpx.Response(200,content=data,
                headers={'content-type':'text/event-stream'})))))


def test_deadline_cancels_pending_single_generation(monkeypatch):
    live(monkeypatch)
    class Index:
        version='test'
        def retrieve(self,q): return HITS
    cancelled=[]
    monkeypatch.setattr(engine,'get_embedding_index',lambda:Index())
    async def gateway(*args,**kwargs):
        try:
            await asyncio.sleep(5)
        finally:
            cancelled.append(True)
    monkeypatch.setattr(claude_service,'call_claude',gateway)
    response=post(budget=80)
    assert response.status_code==504 and response.json()['code']=='CHAT_TIMEOUT'
    assert cancelled==[True]


def test_runtime_has_no_active_local_generator_imports():
    folder=Path(engine.__file__).parents[1]
    assert not (folder/'local').exists()
    for path in folder.rglob('*.py'):
        source=path.read_text(encoding='utf8')
        assert 'local_chat_request' not in source and '.local.engine' not in source
    assert 'local_chat_request' not in Path(claude_service.__file__).read_text(encoding='utf8')


def test_embedding_corruption_fails_closed(tmp_path):
    (tmp_path/'manifest.json').write_text('{}',encoding='utf8')
    with pytest.raises(ValueError):
        embedding.EmbeddingIndex(tmp_path)


def test_cancellation_reaches_pending_provider_transport(monkeypatch):
    live(monkeypatch)
    async def scenario():
        entered=asyncio.Event()
        closed=asyncio.Event()
        async def respond(request):
            entered.set()
            try:
                await asyncio.sleep(5)
            finally:
                closed.set()
        task=asyncio.create_task(consume(claude_service.call_claude('',
            verified_chat_request=engine.request(QUESTION,HITS),transport=httpx.MockTransport(respond))))
        await asyncio.wait_for(entered.wait(),1)
        task.cancel()
        with pytest.raises(asyncio.CancelledError):
            await task
        assert closed.is_set()
    asyncio.run(scenario())


def test_long_question_windows_preserve_every_content_token():
    import numpy as np
    recorded=[]
    class Tokens:
        ids=[]
    class Tokenizer:
        def encode(self,text,**kwargs):
            result=Tokens()
            result.ids=[0,*range(10,1210),2] if not kwargs else [41,1294,12]
            return result
    class Session:
        def run(self,names,feed):
            ids=feed['input_ids'][0].tolist()
            assert len(ids)<=512 and ids[0]==0 and ids[-1]==2
            recorded.extend(ids[4:-1])
            return [np.ones((1,384),dtype=np.float32)]
    index=embedding.EmbeddingIndex.__new__(embedding.EmbeddingIndex)
    index.tokenizer=Tokenizer()
    index.session=Session()
    assert np.isfinite(index.encode('긴 질문')).all()
    assert recorded==list(range(10,1210))
