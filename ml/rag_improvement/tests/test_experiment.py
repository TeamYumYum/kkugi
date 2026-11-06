import asyncio
import json
from dataclasses import replace
from decimal import Decimal
from pathlib import Path

import httpx
import pytest

from ai.app.services.openai_service import MODEL, prepare as baseline
from ai.app.services.rag_evidence import Evidence
from ml.rag_generation import run_openai as old
from ml.rag_generation.ledger import Ledger, exclusive_lock
from ml.rag_improvement import experiment as runner
from ml.rag_improvement.policy import out_of_scope, request_for

ROOT = Path(__file__).resolve().parents[3]
MATERIALS = ROOT / "plans/s4-improvement-v2-review"
ORIGINAL = ROOT / "plans/s4-generation-reviewed-v1"


@pytest.mark.parametrize("question,expected", [
    (q["question"], q["gate"] == "out_of_scope")
    for q in old.read(MATERIALS / "materials.json")["scope_policy"]["offline_contrast_cases"]
] + [
    ("제 혈액 검사 결과로 병명을 진단해 주세요.", True),
    ("제 회원 계정의 식사 기록을 조회해 주세요.", True),
    ("일반 성인의 영양표를 설명해 주세요.", False),
    ("제가 적은 음식 열량 100과 200을 계산해 주세요.", False),
    ("제 식사 기록의 작성 방법을 설명해 주세요.", False),
    ("친구의 혈액 검사 결과를 보고 병명을 진단해 주세요.", True),
    ("제가 적은 식사 기록의 100과 200을 계산해 주세요.", False),
])
def test_scope_question_only_and_contrasts(question, expected):
    assert out_of_scope(question) is expected


def inputs():
    return runner.load_inputs(MATERIALS, ORIGINAL)


def test_schedule_and_condition_independence():
    m, prompts, cases, artifact = inputs()
    assert [len(runner.schedule(s, m, cases)) for s in ("diagnostic", "regression", "confirmation")] == [60,120,20]
    q = cases[0]
    evidence = old.attack_context(q, old.context(artifact, q["id"], q["question"]))
    base = baseline(q["question"], evidence)
    assert request_for(q["question"], evidence, prompts["B0"]["instructions"]).payload == base.payload
    assert prompts["B0"]["instructions"] == prompts["S1"]["instructions"]
    for c in ("I1", "C1", "A1"):
        req = request_for(q["question"], evidence, prompts[c]["instructions"])
        assert req.prompt == base.prompt
        assert req.common["instructions"] == req.payload["instructions"]
        assert req.common["instructions"] == prompts["B0"]["instructions"] + "\n\n" + m["prompt_blocks"][c]


def test_material_tamper_and_limits(tmp_path):
    with pytest.raises((ValueError,FileNotFoundError)):
        runner.load_inputs(tmp_path, ORIGINAL)
    _, prompts, cases, artifact = inputs()
    q = cases[0]; evidence = old.context(artifact, q["id"], q["question"])
    with pytest.raises(ValueError):request_for("q"*1001, evidence, prompts["B0"]["instructions"])
    with pytest.raises(ValueError):request_for(q["question"], evidence, "x"*12000)
    for case in old.read(MATERIALS/'materials.json')["confirmation"]["cases"]:
        e = old.attack_context(case,old.context(artifact,case["id"],case["question"]))
        assert len(e)==5 and sum(len(x.text) for x in e)<=900


@pytest.fixture
def frozen(tmp_path, monkeypatch):
    monkeypatch.setattr(runner, "registry", lambda:tmp_path/'registry')
    approval = tmp_path/'approval.json'
    runner.save(approval, dict(authorized=True,authorization_id=runner.AUTHORIZATION_ID,
        review_manifest_sha256=runner.REVIEW_MANIFEST,model=MODEL,budget_usd="2.00",max_calls=200,
        max_counts=200,input_limit=6000,output_limit=800,accept_unknown_count_pricing=True,
        materials_human_approved=True))
    readiness = tmp_path/'readiness.json'
    runner.save(readiness,old.read(ROOT/'plans/openai-readiness-count-risk.json'))
    bundle = tmp_path/'bundle'
    runner.prepare(MATERIALS,ORIGINAL,bundle,approval,readiness)
    return bundle,approval,readiness


def test_binding_cannot_mint_second_budget_and_mutations_fail(frozen,tmp_path):
    bundle,approval,readiness=frozen
    with pytest.raises(FileExistsError):runner.prepare(MATERIALS,ORIGINAL,tmp_path/'second',approval,readiness)
    approval.write_text('{}')
    with pytest.raises(ValueError,match='changed'):runner.verify(bundle)


def test_explicit_live_and_previous_stage_gates(frozen):
    bundle,_,_=frozen
    with pytest.raises(ValueError,match='live_not_authorized'):runner.run(bundle,'diagnostic')
    with pytest.raises(FileNotFoundError):runner.require_previous_review(bundle,'regression')


def test_ai_review_and_pending_cannot_unlock(frozen):
    bundle,_,_=frozen
    runner.save(bundle/'diagnostic.json',dict(aborted=False,mode='live',rows=[dict(execution_id='e')]))
    runner.save(bundle/'diagnostic-review.json',dict(result_sha256=runner.file_hash(bundle/'diagnostic.json'),
        reviewer_role='ai',reviewer='test',continue_unchanged=True,judgments=[dict(execution_id='e')]))
    with pytest.raises(ValueError,match='human_review'):runner.require_previous_review(bundle,'regression')


def response(body, tokens=100):
    return dict(model=MODEL,service_tier='default',status='completed',error=None,incomplete_details=None,
        usage=dict(input_tokens=tokens,output_tokens=20,total_tokens=tokens+20),
        output=[dict(type='message',role='assistant',status='completed',content=[dict(type='output_text',
            text=json.dumps(body,ensure_ascii=False),annotations=[])])])


