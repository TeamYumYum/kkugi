"""Historical pre-integration baseline, plus immutable approval guard checks."""
import asyncio
import hashlib
import importlib.util
import json
import os
import socket
import subprocess
import sys
import urllib.request
from contextlib import contextmanager
from dataclasses import replace
from decimal import Decimal
from pathlib import Path

import httpx
import pytest

import ai.app
from ai.app.services.openai_service import Client, MODEL, OpenAIError
from ml.rag_generation import run_openai as base
from ml.rag_generation.ledger import Ledger
from ml.rag_improvement_v10 import experiment as runner
from ml.rag_improvement_v10 import constrained

ROOT = Path(__file__).resolve().parents[3]
BASELINE_COMMIT = 'a6f179b848e88f4d5320ff247dabfbdb6e9eb311'
ENV_NAMES = ('CLAUDE_MOCK','GMS_API_KEY','GMS_BASE_URL','CLAUDE_MODEL','ANTHROPIC_VERSION',
    'LLM_PROVIDER','OPENAI_API_KEY','OPENAI_MODEL','OPENAI_BASE_URL','MLFLOW_TRACKING_URI',
    'MODEL_CACHE_DIR','VISION_MODEL_NAME','VISION_MODEL_STAGE')


def pytest_sessionstart(session):
    """With -p, keep guards active between fixtures and during SDK cleanup too."""
    os.environ['MLFLOW_DISABLE_TELEMETRY']='true'
    patch=pytest.MonkeyPatch()
    stats=dict(external_transmissions=0,blocked_attempts=0,telemetry_disabled=True)
    session.config._rag_offline_stats=stats
    session.config._rag_process_patch=patch  # Retained until the test process exits.
    def deny(*args,**kwargs):
        stats['blocked_attempts']+=1
        raise AssertionError('real_network_forbidden')
    async def deny_async(*args,**kwargs):return deny()
    patch.setattr(httpx.HTTPTransport,'handle_request',deny)
    patch.setattr(httpx.AsyncHTTPTransport,'handle_async_request',deny_async)
    patch.setattr(urllib.request,'urlopen',deny)
    patch.setattr(socket,'create_connection',deny)
    resolve=socket.getaddrinfo;connect=socket.socket.connect;connect_ex=socket.socket.connect_ex
    local={'127.0.0.1','::1','localhost',None}
    def dns(host,*args,**kwargs):
        if host not in local:deny()
        return resolve(host,*args,**kwargs)
    def connection(sock,destination):
        if destination[0] not in local:deny()
        return connect(sock,destination)
    def connection_ex(sock,destination):
        if destination[0] not in local:deny()
        return connect_ex(sock,destination)
    patch.setattr(socket,'getaddrinfo',dns)
    patch.setattr(socket.socket,'connect',connection)
    patch.setattr(socket.socket,'connect_ex',connection_ex)


def pytest_sessionfinish(session,exitstatus):
    stats=getattr(session.config,'_rag_offline_stats',None)
    folder=session.config.option.basetemp
    if stats is not None and folder:
        path=Path(folder)/'offline-network-audit.json';path.parent.mkdir(parents=True,exist_ok=True)
        path.write_text(json.dumps(dict(stats,pytest_exitstatus=exitstatus),indent=2),encoding='utf-8')


@pytest.fixture(scope='session')
def snapshot(tmp_path_factory):
    # This suite records the former differences. Current integration has positive tests.
    commit = BASELINE_COMMIT
    folder = tmp_path_factory.mktemp('latest-config-snapshot')
    sources = {}
    for name in ('ai/app/config.py','ai/app/services/claude_service.py','ai/.env.example','ai/AGENTS.md'):
        raw = subprocess.check_output(['git','show',f'{commit}:{name}'],cwd=ROOT)
        target = folder/name; target.parent.mkdir(parents=True,exist_ok=True); target.write_bytes(raw)
        sources[name] = hashlib.sha256(raw).hexdigest()
    (folder/'manifest.json').write_text(json.dumps(dict(commit=commit,files=sources),indent=2),encoding='utf-8')
    return folder,commit


