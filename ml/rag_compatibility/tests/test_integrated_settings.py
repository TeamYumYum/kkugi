"""Positive checks against the actually integrated server and frozen RAG factories."""
import asyncio
import importlib
import json
import sys
from dataclasses import replace
from pathlib import Path

import httpx
import pytest

from ai.app.services.openai_service import Client, MODEL, OpenAIError
from ml.rag_generation import run_openai as rag
from ml.rag_improvement_v10 import experiment as runner
from ml.rag_improvement_v10 import constrained
from ml.rag_compatibility.tests.test_latest_settings_integration import offline, mock_responses

ROOT = Path(__file__).resolve().parents[3]


@pytest.fixture
def integrated(monkeypatch):
    monkeypatch.syspath_prepend(str(ROOT/'ai'))
    server=importlib.import_module('app.server_config')
    legacy=importlib.import_module('ai.app.config')
    return server,legacy


def legacy_arguments():
    return dict(claude_mock=True,gms_api_key='',gms_base_url='',claude_model='synthetic-model',
        anthropic_version='synthetic-version',mlflow_tracking_uri='',vision_model_name='synthetic-vision',
        vision_model_stage='Production',model_cache_dir='synthetic-cache')


def test_integrated_factories_preserve_both_default_contracts(integrated,offline):
    server,legacy=integrated
    actual=server.load_settings();frozen=legacy.load_settings()
    assert actual.openai_model=='gpt-4.1-mini'
    assert frozen.openai_model==''
    assert actual.llm_provider=='claude' and actual.openai_base_url=='https://api.openai.com'
    assert actual.claude_mock is frozen.claude_mock is True
    assert offline==[]


@pytest.mark.parametrize('factory',['server','legacy'])
def test_integrated_settings_accept_original_constructor_arguments(integrated,factory):
    server,legacy=integrated
    cls=server.Settings if factory=='server' else legacy.Settings
    value=cls(**legacy_arguments())
    assert value.claude_mock and value.openai_api_key==''
    if factory=='server':
        assert value.llm_provider=='claude' and value.openai_base_url=='https://api.openai.com'
        assert value.openai_model=='gpt-4.1-mini'
    else:assert value.openai_model==''


def test_server_constructor_preserves_original_positional_order(integrated):
    server,_=integrated
    value=server.Settings(*legacy_arguments().values())
    assert value.gms_api_key=='' and value.anthropic_version=='synthetic-version'
    assert value.model_cache_dir=='synthetic-cache' and value.llm_provider=='claude'


def test_server_constructor_accepts_new_provider_fields(integrated):
    server,_=integrated
    value=server.Settings(**legacy_arguments(),llm_provider='openai',
        openai_base_url='https://app-gateway.invalid',openai_api_key='synthetic-key',openai_model='explicit-model')
    assert value.llm_provider=='openai' and value.openai_model=='explicit-model'


@pytest.mark.parametrize('factory',['server','legacy'])
def test_openai_key_repr_is_hidden_in_both_factories(integrated,monkeypatch,factory):
    server,legacy=integrated
    secret='synthetic-private-openai-key'
    monkeypatch.setenv('OPENAI_API_KEY',secret)
    module=server if factory=='server' else legacy
    assert secret not in repr(module.load_settings())
    assert secret not in repr(module.Settings(**legacy_arguments(),openai_api_key=secret))


def test_server_gms_key_repr_is_hidden(integrated,monkeypatch):
    server,_=integrated
    secret='synthetic-private-gms-key';monkeypatch.setenv('GMS_API_KEY',secret)
    assert secret not in repr(server.load_settings())


@pytest.mark.parametrize('module_name',[
    'app.model_loader','app.services.claude_service','app.services.last_meal_service',
    'app.services.weekly_report_service'])
def test_all_server_consumers_use_server_factory(integrated,module_name):
    server,_=integrated
    module=importlib.import_module(module_name)
    assert module.Settings is server.Settings
    assert module.load_settings is server.load_settings


def test_explicit_env_applies_to_both_without_changing_contract_defaults(integrated,monkeypatch):
    server,legacy=integrated
    monkeypatch.setenv('OPENAI_API_KEY','synthetic-key');monkeypatch.setenv('OPENAI_MODEL',MODEL)
    monkeypatch.setenv('LLM_PROVIDER',' OPENAI ');monkeypatch.setenv('OPENAI_BASE_URL','https://app-gateway.invalid/v1/')
    assert server.load_settings().openai_model==legacy.load_settings().openai_model==MODEL
    assert server.load_settings().llm_provider=='openai'
    assert server.load_settings().openai_base_url=='https://app-gateway.invalid'


