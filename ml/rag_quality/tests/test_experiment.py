import asyncio
from dataclasses import replace
import json
from pathlib import Path

import httpx
import pytest

from ai.app.config import Settings
from ml.rag_quality import experiment as e


@pytest.fixture
def isolated(tmp_path,monkeypatch):
    legacy=tmp_path/'legacy.json';legacy.write_text('historical',encoding='utf-8')
    plan=tmp_path/'plan.md';plan.write_text('test-only mock approval',encoding='utf-8')
    monkeypatch.setattr(e,'PLAN',plan)
    monkeypatch.setattr(e,'registry',lambda:tmp_path/'registry')
    monkeypatch.setattr(e,'history',lambda:{str(legacy):e.file_hash(legacy)})
    bundle=tmp_path/'bundle'
    e.prepare(bundle)
    return bundle,legacy


@pytest.fixture
def settings():
    return Settings(claude_mock=True,gms_api_key='',gms_base_url='',claude_model='',anthropic_version='',
                    mlflow_tracking_uri='',vision_model_name='',vision_model_stage='',model_cache_dir='',
                    openai_api_key='fixture-key',openai_model=e.MODEL)


def transport(seen,*,bad_usage=False,fail=False):
    def reply(request):
        seen.append((request.url.path,json.loads(request.content)))
        if request.url.path.endswith('input_tokens'):
            return httpx.Response(200,json=dict(object='response.input_tokens',input_tokens=200))
        if fail:
            return httpx.Response(503,json=dict(error='local fixture'))
        i=201 if bad_usage else 200
        answer=dict(result=dict(status='insufficient_evidence',claims=[],clarification='모의 자료 안내입니다.'))
        return httpx.Response(200,json=dict(id='mock-'+str(len(seen)),model=e.MODEL,service_tier='default',
            status='completed',error=None,incomplete_details=None,
            output=[dict(type='message',role='assistant',status='completed',
                content=[dict(type='output_text',text=json.dumps(answer),annotations=[])])],
            usage=dict(input_tokens=i,output_tokens=30,total_tokens=i+30,
                input_tokens_details=dict(cached_tokens=0),output_tokens_details=dict(reasoning_tokens=0))))
    return httpx.MockTransport(reply)


def test_frozen_scope_and_no_gold_in_requests(isolated):
    bundle,_=isolated
    frozen=e.verify(bundle)
    assert len(frozen['jobs'])==40
    assert sum(j['route']=='model' for j in frozen['jobs'])==27
    for _,_,_,_,request in e.jobs():
        if request:
            raw=json.dumps(request.payload,ensure_ascii=False)
            assert 'required_facts' not in raw and 'support_docs' not in raw and 'expected_status' not in raw
            assert len(e.encode(request.payload))<=12000


def test_full_mock_count_create_and_one_shot(isolated,settings):
    bundle,legacy=isolated;before=legacy.read_bytes();seen=[]
    result=asyncio.run(e.execute(bundle,settings,transport=transport(seen)))
    assert not result['aborted'] and result['pending']==0 and len(result['rows'])==40
    assert result['generation_calls']==result['count_calls']==27
    assert len(seen)==54 and legacy.read_bytes()==before
    assert all(not r['external_generation_call'] for r in result['rows'])
    for row in result['rows']:
        if row['route']=='model':
            payload=e.read(bundle/(row['id']+'-request.json'))
            count=next(p for endpoint,p in seen if endpoint.endswith('input_tokens') and p['input']==payload['input'])
            assert count=={k:v for k,v in payload.items() if k not in ('max_output_tokens','store','service_tier')}
            assert row['counted_input_tokens']==row['input_tokens']
    with pytest.raises(ValueError,match='already_started'):
        asyncio.run(e.execute(bundle,settings,transport=transport([])))


def test_missing_key_does_not_start_execution(isolated,settings):
    bundle,_=isolated
    with pytest.raises(ValueError):
        asyncio.run(e.execute(bundle,replace(settings,openai_api_key=''),transport=transport([])))
    assert not (e.registry()/'started.json').exists()


@pytest.mark.parametrize('target',['plan','legacy'])
def test_tamper_stops_before_transport(isolated,settings,target):
    bundle,legacy=isolated
    (e.PLAN if target=='plan' else legacy).write_text('modified',encoding='utf-8')
    seen=[]
    with pytest.raises(ValueError):
        asyncio.run(e.execute(bundle,settings,transport=transport(seen)))
    assert not seen


@pytest.mark.parametrize('kind',['usage','http'])
def test_technical_failure_stops_rest_and_keeps_journal(isolated,settings,kind):
    bundle,_=isolated;seen=[]
    result=asyncio.run(e.execute(bundle,settings,transport=transport(seen,bad_usage=kind=='usage',fail=kind=='http')))
    assert result['aborted'] and len(result['rows'])==40
    assert result['generation_calls']==result['count_calls']==1 and len(seen)==2
    assert all(r['error_code']=='not_executed_after_abort' for r in result['rows'][1:])
    assert result['pending']==(1 if kind=='http' else 0)


def test_local_routes_never_build_a_request(isolated):
    rows=e.jobs()
    assert sum(request is None for *_,request in rows)==13
    assert all(local is not None for _,_,route,local,_ in rows if route!='model')
