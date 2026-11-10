import asyncio
import json
from dataclasses import replace
from uuid import uuid4

import httpx
import pytest
from fastapi.testclient import TestClient

from app.main import app
from app.server_config import load_settings
from app.services import claude_service
from app.rag_chat.local import semantic,repair,engine

QUESTION='영화 보기 전 물통에 370mL가 있었고 끝난 뒤 200mL가 남았어. 중간에 화분에 준 20mL 말고 영화 동안 내가 마신 양은 얼마야?'
ANSWER=dict(status='answered',text='영화 동안 마신 양은 370 - 200 - 20 = 150mL입니다.',
            arithmetic=[dict(expression='370-200-20',value='150')],refs=[1,2])

def headers():
    return {'X-Request-Id':str(uuid4()),'X-Request-Timeout-Ms':'120000','Accept':'text/event-stream'}

def test_optional_key_hidden_and_default_disabled(monkeypatch):
    assert not load_settings().s5_local_model_key
    monkeypatch.setenv('S5_LOCAL_MODEL_KEY','local-secret-test')
    settings=load_settings()
    assert settings.s5_local_model_key=='local-secret-test'
    assert 'local-secret-test' not in repr(settings)

def test_infer_uses_gateway_and_pinned_request(monkeypatch):
    captured=[]
    def handler(request):
        captured.append(request)
        return httpx.Response(200,json={'choices':[{'finish_reason':'stop','message':{'content':json.dumps(ANSWER)}}],'usage':{}})
    settings=replace(load_settings(),s5_local_model_key='local-secret-test',claude_mock=False)
    real=claude_service.call_claude
    async def gateway(prompt,**kwargs):
        return await real(prompt,**kwargs,settings=settings,transport=httpx.MockTransport(handler))
    monkeypatch.setattr(claude_service,'call_claude',gateway)
    result,_=asyncio.run(semantic.infer('system',{'question':QUESTION}))
    assert result==ANSWER and len(captured)==1
    request=captured[0];body=json.loads(request.content)
    assert str(request.url)=='http://127.0.0.1:18957/v1/chat/completions'
    assert request.headers['Authorization']=='Bearer local-secret-test'
    assert (body['model'],body['temperature'],body['seed'],body['max_tokens'])==('s5-local',0,1749,1900)
    assert body['cache_prompt'] is False and body['stream'] is False
    assert body['response_format']['json_schema']['schema']==semantic.SCHEMA

def test_local_profile_does_not_call_paid_chat_provider(monkeypatch):
    settings=replace(load_settings(),s5_local_model_key='local-secret-test',claude_mock=False)
    def no_network(request):raise AssertionError('paid or local model transport must not run for a reviewed deterministic intent')
    async def collect():
        source=await claude_service.call_claude('',settings=settings,transport=httpx.MockTransport(no_network),
            chat_payload={},chat_mock={'status':'insufficient_evidence','claims':[],'clarification':'확인해 주세요.'})
        return ''.join([part async for part in source])
    assert json.loads(asyncio.run(collect()))['result']['status']=='insufficient_evidence'

@pytest.mark.parametrize('status,body',[(401,{'detail':'local-secret-test'}),(500,{'detail':'local-secret-test'})])
def test_local_failure_sanitized_without_fallback(status,body):
    settings=replace(load_settings(),s5_local_model_key='local-secret-test')
    async def go():
        await claude_service.call_claude('',settings=settings,local_chat_request={'model':'s5-local','stream':False,'cache_prompt':False},
            transport=httpx.MockTransport(lambda request:httpx.Response(status,json=body)))
    with pytest.raises(Exception) as caught:asyncio.run(go())
    assert caught.value.code=='GENERATION_FAILED' and 'local-secret-test' not in str(caught.value)

