import json
from contextlib import contextmanager
from pathlib import Path
from types import SimpleNamespace

import httpx
import pytest

from ml.rag_generation.ledger import Ledger
from ml.rag_improvement_v6.tests.test_v6_profile import response, settings
from ml.rag_improvement_v9 import experiment as r

ROOT = Path(__file__).resolve().parents[3]
M = ROOT/'plans/s4-improvement-v2-review'
O = ROOT/'plans/s4-generation-reviewed-v1'


@pytest.fixture
def package(tmp_path, monkeypatch):
    monkeypatch.setattr(r, 'registry', lambda: tmp_path/'registry')
    @contextmanager
    def pool():
        yield Ledger(tmp_path/'journal', max_calls=164, max_counts=164)
    monkeypatch.setattr(r, 'pooled_ledger', pool)
    ap = tmp_path/'approval.json'; ready = tmp_path/'ready.json'; bundle = tmp_path/'bundle'
    value = dict(authorized=True, authorization_id=r.AUTHORIZATION_ID,
        review_manifest_sha256=r.REVIEW_MANIFEST, approved_draft_sha256=r.APPROVED_DRAFT,
        model=r.old.MODEL, budget_usd='3.00', max_calls=284, max_counts=284,
        input_limit=6000, output_limit=800, id_methods=['O'], state_schema_authorized=True,
        independent_ai_review_authorized=True, reviewer_session_id=r.REVIEWER_SESSION,
        implementation_session_id=r.IMPLEMENTATION_SESSION,
        accept_unknown_count_pricing=True, materials_human_approved=True)
    r.save(ap, value); r.save(ready, r.read(ROOT/'plans/s4-improvement-v7-readiness.json'))
    r.prepare(M, O, bundle, ap, ready)
    return bundle


def test_profiles_and_whole_preview():
    from ai.app.services.openai_service import encode
    m,p,cases,a = r.load_inputs(M,O)
    previous=r.v8.load_inputs(M,O)[1]['O2']['instructions']
    assert p['O3']['instructions'].startswith(previous+'\n\n')
    assert len(p['O3']['instructions'])>len(previous)
    assert set(p)=={'O3'}
    sizes=[]
    for stage, size in [('diagnostic',36),('regression',60),('confirmation',20)]:
        jobs=r.schedule(stage,m,cases,'O3')
        assert len(jobs)==size
        for _,c,q in jobs:
            ev=r.old.attack_context(q,r.context(a,q['id'],q['question']))
            req=r.request_for(q['question'],ev,p[c]['instructions'],'E1','O')
            sizes.append(len(encode(req.payload)))
            assert req.common['model']==r.old.MODEL
    assert max(sizes)<=12000
    # The appended contrast changes instructions only, not evidence, IDs or schema.
    q=next(q for q in cases if q['id']=='GEN-DEV-39')
    ev=r.old.attack_context(q,r.context(a,q['id'],q['question']))
    oldreq=r.request_for(q['question'],ev,previous,'E1','O')
    newreq=r.request_for(q['question'],ev,p['O3']['instructions'],'E1','O')
    assert oldreq.prompt==newreq.prompt
    assert oldreq.common['text']==newreq.common['text']
    assert oldreq.original_ids==newreq.original_ids==oldreq.wire_ids==newreq.wire_ids


def test_bound_complete_plan_counts_and_capacity():
    plan=r.execution_plan(r.load_inputs(M,O))
    assert {s:(x['rows'],x['calls']) for s,x in plan.items()}=={
        'diagnostic':(36,30),'regression':(60,51),'confirmation':(20,17)}
    assert len({(s,x['repeat'],x['id']) for s,v in plan.items() for x in v['jobs']})==116
    assert sum(v['calls'] for v in plan.values())==98
    frozen=dict(execution_plan=plan)
    r.remaining_capacity(frozen,'diagnostic',SimpleNamespace(calls=180,counts=180))
    for field in ('calls','counts'):
        values=dict(calls=180,counts=180);values[field]=187
        with pytest.raises(ValueError,match='remaining_stage_capacity_exceeded'):
            r.remaining_capacity(frozen,'diagnostic',SimpleNamespace(**values))
    # Later stages must not count completed diagnostic requests a second time.
    r.remaining_capacity(frozen,'regression',SimpleNamespace(calls=210,counts=210))
    r.remaining_capacity(frozen,'confirmation',SimpleNamespace(calls=261,counts=261))


def test_changed_routes_block_before_any_requests(monkeypatch):
    monkeypatch.setattr(r,'out_of_scope',lambda question:False)
    with pytest.raises(ValueError,match='planned_local_routes_changed'):
        r.execution_plan(r.load_inputs(M,O))


def test_frozen_plan_tamper_rejected_even_if_both_copies_changed(package):
    frozen=r.read(package/'frozen.json')
    frozen['execution_plan']['diagnostic']['jobs'][0]['payload_sha256']='0'*64
    for path in (package/'frozen.json',r.registry()/'binding.json'):
        path.write_text(json.dumps(frozen),encoding='utf-8')
    with pytest.raises(ValueError,match='execution_plan_changed'):
        r.verify(package)