def test_rag_env_file_keeps_server_process_settings_unchanged(integrated,tmp_path,monkeypatch,offline):
    server,_=integrated
    monkeypatch.setenv('LLM_PROVIDER','openai')
    before=server.load_settings()
    path=tmp_path/'synthetic-rag.env'
    path.write_text(f'OPENAI_API_KEY=synthetic-rag-key\nOPENAI_MODEL={MODEL}\n',encoding='utf-8')
    config=rag.settings_from_env(path)
    assert config.openai_model==MODEL and config.openai_api_key=='synthetic-rag-key'
    assert server.load_settings()==before and before.openai_model=='gpt-4.1-mini'
    Client(config,transport=httpx.MockTransport(lambda _:None))
    assert offline==[]


def test_server_default_does_not_accidentally_enable_rag(integrated,offline):
    server,_=integrated
    with pytest.raises(OpenAIError,match='openai_configuration_required'):
        Client(replace(server.load_settings(),openai_api_key='synthetic-key'),
               transport=httpx.MockTransport(lambda _:None))
    assert offline==[]


def test_integrated_gateway_keeps_default_model_and_chat_protocol(integrated,offline):
    server,_=integrated
    gateway=importlib.import_module('app.services.claude_service');seen=[]
    def handler(request):
        payload=json.loads(request.content);seen.append(payload)
        assert request.url.path=='/v1/chat/completions' and request.url.host=='app-gateway.invalid'
        assert payload['model']=='gpt-4.1-mini' and 'messages' in payload
        assert 'input' not in payload and 'text' not in payload
        return httpx.Response(200,json=dict(choices=[dict(message=dict(content='Synthetic gateway answer'))]))
    config=replace(server.load_settings(),llm_provider='openai',claude_mock=False,
        openai_api_key='synthetic-key',openai_base_url='https://app-gateway.invalid')
    result=asyncio.run(gateway.call_claude('Synthetic prompt',settings=config,transport=httpx.MockTransport(handler)))
    assert result=='Synthetic gateway answer' and len(seen)==1 and offline==[]


def test_integrated_rag_uses_pinned_responses_with_strict_schema(integrated,offline):
    _,legacy=integrated
    _,prompts,cases,artifact=runner.load_inputs(
        ROOT/'plans/s4-improvement-v2-review',ROOT/'plans/s4-generation-reviewed-v1')
    question=cases[0]
    evidence=rag.context(artifact,question['id'],question['question'])
    request=constrained.planner_for(question['question'],evidence,prompts['O4']['planner_instructions'])
    calls=[]
    settings=replace(legacy.load_settings(),openai_api_key='synthetic-rag-key',openai_model=MODEL)
    client=Client(settings,transport=mock_responses(calls))
    assert asyncio.run(client.count(request))==100
    assert asyncio.run(client.create(request))['model']==MODEL
    assert len(calls)==2 and offline==[]
    assert calls[1][1]['text']['format']['strict'] is True
    assert calls[1][1]['text']['format']['schema']==constrained.plan_schema(request.wire_ids)


def test_original_rag_config_assertions_pass_unchanged(integrated,monkeypatch):
    import importlib.util
    _,legacy=integrated
    # Load the original test body against its actual legacy factory, without rewriting assertions.
    module_name='_rag_current_original_config_assertions'
    spec=importlib.util.spec_from_file_location(module_name,ROOT/'ai/tests/test_openai_config.py')
    module=importlib.util.module_from_spec(spec)
    monkeypatch.setitem(sys.modules,'app.config',legacy)
    spec.loader.exec_module(module)
    module.test_openai_defaults_do_not_change_claude_mock(monkeypatch)
    module.test_openai_settings_are_independent(monkeypatch)
    module.test_openai_secret_is_hidden_from_settings_repr(monkeypatch)


def test_integrated_code_keeps_original_source_hash_and_approval(tmp_path, monkeypatch):
    from ml.tests.rag_support import audit_frozen, mock_v10_bundle
    audit_frozen('v10')
    bundle = mock_v10_bundle(tmp_path, monkeypatch)
    assert runner.code_hash()=='bc807b6f128a2c4e8b19b7422598a2a4b5a333490517a8a68366090518a6e89a'
    runner.verify(bundle)