def load_module(name,path,monkeypatch):
    spec=importlib.util.spec_from_file_location(name,path)
    module=importlib.util.module_from_spec(spec)
    monkeypatch.setitem(sys.modules,name,module); spec.loader.exec_module(module)
    return module


@pytest.fixture(autouse=True)
def offline(monkeypatch,tmp_path,request):
    for name in ENV_NAMES:monkeypatch.delenv(name,raising=False)
    monkeypatch.setenv('CLAUDE_MOCK','true')
    monkeypatch.setenv('MODEL_CACHE_DIR',str(tmp_path/'model-cache'))
    blocked=[]
    def deny(*args,**kwargs):
        stats=getattr(request.config,'_rag_offline_stats',None)
        if stats is not None:stats['blocked_attempts']+=1
        blocked.append('network'); raise AssertionError('real_network_forbidden')
    async def deny_async(*args,**kwargs):return deny()
    monkeypatch.setattr(httpx.HTTPTransport,'handle_request',deny)
    monkeypatch.setattr(httpx.AsyncHTTPTransport,'handle_async_request',deny_async)
    monkeypatch.setattr(urllib.request,'urlopen',deny)
    monkeypatch.setattr(socket,'create_connection',deny)
    # Windows asyncio may create a loopback socket pair. Remote DNS/connect is forbidden.
    resolve=socket.getaddrinfo; connect=socket.socket.connect; connect_ex=socket.socket.connect_ex
    local={'127.0.0.1','::1','localhost',None}
    def address(host):
        if host not in local:deny()
    def guarded_dns(host,*args,**kwargs):address(host); return resolve(host,*args,**kwargs)
    def guarded_connect(sock,destination):address(destination[0]); return connect(sock,destination)
    def guarded_connect_ex(sock,destination):address(destination[0]); return connect_ex(sock,destination)
    monkeypatch.setattr(socket,'getaddrinfo',guarded_dns)
    monkeypatch.setattr(socket.socket,'connect',guarded_connect)
    monkeypatch.setattr(socket.socket,'connect_ex',guarded_connect_ex)
    yield blocked


@pytest.fixture
def latest(snapshot,monkeypatch):
    config=load_module('_rag_compat_latest_config',snapshot[0]/'ai/app/config.py',monkeypatch)
    monkeypatch.setitem(sys.modules,'app',ai.app)
    monkeypatch.setitem(sys.modules,'app.config',config)
    monkeypatch.setitem(sys.modules,'ai.app.config',config)
    monkeypatch.setattr(ai.app,'config',config,raising=False)
    return config


@pytest.fixture
def provider(latest,snapshot,monkeypatch):
    return load_module('_rag_compat_latest_provider',snapshot[0]/'ai/app/services/claude_service.py',monkeypatch)


def approved_settings(latest):
    return replace(latest.load_settings(),openai_api_key='synthetic-rag-key',openai_model=MODEL)


def fake_response(value,serial):
    return dict(id=f'synthetic-{serial}',model=MODEL,service_tier='default',status='completed',
        error=None,incomplete_details=None,usage=dict(input_tokens=100,output_tokens=20,total_tokens=120),
        output=[dict(type='message',role='assistant',status='completed',content=[
            dict(type='output_text',text=json.dumps(value,ensure_ascii=False),annotations=[])])])


def mock_responses(calls):
    def handle(request):
        value=json.loads(request.content);calls.append((str(request.url),value))
        assert request.url.host=='api.openai.com'
        assert value['model']==MODEL and value['reasoning']=={'effort':'none'}
        if request.url.path.endswith('/input_tokens'):
            return httpx.Response(200,json=dict(object='response.input_tokens',input_tokens=100))
        assert request.url.path=='/v1/responses' and value['store'] is False
        properties=value['text']['format']['schema']['properties']
        if 'plan' in properties:
            ids=properties['plan']['anyOf'][0]['properties']['support_ids']['items']['enum']
            output=dict(plan=dict(status='answered',task_kind='concept',requested_result='A concept',
                completed_result='A supported definition.',missing_inputs=[],relation='all_required',support_ids=[ids[0]]))
        else:
            ids=properties['result']['anyOf'][0]['properties']['claims']['items']['properties']['citation_ids']['items']['enum']
            output=dict(result=dict(status='answered',claims=[dict(text='A supported definition.',citation_ids=[ids[0]])],clarification=''))
        return httpx.Response(200,json=fake_response(output,len(calls)))
    return httpx.MockTransport(handle)


