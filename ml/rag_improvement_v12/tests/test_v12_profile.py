import json
from contextlib import contextmanager
from decimal import Decimal
from pathlib import Path
from types import SimpleNamespace

import httpx
import pytest

from ml.rag_generation.ledger import Ledger
from ml.rag_improvement.tests.test_experiment import response, settings
from ml.rag_improvement_v12 import experiment as r

ROOT = Path(__file__).resolve().parents[3]
M = ROOT/'plans/s4-improvement-v2-review'
O = ROOT/'plans/s4-generation-reviewed-v1'


@pytest.fixture
def package(tmp_path, monkeypatch):
    monkeypatch.setattr(r, 'registry', lambda: tmp_path/'registry')
    @contextmanager
    def pool():
        yield Ledger(tmp_path/'journal', budget=Decimal('3'), max_calls=60, max_counts=60)
    monkeypatch.setattr(r, 'pooled_ledger', pool)
    ap=tmp_path/'approval.json'; ready=tmp_path/'ready.json'; bundle=tmp_path/'bundle'
    value=dict(authorized=True, authorization_id=r.AUTHORIZATION_ID,
        review_manifest_sha256=r.REVIEW_MANIFEST, approved_draft_sha256=r.APPROVED_DRAFT,
        model=r.old.MODEL, budget_usd='3.00', max_calls=351, max_counts=351,
        input_limit=6000, output_limit=800, id_methods=['O'], state_schema_authorized=True,
        execution_mode='diagnostic_two_stage', max_new_calls=60,
        independent_ai_review_authorized=True, reviewer_session_id=r.REVIEWER_SESSION,
        implementation_session_id=r.IMPLEMENTATION_SESSION,
        accept_unknown_count_pricing=True, materials_human_approved=True)
    r.save(ap,value); r.save(ready,r.read(ROOT/'plans/s4-improvement-v10-readiness.json'))
    r.prepare(M,O,bundle,ap,ready)
    return bundle


def answered_plan(ids):
    return dict(task_kind='concept',requested_result='Requested concept',
        paths=[dict(all_of=[dict(input='A supported definition',evidence_ids=[ids[0]])])])


def answered_result(ids):
    return dict(status='answered',claims=[dict(text='A supported concept.',citation_ids=[ids[0]])],clarification='')


def reply(body, serial=1, *, invalid_plan=False, wrong_final=False):
    schema=body['text']['format']['schema']['properties']
    if 'plan' in schema:
        ids=schema['plan']['anyOf'][0]['properties']['paths']['items']['properties']['all_of']['items']['properties']['evidence_ids']['items']['enum']
        plan=answered_plan(ids)
        if invalid_plan:plan['paths'][0]['all_of'][0]['evidence_ids']=['NOT_ALLOWED']
        value=dict(plan=plan)
    else:
        ids=schema['result']['anyOf'][0]['properties']['claims']['items']['properties']['citation_ids']['items']['enum']
        value=dict(result=(dict(status='answered',claims=[],clarification='Need actual values.')
                           if wrong_final else answered_result(ids)))
    result=response(value);result['id']=f'synthetic-response-{serial}'
    return httpx.Response(200,json=result)


def test_whole_schedule_capacity_and_maximum_previews():
    inputs=r.load_inputs(M,O);plan=r.execution_plan(inputs)
    stage=plan['diagnostic'];jobs=stage['jobs']
    assert stage['rows']==36 and stage['calls']==60
    assert len({(x['repeat'],x['id']) for x in jobs})==36
    assert sum(x['route']=='model' for x in jobs)==30
    assert max(x['planner_bytes'] for x in jobs)<=12000
    assert max(x['final_max_bytes'] for x in jobs)<=12000
    frozen=dict(execution_plan=plan)
    r.remaining_capacity(frozen,'diagnostic',SimpleNamespace(calls=210,counts=210))
    r.remaining_capacity(frozen,'diagnostic',SimpleNamespace(calls=291,counts=291))
    for field in ('calls','counts'):
        usage=dict(calls=210,counts=210);usage[field]=292
        with pytest.raises(ValueError,match='remaining_stage_capacity_exceeded'):
            r.remaining_capacity(frozen,'diagnostic',SimpleNamespace(**usage))
    m,_,cases,_=inputs
    for stage in ('regression','confirmation','scope_probe'):
        with pytest.raises(ValueError,match='diagnostic_only'):r.schedule(stage,m,cases)
        with pytest.raises(ValueError,match='diagnostic_only'):
            r.remaining_capacity(frozen,stage,SimpleNamespace(calls=0,counts=0))