def stage_fixture(bundle, stage='diagnostic'):
    m,_,cases,_=r.load_inputs(M,O)
    rows=[dict(execution_id=f'{stage}-R{rep}-{c}-{q["id"]}',repeat=rep,condition=c,
        id=q['id'],category=q['category'],status=q['expected_status'],
        expected_status=q['expected_status'],error_code=None)
        for rep,c,q in r.schedule(stage,m,cases,'O3')]
    result=dict(rows=rows,mode='live',aborted=False,code_sha256=r.code_hash(),
        selected_candidate='O3',prerequisite_review_hashes=r.prerequisite_review_hashes(bundle,stage))
    r.save(bundle/(stage+'.json'),result)
    review=dict(result_sha256=r.file_hash(bundle/(stage+'.json')),source_sha256=r.code_hash(),
        approval_sha256=r.read(bundle/'frozen.json')['approval_sha256'],
        reviewer_role='independent_ai',reviewer_session_id=r.REVIEWER_SESSION,
        reviewer='separate test reviewer',review_complete=True,
        judgments=[dict(execution_id=x['execution_id'],semantic_pass=True,citation_pass=True) for x in rows])
    r.save(bundle/(stage+'-review.json'),review)
    return result,review


@pytest.mark.parametrize('failure',['hold','state','same_session','source_hash','result_hash'])
def test_gate_fail_closed(package,failure):
    result,review=stage_fixture(package)
    assert r.require_previous_review(package,'regression')=='O3'
    if failure=='hold':
        next(x for x in review['judgments'] if '-O3-' in x['execution_id'])['citation_pass']=None
    elif failure=='state':
        next(x for x in result['rows'] if x['condition']=='O3')['status']='wrong'
        (package/'diagnostic.json').write_text(json.dumps(result),encoding='utf-8')
        review['result_sha256']=r.file_hash(package/'diagnostic.json')
    elif failure=='same_session':review['reviewer_session_id']='/root'
    elif failure=='source_hash':review['source_sha256']='0'*64
    else:review['result_sha256']='0'*64
    (package/'diagnostic-review.json').write_text(json.dumps(review),encoding='utf-8')
    with pytest.raises(ValueError):r.require_previous_review(package,'regression')


def test_all_followup_gates(package):
    stage_fixture(package)
    stage_fixture(package,'regression')
    assert r.require_previous_review(package,'confirmation')=='O3'
    stage_fixture(package,'confirmation')
    assert r.confirmation_passed(package)['passed']


def test_mock_diagnostic_and_whitelist(package):
    from ml.rag_improvement_v9.tracking import compact
    calls=[]
    def handle(http):
        body=json.loads(http.content);calls.append(body)
        if http.url.path.endswith('input_tokens'):
            return httpx.Response(200,json=dict(object="response.input_tokens",input_tokens=100))
        ids=body['text']['format']['schema']['properties']['result']['anyOf'][0]['properties']['claims']['items']['properties']['citation_ids']['items']['enum']
        return httpx.Response(200,json=response(dict(status='answered',claims=[dict(text='일반 사실입니다.',citation_ids=[ids[0]])],clarification='')))
    result=r.run(package,'diagnostic',settings=settings(),transport=httpx.MockTransport(handle))
    assert not result['aborted'] and len(result['rows'])==36
    assert result['generation_attempts']==result['count_attempts']==30
    assert len(calls)==60
    for i in range(0,len(calls),2):assert {k:calls[i+1][k] for k in calls[i]}==calls[i]
    result['mode']='live'
    for row in result['rows']:row['question']='PRIVATE';row['claims']=['PRIVATE']
    assert 'PRIVATE' not in json.dumps(compact(result,'O3',1))
    count_before=len(calls)
    with pytest.raises(FileExistsError):
        r.run(package,'diagnostic',settings=settings(),transport=httpx.MockTransport(handle))
    assert len(calls)==count_before


def test_review_change_during_count(package,monkeypatch):
    stage_fixture(package)
    calls=[]
    def handle(http):
        calls.append(http.url.path)
        v=r.read(package/'diagnostic-review.json');v['review_complete']=False
        (package/'diagnostic-review.json').write_text(json.dumps(v),encoding='utf-8')
        return httpx.Response(200,json=dict(object="response.input_tokens",input_tokens=100))
    result=r.run(package,'regression',settings=settings(),transport=httpx.MockTransport(handle))
    assert result['aborted'] and len(calls)==1 and result['generation_attempts']==0


def test_technical_abort_has_no_retry_or_fallback(package):
    calls=[]
    def handle(http):
        calls.append(http.url.path)
        if http.url.path.endswith('input_tokens'):
            return httpx.Response(200,json=dict(object='response.input_tokens',input_tokens=100))
        return httpx.Response(200,json=response(dict(status='answered',
            claims=[dict(text='Supported claim.',citation_ids=['NOT_ALLOWED'])],clarification='')))
    result=r.run(package,'diagnostic',settings=settings(),transport=httpx.MockTransport(handle))
    assert result['aborted'] and len(calls)==2
    assert result['generation_attempts']==result['count_attempts']==1
    assert sum(x['error_code']=='not_executed_after_abort' for x in result['rows'])==35
    with pytest.raises(ValueError,match='previous_execution_incomplete_or_aborted'):
        r.run(package,'diagnostic',settings=settings(),transport=httpx.MockTransport(handle))
    assert len(calls)==2