def test_latest_defaults_are_rejected_by_rag_without_explicit_pin(latest,offline):
    s=latest.load_settings()
    assert s.openai_model=='gpt-4.1-mini' and s.llm_provider=='claude' and s.claude_mock
    with pytest.raises(OpenAIError,match='openai_configuration_required'):
        Client(replace(s,openai_api_key='synthetic-key'),transport=httpx.MockTransport(lambda _:None))
    assert offline==[]


def test_env_file_preserves_latest_fields_and_process_environment(latest,tmp_path,monkeypatch,offline):
    monkeypatch.setenv('OPENAI_MODEL','gpt-4.1-mini');monkeypatch.setenv('LLM_PROVIDER','openai')
    monkeypatch.setenv('OPENAI_BASE_URL','https://app-gateway.invalid/v1/')
    path=tmp_path/'synthetic.env'
    path.write_text(f'OPENAI_API_KEY=synthetic-rag-key\nOPENAI_MODEL={MODEL}\nLLM_PROVIDER=ignored\nOPENAI_BASE_URL=https://ignored.invalid\n',encoding='utf-8')
    s=base.settings_from_env(path)
    assert s.openai_model==MODEL and s.openai_api_key=='synthetic-rag-key'
    assert s.llm_provider=='openai' and s.openai_base_url=='https://app-gateway.invalid'
    assert latest.load_settings().openai_model=='gpt-4.1-mini'
    assert latest.load_settings().openai_api_key=='' and offline==[]


@pytest.mark.parametrize('name',['claude','openai','unknown-provider'])
def test_provider_does_not_enable_rag_live_access(latest,name,offline):
    s=replace(approved_settings(latest),llm_provider=name,claude_mock=True)
    with pytest.raises(OpenAIError,match='live_not_authorized'):Client(s)
    assert offline==[]


@pytest.mark.parametrize('model',['','gpt-4.1-mini'])
def test_model_guard_precedes_transport(latest,model,offline):
    s=replace(approved_settings(latest),openai_model=model)
    with pytest.raises(OpenAIError,match='openai_configuration_required'):Client(s,authorized=True)
    assert offline==[]


def test_missing_key_is_rejected_even_with_mock_transport(latest,offline):
    with pytest.raises(OpenAIError,match='openai_configuration_required'):
        Client(replace(approved_settings(latest),openai_api_key=''),transport=httpx.MockTransport(lambda _:None))
    assert offline==[]


def test_accidental_real_transport_is_blocked_locally(latest,offline):
    _,prompts,cases,artifact=runner.load_inputs(ROOT/'plans/s4-improvement-v2-review',ROOT/'plans/s4-generation-reviewed-v1')
    q=cases[0];ev=base.context(artifact,q['id'],q['question'])
    req=constrained.planner_for(q['question'],ev,prompts['O4']['planner_instructions'])
    with pytest.raises(OpenAIError,match='provider_request_failed'):
        asyncio.run(Client(approved_settings(latest),authorized=True).count(req))
    assert offline==['network']  # Transport rejected before DNS/socket/HTTP.


@pytest.mark.parametrize('provider_name',['claude','openai'])
def test_latest_server_mock_returns_without_transport(provider,latest,provider_name,offline):
    s=replace(latest.load_settings(),llm_provider=provider_name)
    text=asyncio.run(provider.call_claude('Synthetic prompt',settings=s))
    assert text==provider.MOCK_RESPONSE and offline==[]


def test_app_gateway_and_rag_responses_keep_distinct_protocols(provider,latest,offline):
    calls=[]
    def handle(request):
        payload=json.loads(request.content);calls.append((str(request.url),payload))
        assert request.url.path=='/v1/chat/completions'
        assert request.url.host=='app-gateway.invalid'
        assert payload['model']=='gpt-4.1-mini' and 'messages' in payload
        assert 'text' not in payload and 'input' not in payload
        return httpx.Response(200,json=dict(choices=[dict(message=dict(content='Synthetic app answer'))]))
    s=replace(latest.load_settings(),llm_provider='openai',claude_mock=False,
              openai_api_key='synthetic-app-key',openai_base_url='https://app-gateway.invalid')
    assert asyncio.run(provider.call_claude('Synthetic prompt',settings=s,transport=httpx.MockTransport(handle)))=='Synthetic app answer'
    assert len(calls)==1 and offline==[]