def test_frozen_route_plan_changed_in_both_copies_still_rejected(package):
    frozen=r.read(package/'frozen.json')
    frozen['execution_plan']['diagnostic']['jobs'][0]['planner_payload_sha256']='0'*64
    for path in (package/'frozen.json',r.registry()/'binding.json'):
        path.write_text(json.dumps(frozen),encoding='utf-8')
    with pytest.raises(ValueError,match='execution_plan_changed'):r.verify(package)


def test_full_two_stage_mock_usage_bindings_and_tracking_whitelist(package):
    from ml.rag_improvement_v12.tracking import compact
    calls=[];generations=[]
    def handle(http):
        body=json.loads(http.content);calls.append(body)
        if http.url.path.endswith('input_tokens'):
            return httpx.Response(200,json=dict(object='response.input_tokens',input_tokens=100))
        generations.append(body)
        return reply(body,len(generations))
    result=r.run(package,'diagnostic',settings=settings(),transport=httpx.MockTransport(handle))
    assert not result['aborted'] and len(result['rows'])==36
    assert result['count_attempts']==result['generation_attempts']==60
    assert len(calls)==120 and len(generations)==60
    for i in range(0,len(calls),2):assert {k:calls[i+1][k] for k in calls[i]}==calls[i]
    modeled=[x for x in result['rows'] if x['generation_calls']]
    assert len(modeled)==30
    assert all(x['generation_calls']==2 and len(x['model_steps'])==2 for x in modeled)
    assert all([s['kind'] for s in x['model_steps']]==['planner','final'] for x in modeled)
    assert all(x['input_tokens']==200 and x['output_tokens']==40 for x in modeled)
    assert all(Decimal(x['cost_upper_usd'])==Decimal('0.00033') for x in modeled)
    assert len({s['provider_request_id'] for x in modeled for s in x['model_steps']})==60
    assert sum(x['input_tokens'] for x in result['rows'])==6000
    assert sum(x['output_tokens'] for x in result['rows'])==1200
    assert sum(Decimal(x['cost_upper_usd']) for x in result['rows'])==Decimal('0.00990')
    assert result['unresolved_reserved_usd']=='0.0000'
    for x in modeled:
        assert x['state_relationship_pass'] and x['id_validation_pass']
        assert x['request_binding']['plan_sha256']==x['plan_sha256']
    result['mode']='live'
    for row in result['rows']:
        row['question']='PRIVATE';row['claims']=['PRIVATE'];row['model_steps'].append(dict(notes='PRIVATE'))
    value=compact(result,'O6',1)
    assert sum(x['generation_calls'] for x in value['rows'])==20
    assert 'PRIVATE' not in json.dumps(value)
    prior=len(calls)
    with pytest.raises(FileExistsError):
        r.run(package,'diagnostic',settings=settings(),transport=httpx.MockTransport(handle))
    assert len(calls)==prior


def test_invalid_planner_blocks_final_and_every_later_case(package):
    calls=[]
    def handle(http):
        body=json.loads(http.content);calls.append(body)
        if http.url.path.endswith('input_tokens'):
            return httpx.Response(200,json=dict(object='response.input_tokens',input_tokens=100))
        return reply(body,invalid_plan=True)
    result=r.run(package,'diagnostic',settings=settings(),transport=httpx.MockTransport(handle))
    assert result['aborted'] and len(calls)==2
    assert result['generation_attempts']==result['count_attempts']==1
    assert len(result['rows'][0]['model_steps'])==1
    assert sum(x['error_code']=='not_executed_after_abort' for x in result['rows'])==35
    with pytest.raises(ValueError,match='previous_execution_incomplete_or_aborted'):
        r.run(package,'diagnostic',settings=settings(),transport=httpx.MockTransport(handle))
    assert len(calls)==2


def test_review_added_during_planner_count_blocks_all_generations(package):
    calls=[]
    def handle(http):
        calls.append(http.url.path)
        assert http.url.path.endswith('input_tokens')
        (package/'diagnostic-review.json').write_text('{}',encoding='utf-8')
        return httpx.Response(200,json=dict(object='response.input_tokens',input_tokens=100))
    result=r.run(package,'diagnostic',settings=settings(),transport=httpx.MockTransport(handle))
    assert result['aborted'] and len(calls)==1
    assert result['count_attempts']==1 and result['generation_attempts']==0


