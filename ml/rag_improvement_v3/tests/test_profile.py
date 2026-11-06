import copy
from dataclasses import replace
from decimal import Decimal
from pathlib import Path

import httpx
import pytest

from ml.rag_improvement_v3 import experiment as r
from ml.rag_improvement_v3.tracking import compact
from ml.rag_improvement.policy import request_for
from ml.rag_generation.ledger import Ledger
from ml.rag_improvement.tests.test_experiment import response, settings

ROOT=Path(__file__).resolve().parents[3]
M=ROOT/'plans/s4-improvement-v2-review'
O=ROOT/'plans/s4-generation-reviewed-v1'


def inputs():return r.load_inputs(M,O)


def test_repeats_and_order_are_fixed():
    m,prompts,cases,artifact=inputs();schedule=r.schedule('diagnostic',m,cases)
    assert len(schedule)==len({(rep,c,q['id']) for rep,c,q in schedule})==144
    assert [c for rep,c,q in schedule[:6]]==list(r.CONDITIONS)
    assert [c for rep,c,q in schedule[72:78]]==list(reversed(r.CONDITIONS))
    assert [len(r.schedule(s,m,cases)) for s in ('regression','confirmation')]==[120,20]


def test_factorial_and_information_prompts_are_isolated():
    m,prompts,cases,artifact=inputs();base=prompts['B0']['instructions']
    assert prompts['A1']['instructions']==prompts['S1+A1']['instructions']
    assert prompts['A2']['instructions']==prompts['S1+A2']['instructions']
    for c in r.CONDITIONS:
        assert prompts[c]['instructions']==base+'\n\n'+m['v3_blocks'][c.split('+')[-1]]
    assert '원료 사용량과 그 원료의 해당 성분 함량을 함께' in m['v3_blocks']['I2']
    assert '질문의 지원 범위를 근거의 충분성보다 먼저' in m['v3_blocks']['A2']
    assert r.v2.code_hash()=='565789c576e16c05a2fa268d475474181f68fd89268ccfa2d9adadd6cec3ec5b'


def test_draft_and_dependency_changes_block(monkeypatch):
    monkeypatch.setattr(r,'APPROVED_DRAFT','a'*64)
    with pytest.raises(ValueError,match='draft_changed'):inputs()


@pytest.fixture
def package(tmp_path,monkeypatch):
    monkeypatch.setattr(r,'registry',lambda:tmp_path/'registry')
    approval=tmp_path/'approval.json';ready=tmp_path/'ready.json';bundle=tmp_path/'bundle'
    r.save(approval,dict(authorized=True,authorization_id=r.AUTHORIZATION_ID,review_manifest_sha256=r.REVIEW_MANIFEST,
        approved_draft_sha256=r.APPROVED_DRAFT,model=r.old.MODEL,budget_usd='3.00',max_calls=284,max_counts=284,
        input_limit=6000,output_limit=800,accept_unknown_count_pricing=True,materials_human_approved=True))
    r.save(ready,r.read(ROOT/'plans/s4-improvement-v2-readiness.json'))
    r.prepare(M,O,bundle,approval,ready)
    return bundle,approval,ready


def diagnostic_review(bundle):
    m,_,cases,_=inputs();rows=[]
    for rep,c,q in r.schedule('diagnostic',m,cases):
        rows.append(dict(execution_id=f'R{rep}-{c}-{q["id"]}',repeat=rep,condition=c,id=q['id'],
            status=q['expected_status'],expected_status=q['expected_status'],error_code=None,human_pass=None,
            prompt_sha256='a'*64))
    result=dict(version=r.VERSION,model=r.old.MODEL,stage='diagnostic',mode='live',rows=rows,aborted=False,
        code_sha256=r.code_hash(),review_manifest_sha256=r.REVIEW_MANIFEST,readiness_sha256='b'*64,
        approval_sha256='c'*64,approved_draft_sha256=r.APPROVED_DRAFT,scope_policy_sha256='d'*64,rubric_sha256='e'*64)
    r.save(bundle/'diagnostic.json',result)
    review=dict(result_sha256=r.file_hash(bundle/'diagnostic.json'),reviewer_role='human',reviewer='synthetic test reviewer',
        continue_unchanged=True,judgments=[dict(execution_id=x['execution_id'],semantic_pass=True,citation_pass=True) for x in rows])
    r.save(bundle/'diagnostic-review.json',review)
    return result,review


def rewrite(path,value):
    import json
    path.write_text(json.dumps(value),encoding='utf-8')


def test_candidate_selection_prefers_unchanged_a(package):
    bundle,_,_=package;diagnostic_review(bundle)
    assert r.require_previous_review(bundle,'regression')=='S1+A1'


def test_second_repeat_failure_cannot_be_hidden(package):
    bundle,_,_=package;result,review=diagnostic_review(bundle)
    next(j for j in review['judgments'] if j['execution_id']=='R2-I2-GEN-FINAL-13')['semantic_pass']=None
    rewrite(bundle/'diagnostic-review.json',review)
    with pytest.raises(ValueError,match='I2_quality_failed'):r.require_previous_review(bundle,'regression')


def test_a_fallback_and_both_failures(package):
    bundle,_,_=package;result,review=diagnostic_review(bundle)
    for candidate in ('S1+A1','S1+A2'):
        next(j for j in review['judgments'] if j['execution_id']==f'R2-{candidate}-GEN-DEV-30')['semantic_pass']=False
        rewrite(bundle/'diagnostic-review.json',review)
        if candidate=='S1+A1':assert r.require_previous_review(bundle,'regression')=='S1+A2'
    with pytest.raises(ValueError,match='A_candidate_quality_failed'):r.require_previous_review(bundle,'regression')


