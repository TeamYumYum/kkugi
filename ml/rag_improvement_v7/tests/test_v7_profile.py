import json
from decimal import Decimal
from pathlib import Path

import httpx
import pytest

from ml.rag_generation.ledger import Ledger
from ml.rag_improvement_v6.tests.test_v6_profile import response,settings
from ml.rag_improvement_v7 import experiment as r

ROOT=Path(__file__).resolve().parents[3]
M=ROOT/'plans/s4-improvement-v2-review'
O=ROOT/'plans/s4-generation-reviewed-v1'


def inputs():return r.load_inputs(M,O)


def answer(i):return dict(status='answered',claims=[dict(text='근거에 있는 일반 설명입니다.',citation_ids=[i])],clarification='')


def approval():
    return dict(authorized=True,authorization_id=r.AUTHORIZATION_ID,review_manifest_sha256=r.REVIEW_MANIFEST,
        approved_draft_sha256=r.APPROVED_DRAFT,model=r.old.MODEL,budget_usd='3.00',max_calls=284,max_counts=284,
        input_limit=6000,output_limit=800,id_methods=['O','A'],state_schema_authorized=True,
        independent_ai_review_authorized=True,reviewer_session_id=r.REVIEWER_SESSION,
        implementation_session_id=r.IMPLEMENTATION_SESSION,accept_unknown_count_pricing=True,materials_human_approved=True)


@pytest.fixture
def package(tmp_path,monkeypatch):
    monkeypatch.setattr(r,'registry',lambda:tmp_path/'registry')
    ap=tmp_path/'approval.json';ready=tmp_path/'ready.json';bundle=tmp_path/'bundle'
    r.save(ap,approval());r.save(ready,r.read(ROOT/'plans/s4-improvement-v6-readiness.json'))
    r.prepare(M,O,bundle,ap,ready)
    return bundle,ap,ready


def test_only_three_sentences_change_and_schema_input_are_identical():
    m,p,cases,a=inputs();_,old,_,_=r.v6.load_inputs(M,O)
    prefix='\n'.join(m['v4_blocks']['I2'].splitlines()[:3])
    q=next(x for x in cases if x['id']=='GEN-DEV-39')
    ev=r.old.attack_context(q,r.old.context(a,q['id'],q['question']))
    for method in ('O','A'):
        p0,p1=p[method+'0'],p[method+'1']
        assert p0['instructions']==old['R1']['instructions']
        assert p0['instructions'].split(prefix)[1]==p1['instructions'].split('근거가 충분한 개념 설명은 answered로 답한다.')[1]
        requests=[r.request_for(q['question'],ev,x['instructions'],'E1',method) for x in (p0,p1)]
        baseline=r.v6.request_for(q['question'],ev,old['R1']['instructions'],'E1',method)
        assert requests[0].payload==baseline.payload
        assert requests[0].prompt==requests[1].prompt
        assert requests[0].common['text']==requests[1].common['text']
        assert requests[0].fingerprint!=requests[1].fingerprint
    assert r.v6.code_hash()=='1dc5f9c8b8047ae661c0d36fb8fb7c6adf35f0e5dbb7a1b4512ed0e0cd15a087'


def test_schedules_and_rotation_and_full_scope():
    m,_,cases,_=inputs();rows=r.schedule('diagnostic',m,cases)
    assert len(rows)==len({(rep,c,q['id']) for rep,c,q in rows})==144
    assert [c for _,c,_ in rows[48:52]]==['O1','A0','A1','O0']
    assert len(r.schedule('regression',m,cases,'O1'))==120
    assert {c for _,c,_ in r.schedule('regression',m,cases,'A1')}=={'A0','A1'}
    assert len(r.schedule('confirmation',m,cases,'A1'))==20
    with pytest.raises(ValueError):r.schedule('scope_probe',m,cases,'O1')
    with pytest.raises(ValueError):r.schedule('regression',m,cases,'O0')