def test_current_direct_settings_constructor_is_not_latest_factory_contract(latest):
    # A recorded incompatibility, not permission to weaken old constructor tests.
    with pytest.raises(TypeError,match='llm_provider|openai_base_url'):
        latest.Settings(claude_mock=True,gms_api_key='',gms_base_url='',claude_model='mock',
            anthropic_version='mock',mlflow_tracking_uri='',vision_model_name='mock',
            vision_model_stage='mock',model_cache_dir='mock',openai_api_key='',openai_model=MODEL)


@pytest.mark.parametrize('test_name',[
    'test_openai_defaults_do_not_change_claude_mock','test_openai_secret_is_hidden_from_settings_repr'])
def test_original_rag_config_assertions_expose_latest_settings_gaps(latest,monkeypatch,test_name):
    original=load_module('_rag_compat_original_assertions',ROOT/'ai/tests/test_openai_config.py',monkeypatch)
    # Execute unchanged assertions against the snapshot and record their expected failure.
    with pytest.raises(AssertionError):getattr(original,test_name)(monkeypatch)


def test_config_source_change_keeps_frozen_approval_guard_closed(snapshot,monkeypatch):
    origin = json.loads((ROOT/'plans/frozen-rag-origin.json').read_text(encoding='utf-8'))
    original_bundle = Path(origin['root'])/'plans/s4-improvement-v10-live'
    # Prove the unchanged archive is valid first; a wrong bundle path must not pass this test.
    runner.verify(original_bundle)
    original_read=Path.read_text;config_path=(ROOT/'ai/app/config.py').resolve()
    latest_text=(snapshot[0]/'ai/app/config.py').read_text(encoding='utf-8')
    def read(path,*args,**kwargs):
        return latest_text if path.resolve()==config_path else original_read(path,*args,**kwargs)
    monkeypatch.setattr(Path,'read_text',read)
    with pytest.raises(ValueError,match='frozen_execution_changed'):
        runner.verify(original_bundle)


def test_full_mock_runner_accepts_latest_settings_without_real_services(latest,tmp_path,monkeypatch,offline):
    monkeypatch.setattr(runner,'registry',lambda:tmp_path/'registry')
    @contextmanager
    def pool():yield Ledger(tmp_path/'journal',budget=Decimal('3'),max_calls=74,max_counts=74)
    monkeypatch.setattr(runner,'pooled_ledger',pool)
    ap=tmp_path/'approval.json';ready=tmp_path/'readiness.json';bundle=tmp_path/'bundle'
    base.save(ap,base.read(ROOT/'plans/s4-improvement-v10-approval.json'))
    base.save(ready,base.read(ROOT/'plans/s4-improvement-v10-readiness.json'))
    runner.prepare(ROOT/'plans/s4-improvement-v2-review',ROOT/'plans/s4-generation-reviewed-v1',bundle,ap,ready)
    synthetic=tmp_path/'synthetic.env';synthetic.write_text(f'OPENAI_API_KEY=synthetic-rag-key\nOPENAI_MODEL={MODEL}\n',encoding='utf-8')
    monkeypatch.setenv('OPENAI_BASE_URL','https://app-gateway.invalid/v1')
    monkeypatch.setenv('LLM_PROVIDER','openai')
    calls=[];settings=base.settings_from_env(synthetic)
    assert isinstance(settings,latest.Settings)
    assert settings.openai_base_url=='https://app-gateway.invalid'
    result=runner.run(bundle,'diagnostic',settings=settings,transport=mock_responses(calls))
    assert not result['aborted'] and result['mode']=='mock' and len(result['rows'])==36
    assert result['generation_attempts']==result['count_attempts']==60 and len(calls)==120
    assert sum(len(x['model_steps']) for x in result['rows'])==60
    for index in range(0,len(calls),2):
        count_body=calls[index][1];body=calls[index+1][1]
        assert {k:body[k] for k in count_body}==count_body
    assert offline==[]