def test_provider_cancellation_closes_connection():
    class Waiting(httpx.AsyncBaseTransport):
        def __init__(self):self.started=asyncio.Event();self.cancelled=False;self.closed=False
        async def handle_async_request(self,request):
            self.started.set()
            try:await asyncio.Event().wait()
            except asyncio.CancelledError:self.cancelled=True;raise
        async def aclose(self):self.closed=True
    async def go():
        transport=Waiting();settings=replace(load_settings(),s5_local_model_key='local-secret-test')
        task=asyncio.create_task(claude_service.call_claude('',settings=settings,transport=transport,
            local_chat_request={'model':'s5-local','stream':False,'cache_prompt':False}))
        await asyncio.wait_for(transport.started.wait(),1)
        task.cancel()
        with pytest.raises(asyncio.CancelledError):await task
        assert transport.cancelled and transport.closed
    asyncio.run(go())

@pytest.mark.parametrize('body',[{}, {'choices':[]}, {'choices':[{'finish_reason':'stop','message':{'content':123}}]}])
def test_malformed_local_completion_is_provider_error(body):
    settings=replace(load_settings(),s5_local_model_key='local-secret-test')
    async def go():
        await claude_service.call_claude('',settings=settings,local_chat_request={'model':'s5-local','stream':False,'cache_prompt':False},
            transport=httpx.MockTransport(lambda request:httpx.Response(200,json=body)))
    with pytest.raises(Exception) as caught:asyncio.run(go())
    assert caught.value.code=='GENERATION_FAILED'

def test_api_local_frames_and_citations(monkeypatch):
    monkeypatch.setenv('S5_LOCAL_MODEL_KEY','local-secret-test')
    calls=[]
    async def infer(system,payload):calls.append(payload);return dict(ANSWER),{}
    monkeypatch.setattr(semantic,'infer',infer)
    monkeypatch.setattr(repair,'infer',infer)
    response=TestClient(app).post('/ai/chat',headers=headers(),json={'question':QUESTION})
    assert response.status_code==200,response.text
    frames=[(s.splitlines()[0][7:],json.loads(s.splitlines()[1][6:])) for s in response.text.strip().split('\n\n')]
    assert [kind for kind,_ in frames]==['claim','done']
    assert frames[0][1]['seq']==1 and frames[0][1]['citations']
    assert frames[-1][1]['status']=='answered' and frames[-1][1]['claimCount']==1
    assert len(calls)==2

def test_api_provider_failure_before_sse_headers(monkeypatch):
    from app.rag_chat.errors import ChatFailure
    monkeypatch.setenv('S5_LOCAL_MODEL_KEY','local-secret-test')
    async def failed(*args):raise ChatFailure('GENERATION_FAILED')
    monkeypatch.setattr(semantic,'infer',failed)
    response=TestClient(app).post('/ai/chat',headers=headers(),json={'question':QUESTION})
    assert response.status_code==502 and response.json()['code']=='GENERATION_FAILED'
    assert 'text/event-stream' not in response.headers.get('content-type','')

def test_api_unrecovered_validation_is_error(monkeypatch):
    monkeypatch.setenv('S5_LOCAL_MODEL_KEY','local-secret-test')
    async def invalid(*args):return dict(ANSWER,arithmetic=[dict(expression='1+1',value='9')]),{}
    monkeypatch.setattr(semantic,'infer',invalid);monkeypatch.setattr(repair,'infer',invalid)
    response=TestClient(app).post('/ai/chat',headers=headers(),json={'question':QUESTION})
    assert response.status_code==502 and response.json()['code']=='ANSWER_VALIDATION_FAILED'

def test_api_deadline_cancels_local_producer(monkeypatch):
    monkeypatch.setenv('S5_LOCAL_MODEL_KEY','local-secret-test')
    cancelled=[]
    async def slow(*args):
        try:await asyncio.sleep(20)
        except asyncio.CancelledError:cancelled.append(True);raise
    monkeypatch.setattr(semantic,'infer',slow)
    h=headers();h['X-Request-Timeout-Ms']='40'
    response=TestClient(app).post('/ai/chat',headers=h,json={'question':QUESTION})
    assert response.status_code==504 and response.json()['code']=='CHAT_TIMEOUT'
    assert cancelled