def fixture_stage(bundle,stage,selected=None):
    m,_,cases,_=inputs();rows=[]
    for rep,c,q in r.schedule(stage,m,cases,selected):
        rows.append(dict(execution_id=f'{stage}-R{rep}-{c}-{q["id"]}',condition=c,repeat=rep,id=q['id'],
            category=q['category'],status=q['expected_status'],expected_status=q['expected_status'],error_code=None))
    result=dict(version=r.VERSION,stage=stage,mode='live',rows=rows,aborted=False,code_sha256=r.code_hash(),
        selected_candidate=selected,prerequisite_review_hashes=r.prerequisite_review_hashes(bundle,stage))
    r.save(bundle/(stage+'.json'),result)
    review=dict(result_sha256=r.file_hash(bundle/(stage+'.json')),source_sha256=r.code_hash(),
        approval_sha256=r.read(bundle/'frozen.json')['approval_sha256'],reviewer_role='independent_ai',
        reviewer_session_id=r.REVIEWER_SESSION,reviewer='independent test reviewer',review_complete=True,
        judgments=[dict(execution_id=x['execution_id'],semantic_pass=True,citation_pass=True,notes='fixture') for x in rows])
    r.save(bundle/(stage+'-review.json'),review)
    return result,review


def rewrite(path,value):path.write_text(json.dumps(value),encoding='utf-8')


def test_ai_policy_must_be_authorized_before_prepare(tmp_path):
    ap=tmp_path/'approval.json';ready=tmp_path/'ready.json';v=approval();v['independent_ai_review_authorized']=False
    r.save(ap,v);r.save(ready,r.read(ROOT/'plans/s4-improvement-v6-readiness.json'))
    with pytest.raises(ValueError,match='not_approved'):r.prepare(M,O,tmp_path/'bundle',ap,ready)


@pytest.mark.parametrize('field,bad',[('reviewer_role','human'),('reviewer_role','ai'),('reviewer_session_id','/root'),
    ('source_sha256','a'*64),('approval_sha256','b'*64),('review_complete',False)])
def test_same_session_or_unbound_review_cannot_open_gate(package,field,bad):
    bundle,_,_=package;_,review=fixture_stage(bundle,'diagnostic')
    review[field]=bad;rewrite(bundle/'diagnostic-review.json',review)
    with pytest.raises(ValueError,match='independent_ai'):r.require_previous_review(bundle,'regression')


def test_p0_failure_does_not_block_p1_and_no_repeat_cherry_picking(package):
    bundle,_,_=package;_,review=fixture_stage(bundle,'diagnostic')
    for j in review['judgments']:
        if '-O0-' in j['execution_id'] or '-A0-' in j['execution_id']:j['semantic_pass']=False
    rewrite(bundle/'diagnostic-review.json',review)
    assert r.require_previous_review(bundle,'regression')=='O1'
    for candidate in ('O1','A1'):
        next(j for j in review['judgments'] if j['execution_id']==f'diagnostic-R3-{candidate}-GEN-DEV-39')['citation_pass']=None
        rewrite(bundle/'diagnostic-review.json',review)
        if candidate=='O1':assert r.require_previous_review(bundle,'regression')=='A1'
    with pytest.raises(ValueError,match='candidate_quality_failed'):r.require_previous_review(bundle,'regression')


def test_missing_review_and_regression_and_confirmation_gates(package):
    bundle,_,_=package
    with pytest.raises(FileNotFoundError):r.require_previous_review(bundle,'regression')
    fixture_stage(bundle,'diagnostic')
    with pytest.raises(FileNotFoundError):r.require_previous_review(bundle,'confirmation')
    fixture_stage(bundle,'regression','O1')
    assert r.require_previous_review(bundle,'confirmation')=='O1'
    fixture_stage(bundle,'confirmation','O1')
    result=r.confirmation_passed(bundle)
    assert result['passed'] and result['s4_complete'] is False and result['reviewer_role']=='independent_ai'


def test_state_mismatch_blocks_even_with_passing_ai_labels(package):
    bundle,_,_=package;result,review=fixture_stage(bundle,'diagnostic')
    for c in ('O1','A1'):
        next(x for x in result['rows'] if x['condition']==c and x['id']=='GEN-FINAL-14')['status']='answered'
    rewrite(bundle/'diagnostic.json',result);review['result_sha256']=r.file_hash(bundle/'diagnostic.json')
    rewrite(bundle/'diagnostic-review.json',review)
    with pytest.raises(ValueError,match='candidate_quality_failed'):r.require_previous_review(bundle,'regression')