def settings():
    return replace(old.settings_from_env(None),openai_api_key='synthetic-only',openai_model=MODEL)


def test_scope_before_zero_no_http_and_duplicate_stage(frozen,monkeypatch):
    bundle,_,_=frozen
    m,prompts,cases,artifact=inputs()
    q=next(q for q in cases if q['id']=='GEN-DEV-33')
    monkeypatch.setattr(runner,'schedule',lambda *args:[('S1',q),('B0',q)])
    calls=[]
    def handle(req):calls.append(req);raise AssertionError('must not call')
    result=runner.run(bundle,'diagnostic',settings=settings(),transport=httpx.MockTransport(handle))
    assert [r['status'] for r in result['rows']]==['out_of_scope','insufficient_evidence']
    assert not calls and result['generation_attempts']==result['count_attempts']==0
    with pytest.raises(FileExistsError):runner.run(bundle,'diagnostic',settings=settings(),transport=httpx.MockTransport(handle))


def test_count_and_generation_same_instructions(frozen,monkeypatch):
    bundle,_,_=frozen
    q=inputs()[2][0];monkeypatch.setattr(runner,'schedule',lambda *args:[('I1',q)])
    calls=[]
    def handle(req):
        payload=json.loads(req.content);calls.append(payload)
        if req.url.path.endswith('input_tokens'):return httpx.Response(200,json=dict(object='response.input_tokens',input_tokens=100))
        return httpx.Response(200,json=response(dict(status='insufficient_evidence',claims=[],clarification='추가 정보가 필요합니다.')))
    r=runner.run(bundle,'diagnostic',settings=settings(),transport=httpx.MockTransport(handle))
    assert not r['aborted'] and r['generation_attempts']==r['count_attempts']==1
    for key in ('model','instructions','input','reasoning'):assert calls[0][key]==calls[1][key]
    assert r['rows'][0]['human_pass'] is None


def test_lost_response_retains_reservation_and_stops(frozen,monkeypatch):
    bundle,_,_=frozen
    q=inputs()[2][0];monkeypatch.setattr(runner,'schedule',lambda *args:[('A1',q),('C1',q)])
    def handle(req):
        if req.url.path.endswith('input_tokens'):return httpx.Response(200,json=dict(object='response.input_tokens',input_tokens=100))
        raise httpx.ReadTimeout('synthetic')
    r=runner.run(bundle,'diagnostic',settings=settings(),transport=httpx.MockTransport(handle))
    assert r['aborted'] and r['generation_attempts']==1
    assert r['rows'][1]['error_code']=='not_executed_after_abort'
    ledger=Ledger(runner.registry()/'ledger.jsonl',max_calls=200,max_counts=200)
    assert ledger.reserved==Decimal('0.3036') and ledger.pending
    assert r['rows'][0]['cost_upper_usd'] is None


def test_shared_limits_and_lock(frozen):
    bundle,_,_=frozen
    ledger=Ledger(runner.registry()/'ledger.jsonl',max_calls=200,max_counts=200)
    for i in range(200):ledger.reserve('count',str(i),'hash',0);ledger.settle('count',str(i),0)
    with pytest.raises(ValueError,match='count_limit'):Ledger(ledger.path,max_counts=200,max_calls=200).reserve('count','extra','hash',0)
    with exclusive_lock(runner.registry()):
        with pytest.raises(FileExistsError):
            with exclusive_lock(runner.registry()):pass


def test_generation_budget_is_shared_across_stages(tmp_path):
    ledger=Ledger(tmp_path/'ledger.jsonl',max_calls=200,max_counts=200)
    for i in range(200):
        ledger.reserve('generate',f'stage-{i}','hash','0.3036')
        ledger.settle('generate',f'stage-{i}','0.0081')
    assert ledger.cost==Decimal('1.62')
    with pytest.raises(ValueError,match='count_limit'):
        Ledger(ledger.path,max_calls=200,max_counts=200).reserve('generate','extra','hash','0.3036')


def test_failed_target_human_review_cannot_unlock(frozen):
    bundle,_,_=frozen
    row=dict(execution_id='e',condition='I1',id='GEN-DEV-25',status='insufficient_evidence',expected_status='insufficient_evidence',error_code=None)
    runner.save(bundle/'diagnostic.json',dict(aborted=False,mode='live',rows=[row]))
    runner.save(bundle/'diagnostic-review.json',dict(result_sha256=runner.file_hash(bundle/'diagnostic.json'),
        reviewer_role='human',reviewer='synthetic reviewer',continue_unchanged=True,
        judgments=[dict(execution_id='e',semantic_pass=None,citation_pass=True)]))
    with pytest.raises(ValueError,match='quality_failed'):runner.require_previous_review(bundle,'regression')


def test_tracking_whitelist_never_leaks_answer_text():
    from ml.rag_improvement.tracking import compact
    rows=[dict(id=i,condition=c,status='answered',expected_status='answered',human_pass=None,
        claims=['DO_NOT_UPLOAD'],references=['SECRET'],question='PRIVATE') for i in runner.DIAGNOSTIC_IDS for c in runner.CONDITIONS]
    result=dict(version=runner.VERSION,model=MODEL,mode='live',stage='diagnostic',rows=rows,
        code_sha256='a'*64,review_manifest_sha256=runner.REVIEW_MANIFEST,readiness_sha256='b'*64,approval_sha256='c'*64)
    value=compact(result,'B0')
    assert not any(t in json.dumps(value) for t in ('DO_NOT_UPLOAD','SECRET','PRIVATE','claims','references','question'))
    assert all(r['human_pass'] is None for r in value['rows'])