def test_ai_cannot_unlock_human_review(package):
    bundle,_,_=package;_,review=diagnostic_review(bundle);review['reviewer_role']='ai';rewrite(bundle/'diagnostic-review.json',review)
    with pytest.raises(ValueError,match='human_review_required'):r.require_previous_review(bundle,'regression')


def test_mlflow_separates_repeats_and_excludes_text(package):
    bundle,_,_=package;result,_=diagnostic_review(bundle)
    for x in result['rows']:x.update(claims=['DO_NOT_UPLOAD'],question='PRIVATE')
    import json
    for c in r.CONDITIONS:
        for rep in (1,2):
            value=compact(result,c,rep)
            assert len(value['rows'])==12 and value['repeat']==rep
            assert not any(s in json.dumps(value) for s in ('DO_NOT_UPLOAD','PRIVATE','claims','question'))
    with pytest.raises(ValueError):compact(result,'I2',3)


def test_combined_prompt_has_fixed_order():
    m,prompts,_,_=inputs();value=r.combined_prompt(m,prompts,'S1+A2')
    assert value['instructions']==prompts['B0']['instructions']+''.join('\n\n'+m['v3_blocks'][b] for b in ('I2','C1','A2'))


def test_maximum_budget_and_calls_are_shared(tmp_path):
    ledger=Ledger(tmp_path/'journal',budget=Decimal(3),max_calls=284,max_counts=284)
    for i in range(284):
        ledger.reserve('generate',str(i),'hash','0.3036');ledger.settle('generate',str(i),'0.0081')
    assert ledger.cost==Decimal('2.3004')
    with pytest.raises(ValueError,match='count_limit'):ledger.reserve('generate','extra','hash','0.3036')


def test_scope_no_http_and_repeat_identity(package,monkeypatch):
    bundle,_,_=package;q=next(x for x in inputs()[2] if x['id']=='GEN-DEV-33')
    monkeypatch.setattr(r,'schedule',lambda *args:[(1,'A1',q),(1,'S1+A1',q),(2,'S1+A1',q)])
    def handle(req):raise AssertionError('must not call')
    value=r.run(bundle,'diagnostic',settings=settings(),transport=httpx.MockTransport(handle))
    assert [x['status'] for x in value['rows']]==['insufficient_evidence','out_of_scope','out_of_scope']
    assert len({x['execution_id'] for x in value['rows']})==3 and value['generation_attempts']==0
    with pytest.raises(FileExistsError):r.run(bundle,'diagnostic',settings=settings(),transport=httpx.MockTransport(handle))


def test_planned_repeat_counts_same_payload_twice(package,monkeypatch):
    import json
    bundle,_,_=package;q=inputs()[2][0]
    monkeypatch.setattr(r,'schedule',lambda *args:[(1,'I2',q),(2,'I2',q)])
    payloads=[]
    def handle(req):
        payloads.append(json.loads(req.content))
        if req.url.path.endswith('input_tokens'):return httpx.Response(200,json=dict(object='response.input_tokens',input_tokens=100))
        return httpx.Response(200,json=response(dict(status='insufficient_evidence',claims=[],clarification='추가 자료가 필요합니다.')))
    value=r.run(bundle,'diagnostic',settings=settings(),transport=httpx.MockTransport(handle))
    assert value['generation_attempts']==value['count_attempts']==2 and not value['aborted']
    assert payloads[0]==payloads[2] and payloads[1]==payloads[3]
    for k in ('model','instructions','input','reasoning'):assert payloads[0][k]==payloads[1][k]


def test_binding_and_approval_tamper(package,tmp_path):
    bundle,approval,ready=package
    with pytest.raises(FileExistsError):r.prepare(M,O,tmp_path/'second',approval,ready)
    rewrite(approval,{})
    with pytest.raises(ValueError,match='changed'):r.verify(bundle)


def test_confirmation_requires_regression_and_same_diagnostic_review(package):
    bundle,_,_=package;diagnostic_review(bundle)
    with pytest.raises(FileNotFoundError):r.require_previous_review(bundle,'confirmation')
    m,_,cases,_=inputs()
    rows=[dict(execution_id=f'{c}-{q["id"]}',repeat=1,condition=c,id=q['id'],status=q['expected_status'],
        expected_status=q['expected_status'],error_code=None) for _,c,q in r.schedule('regression',m,cases)]
    r.save(bundle/'regression.json',dict(aborted=False,mode='live',code_sha256=r.code_hash(),rows=rows,
        selected_a='S1+A1',diagnostic_review_sha256=r.file_hash(bundle/'diagnostic-review.json')))
    review=dict(result_sha256=r.file_hash(bundle/'regression.json'),reviewer_role='human',reviewer='test reviewer',
        continue_unchanged=True,judgments=[dict(execution_id=x['execution_id'],semantic_pass=True,citation_pass=True) for x in rows])
    r.save(bundle/'regression-review.json',review)
    assert r.require_previous_review(bundle,'confirmation')=='S1+A1'
    old_review=r.read(bundle/'diagnostic-review.json');old_review['reviewer']='changed reviewer'
    rewrite(bundle/'diagnostic-review.json',old_review)
    with pytest.raises(ValueError,match='regression_quality_failed'):r.require_previous_review(bundle,'confirmation')


def test_bad_metadata_hash_never_uploads(package):
    bundle,_,_=package;result,_=diagnostic_review(bundle)
    next(x for x in result['rows'] if x['condition']=='I2' and x['repeat']==2)['prompt_sha256']='NOT-A-HASH'
    with pytest.raises(ValueError,match='invalid_row'):compact(result,'I2',2)