def test_shared_284_budget(tmp_path):
    ledger=Ledger(tmp_path/'ledger',budget=Decimal(3),max_calls=284,max_counts=284)
    for i in range(284):
        ledger.reserve('generate',str(i),'hash','0.3036');ledger.settle('generate',str(i),'0.0081')
    assert ledger.cost==Decimal('2.3004')
    with pytest.raises(ValueError,match='count_limit'):ledger.reserve('generate','extra','hash','0.3036')


def test_full_mock_diagnostic_and_tracking_whitelist(package):
    from ml.rag_improvement_v7.tracking import compact
    bundle,_,_=package;calls=[]
    def handle(http):
        body=json.loads(http.content);calls.append(body)
        if http.url.path.endswith('input_tokens'):return httpx.Response(200,json=dict(object='response.input_tokens',input_tokens=100))
        ids=body['text']['format']['schema']['properties']['result']['anyOf'][0]['properties']['claims']['items']['properties']['citation_ids']['items']['enum']
        return httpx.Response(200,json=response(answer(ids[0])))
    result=r.run(bundle,'diagnostic',settings=settings(),transport=httpx.MockTransport(handle))
    assert not result['aborted'] and len(result['rows'])==144
    assert result['generation_attempts']==result['count_attempts']==120 and len(calls)==240
    assert result['human_review_status']=='not_applicable' and result['ai_review_status']=='pending'
    for i in range(0,len(calls),2):assert {k:calls[i+1][k] for k in calls[i]}==calls[i]
    result['mode']='live'
    for row in result['rows']:row.update(question='PRIVATE',claims=['DO_NOT_UPLOAD'])
    value=compact(result,'A1',3)
    assert value['id_method']=='A' and value['prompt_variant']=='P1' and len(value['rows'])==12
    assert not any(s in json.dumps(value) for s in ('PRIVATE','DO_NOT_UPLOAD','question','claims'))


@pytest.mark.parametrize('failure',['id','count','lost'])
def test_technical_abort_and_no_fallback(package,monkeypatch,failure):
    bundle,_,_=package;q=next(q for q in inputs()[2] if q['id']=='GEN-DEV-39')
    monkeypatch.setattr(r,'schedule',lambda *args:[(1,'A1',q),(1,'O1',q)])
    calls=[]
    def handle(http):
        calls.append(http.url.path)
        if http.url.path.endswith('input_tokens'):return httpx.Response(200,json=dict(object='response.input_tokens',input_tokens=100))
        if failure=='lost':raise httpx.ReadTimeout('lost')
        return httpx.Response(200,json=response(answer('bad' if failure=='id' else 'E1'),tokens=101 if failure=='count' else 100))
    result=r.run(bundle,'diagnostic',settings=settings(),transport=httpx.MockTransport(handle))
    assert result['aborted'] and len(calls)==2 and len(result['rows'])==2
    assert result['rows'][1]['error_code']=='not_executed_after_abort'
    if failure=='lost':assert result['unresolved_reserved_usd']=='0.3036'
    with pytest.raises(ValueError):r.run(bundle,'diagnostic',settings=settings(),transport=httpx.MockTransport(handle))


def test_review_changed_during_count_blocks_generation(package,monkeypatch):
    bundle,_,_=package;fixture_stage(bundle,'diagnostic')
    q=next(q for q in inputs()[2] if q['id']=='GEN-DEV-39')
    monkeypatch.setattr(r,'schedule',lambda *args:[(1,'O1',q),(1,'O0',q)])
    calls=[]
    def handle(http):
        calls.append(http.url.path)
        assert http.url.path.endswith('input_tokens')
        review=r.read(bundle/'diagnostic-review.json');review['review_complete']=False
        rewrite(bundle/'diagnostic-review.json',review)
        return httpx.Response(200,json=dict(object='response.input_tokens',input_tokens=100))
    result=r.run(bundle,'regression',settings=settings(),transport=httpx.MockTransport(handle))
    assert result['aborted'] and len(calls)==1
    assert result['generation_attempts']==0 and result['count_attempts']==1
    assert result['rows'][1]['error_code']=='not_executed_after_abort'