def test_plan_file_mutated_during_final_count_blocks_final_generation(package):
    calls=[];generated=[]
    def handle(http):
        body=json.loads(http.content);calls.append(body)
        is_plan='plan' in body['text']['format']['schema']['properties']
        if http.url.path.endswith('input_tokens'):
            if not is_plan:
                paths=list(package.glob('*-plan.json'));assert len(paths)==1
                paths[0].write_text('{}',encoding='utf-8')
            return httpx.Response(200,json=dict(object='response.input_tokens',input_tokens=100))
        generated.append(body);return reply(body)
    result=r.run(package,'diagnostic',settings=settings(),transport=httpx.MockTransport(handle))
    assert result['aborted'] and len(calls)==3 and len(generated)==1
    assert result['count_attempts']==2 and result['generation_attempts']==1


def test_wrong_final_status_aborts_without_repair_or_retry(package):
    calls=[]
    def handle(http):
        body=json.loads(http.content);calls.append(body)
        if http.url.path.endswith('input_tokens'):
            return httpx.Response(200,json=dict(object='response.input_tokens',input_tokens=100))
        return reply(body,wrong_final=True)
    result=r.run(package,'diagnostic',settings=settings(),transport=httpx.MockTransport(handle))
    assert result['aborted'] and len(calls)==4
    assert result['generation_attempts']==result['count_attempts']==2
    assert result['rows'][0]['status']=='error' and result['rows'][0]['claims']==[]
    assert not list(package.glob('*-canonical.json'))


def test_lost_planner_generation_keeps_reservation_and_has_no_fallback(package):
    calls=[]
    def handle(http):
        calls.append(http.url.path)
        if http.url.path.endswith('input_tokens'):
            return httpx.Response(200,json=dict(object='response.input_tokens',input_tokens=100))
        raise httpx.ReadTimeout('synthetic loss')
    result=r.run(package,'diagnostic',settings=settings(),transport=httpx.MockTransport(handle))
    assert result['aborted'] and len(calls)==2
    assert result['generation_attempts']==result['count_attempts']==1
    assert result['unresolved_reserved_usd']=='0.3036'
    assert result['rows'][0]['cost_upper_usd'] is None
    with pytest.raises(ValueError,match='previous_execution_incomplete_or_aborted'):
        r.run(package,'diagnostic',settings=settings(),transport=httpx.MockTransport(handle))
    assert len(calls)==2


def review_fixture(bundle):
    m,_,cases,_=r.load_inputs(M,O)
    rows=[dict(execution_id=f'diagnostic-R{rep}-{c}-{q["id"]}',repeat=rep,condition=c,
        id=q['id'],category=q['category'],status=q['expected_status'],
        expected_status=q['expected_status'],error_code=None)
        for rep,c,q in r.schedule('diagnostic',m,cases)]
    result=dict(rows=rows,mode='live',aborted=False,code_sha256=r.code_hash())
    r.save(bundle/'diagnostic.json',result)
    review=dict(result_sha256=r.file_hash(bundle/'diagnostic.json'),source_sha256=r.code_hash(),
        approval_sha256=r.read(bundle/'frozen.json')['approval_sha256'],
        reviewer_role='independent_ai',reviewer_session_id=r.REVIEWER_SESSION,
        reviewer='separate test reviewer',review_complete=True,
        judgments=[dict(execution_id=x['execution_id'],semantic_pass=True,citation_pass=True) for x in rows])
    r.save(bundle/'diagnostic-review.json',review)
    return result,review


@pytest.mark.parametrize('failure',['hold','state','same_session','hash','missing_row'])
def test_independent_complete_review_and_quality_are_required(package,failure):
    result,review=review_fixture(package)
    assert r.diagnostic_passed(package)
    if failure=='hold':review['judgments'][0]['citation_pass']=None
    elif failure=='state':
        result['rows'][0]['status']='wrong'
        (package/'diagnostic.json').write_text(json.dumps(result),encoding='utf-8')
        review['result_sha256']=r.file_hash(package/'diagnostic.json')
    elif failure=='same_session':review['reviewer_session_id']='/root'
    elif failure=='hash':review['result_sha256']='0'*64
    else:review['judgments'].pop()
    (package/'diagnostic-review.json').write_text(json.dumps(review),encoding='utf-8')
    if failure in ('hold','state'):assert not r.diagnostic_passed(package)
    else:
        with pytest.raises(ValueError,match='independent_ai_review_required'):r.diagnostic_passed(package)


@pytest.mark.parametrize('stage',['regression','confirmation'])
def test_followup_run_is_not_an_exposed_execution_mode(package,stage):
    calls=[]
    def handle(http):calls.append(http);raise AssertionError('must not call')
    with pytest.raises(ValueError,match='diagnostic_only'):
        r.run(package,stage,settings=settings(),transport=httpx.MockTransport(handle))
    assert not calls and not (package/(stage+'-started.json')).exists()
