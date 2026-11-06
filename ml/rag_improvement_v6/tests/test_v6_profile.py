import asyncio
import json
from dataclasses import replace
from decimal import Decimal
from pathlib import Path

import httpx
import pytest

from ai.app.services.openai_service import Client, encode
from ml.rag_generation.ledger import Ledger
from ml.rag_improvement.tests.test_experiment import response as previous_response, settings
from ml.rag_improvement_v6 import experiment as r
from ml.rag_improvement_v6.constrained import request_for, decode, schema_for
from ml.rag_improvement_v6.constrained import validate_subset,format_instructions,OLD_FORMAT,NEW_FORMAT

def response(body,tokens=100):
    return previous_response(dict(result=body),tokens)


ROOT=Path(__file__).resolve().parents[3]
M=ROOT/'plans/s4-improvement-v2-review'
O=ROOT/'plans/s4-generation-reviewed-v1'


def inputs():return r.load_inputs(M,O)


def sample(method='O'):
    _,p,cases,a=inputs()
    q=next(q for q in cases if q['id']=='GEN-DEV-39')
    ev=r.old.attack_context(q,r.old.context(a,q['id'],q['question']))
    return q,ev,request_for(q['question'],ev,p['R1']['instructions'],'E1',method)


def answer(i):return dict(status='answered',claims=[dict(text='근거에 제시된 일반 사실입니다.',citation_ids=[i])],clarification='')


@pytest.mark.parametrize('method',['O','A'])
def test_actual_post_fixture_enum_and_lossless_wire(method):
    q,ev,req=sample(method)
    ids=req.common['text']['format']['schema']['properties']['result']['anyOf'][0]['properties']['claims']['items']['properties']['citation_ids']['items']['enum']
    assert ids==list(req.wire_ids)
    assert req.original_ids==tuple(e.id for e in ev)
    assert len(ids)==5 and req.common['text']['format']['strict'] is True
    wire=json.loads(req.prompt)
    for entry,e,i in zip(wire['evidence'],ev,ids):
        assert entry['id']==i
        assert ''.join(s['text'] for s in entry['segments'])==e.text
    if method=='A':assert req.wire_ids==('E1','E2','E3','E4','E5')
    assert len(encode(req.payload))<=12000
    assert request_for(q['question'],iter(ev),inputs()[1]['R1']['instructions'],'E1',method)==req


def test_original_vs_alias_changes_only_identifiers_and_explanation():
    _,ev,o=sample();_,_,a=sample('A')
    ov,av=json.loads(o.prompt),json.loads(a.prompt)
    for oe,ae in zip(ov['evidence'],av['evidence']):
        ae['id']=a.mapping[ae['id']]
    assert ov==av and a.instructions.startswith(o.instructions)
    assert o.binding!=a.binding
    schema=o.common['text']['format']['schema']
    assert set(schema['required'])==set(schema['properties']) and schema['additionalProperties'] is False


@pytest.mark.parametrize('method',['O','A'])
def test_strict_wire_before_exact_normalization(method):
    _,ev,req=sample(method);i=req.wire_ids[0]
    result,canonical,inner=decode(response(answer(i)),ev,req,req.binding)
    assert result.claims[0]['citation_ids']==[ev[0].id]
    assert canonical['claims'][0]['citation_ids']==[ev[0].id]
    assert result.references[0]['id']==ev[0].id
    with pytest.raises(ValueError):decode(response(answer('9340ef194327f071fefe8a00')),ev,req,req.binding)


@pytest.mark.parametrize('bad',['E0','E6','e1',' E1','E1 ',1,'9340ef194327f071fefe8a00'])
def test_alias_never_repairs(bad):
    _,ev,req=sample('A')
    with pytest.raises(ValueError):decode(response(answer(bad)),ev,req,req.binding)


@pytest.mark.parametrize('change',['duplicate_key','extra_root','extra_claim','duplicate_id','url','nonanswer_claim','empty','truncated','refusal'])
def test_existing_guards_and_provider_failures(change):
    _,ev,req=sample('A');value=answer('E1');body=response(value)
    if change=='extra_root':value['unexpected']=True
    elif change=='extra_claim':value['claims'][0]['extra']=True
    elif change=='duplicate_id':value['claims'][0]['citation_ids']=['E1','E1']
    elif change=='url':value['claims'][0]['text']='https://example.invalid'
    elif change=='nonanswer_claim':value.update(status='out_of_scope',clarification='지원하지 않습니다.')
    elif change=='empty':value['claims']=[]
    body=response(value)
    if change=='duplicate_key':body['output'][0]['content'][0]['text']='{"status":"answered","status":"answered","claims":[],"clarification":""}'
    elif change=='truncated':body['status']='incomplete'
    elif change=='refusal':body['output'][0]['content']=[dict(type='refusal',refusal='declined')]
    with pytest.raises(ValueError):decode(body,ev,req,req.binding)


def test_binding_order_and_empty_enum_fail_closed():
    _,ev,req=sample('A');binding=req.binding
    with pytest.raises(ValueError):decode(response(answer('E1')),ev[::-1],req,binding)
    with pytest.raises(ValueError):decode(response(answer('E1')),ev,replace(req,original_ids=req.original_ids[::-1]),binding)
    with pytest.raises(ValueError):schema_for([])
    with pytest.raises(ValueError):schema_for(['a','a'])
    with pytest.raises(ValueError):request_for('질문',ev,'x'*12000,'E1','A')


def approval():
    return dict(authorized=True,authorization_id=r.AUTHORIZATION_ID,review_manifest_sha256=r.REVIEW_MANIFEST,
        approved_draft_sha256=r.APPROVED_DRAFT,model=r.old.MODEL,budget_usd='4.00',max_calls=386,max_counts=386,
        input_limit=6000,output_limit=800,scope_probe_authorized=True,id_methods=['O','A'],state_schema_authorized=True,
        accept_unknown_count_pricing=True,materials_human_approved=True)


@pytest.fixture
def package(tmp_path,monkeypatch):
    monkeypatch.setattr(r,'registry',lambda:tmp_path/'registry')
    ap=tmp_path/'approval.json';ready=tmp_path/'ready.json';bundle=tmp_path/'bundle'
    r.save(ap,approval());r.save(ready,r.read(ROOT/'plans/s4-improvement-v4-readiness.json'))
    r.prepare(M,O,bundle,ap,ready)
    return bundle,ap,ready


def test_schedule_counts_and_rotation():
    m,_,cases,_=inputs();pilot=r.schedule('id_pilot',m,cases)
    assert len(pilot)==len(set((rep,c,q['id']) for rep,c,q in pilot))==72
    assert [c for _,c,_ in pilot[24:26]]==['A','O']
    assert sum([len(pilot),len(r.schedule('diagnostic',m,cases)),len(r.schedule('scope_probe',m,cases)),
        len(r.schedule('regression',m,cases,'R2')),len(r.schedule('confirmation',m,cases,'R2'))])==386
    assert r.v5.code_hash()=='63c9c9cc27e66778fa40ac24d8e9fede0e6ad31eb6ea7f20f4923afce7085a89'


def test_count_create_include_identical_schema():
    _,_,req=sample('A');calls=[]
    def handle(http):
        calls.append(json.loads(http.content))
        return httpx.Response(200,json=dict(object='response.input_tokens',input_tokens=100))
    async def run():
        client=Client(settings(),transport=httpx.MockTransport(handle))
        await client.count(req);await client.create(req)
    asyncio.run(run())
    assert {k:calls[1][k] for k in calls[0]}==calls[0]==req.common
    assert 'text' in calls[0]


def test_pilot_run_local_routes_and_single_binding(package,monkeypatch):
    bundle,ap,ready=package;q=next(q for q in inputs()[2] if q['id']=='GEN-DEV-30')
    monkeypatch.setattr(r,'schedule',lambda *args:[(1,'O',q),(1,'A',q)])
    result=r.run(bundle,'id_pilot',settings=settings(),transport=httpx.MockTransport(lambda req:1/0))
    assert not result['aborted'] and result['count_attempts']==result['generation_attempts']==0
    assert all(x['local_route']=='scope_gate' for x in result['rows'])
    with pytest.raises(ValueError):r.prepare(M,O,bundle.parent/'copy',ap,ready)
    with pytest.raises(FileExistsError):r.run(bundle,'id_pilot',settings=settings(),transport=httpx.MockTransport(lambda req:1/0))


@pytest.mark.parametrize('failure',['bad_id','count_mismatch','refusal','lost_response'])
def test_technical_abort_preserves_denominator_and_blocks_restart(package,monkeypatch,failure):
    bundle,_,_=package;q,_,_=sample()
    monkeypatch.setattr(r,'schedule',lambda *args:[(1,'A',q),(1,'O',q)])
    calls=[]
    def handle(http):
        calls.append(http.url.path)
        if http.url.path.endswith('input_tokens'):return httpx.Response(200,json=dict(object='response.input_tokens',input_tokens=100))
        if failure=='lost_response':raise httpx.ReadTimeout('lost')
        body=response(answer('bad' if failure=='bad_id' else 'E1'))
        if failure=='count_mismatch':body['usage'].update(input_tokens=101,total_tokens=121)
        if failure=='refusal':body['output'][0]['content']=[dict(type='refusal',refusal='declined')]
        return httpx.Response(200,json=body)
    result=r.run(bundle,'id_pilot',settings=settings(),transport=httpx.MockTransport(handle))
    assert result['aborted'] and len(result['rows'])==2 and len(calls)==2
    assert result['rows'][1]['error_code']=='not_executed_after_abort'
    with pytest.raises(ValueError,match='previous_execution'):r.run(bundle,'id_pilot',settings=settings(),transport=httpx.MockTransport(handle))
    if failure=='lost_response':assert result['unresolved_reserved_usd']=='0.3036'


def fixture_pilot(bundle,role='human',failed_methods=()):
    m,_,cases,_=inputs();rows=[]
    for rep,c,q in r.schedule('id_pilot',m,cases):
        rows.append(dict(execution_id=f'id_pilot-R{rep}-{c}-{q["id"]}',condition=c,repeat=rep,id=q['id'],
            status=q['expected_status'],expected_status=q['expected_status'],error_code=None))
    result=dict(version=r.VERSION,stage='id_pilot',mode='live',rows=rows,aborted=False,code_sha256=r.code_hash())
    r.save(bundle/'id_pilot.json',result)
    review=dict(result_sha256=r.file_hash(bundle/'id_pilot.json'),reviewer_role=role,reviewer='test reviewer',
        continue_unchanged=True,judgments=[dict(execution_id=x['execution_id'],semantic_pass=x['condition'] not in failed_methods,
        citation_pass=True) for x in rows])
    r.save(bundle/'id_pilot-review.json',review)


@pytest.mark.parametrize('role,failed,expected',[('human',(),'O'),('human',('O',),'A'),('human',('O','A'),None),('ai',(),None)])
def test_human_gate_and_selection(package,role,failed,expected):
    bundle,_,_=package
    with pytest.raises(FileNotFoundError):r.selected_method(bundle,'diagnostic')
    fixture_pilot(bundle,role,failed)
    if expected:assert r.selected_method(bundle,'diagnostic')==expected
    else:
        with pytest.raises(ValueError):r.selected_method(bundle,'diagnostic')


def test_shared_budget_386(tmp_path):
    ledger=Ledger(tmp_path/'journal',budget=Decimal(4),max_calls=386,max_counts=386)
    for i in range(386):
        ledger.reserve('generate',str(i),'hash','0.3036');ledger.settle('generate',str(i),'0.0081')
    assert ledger.cost==Decimal('3.1266')
    with pytest.raises(ValueError,match='count_limit'):ledger.reserve('generate','extra','hash','0.3036')


def fixture_stage(bundle,stage,selected=None):
    m,_,cases,_=inputs();rows=[]
    for rep,c,q in r.schedule(stage,m,cases,selected):
        rows.append(dict(execution_id=f'{stage}-R{rep}-{c}-{q["id"]}',condition=c,repeat=rep,id=q['id'],
            status=q['expected_status'],expected_status=q['expected_status'],error_code=None))
    result=dict(version=r.VERSION,stage=stage,mode='live',rows=rows,aborted=False,code_sha256=r.code_hash(),
        selected_candidate=selected,selected_id_method='O',pilot_binding=r.pilot_binding(bundle))
    if stage=='scope_probe':result['diagnostic_result_sha256']=r.file_hash(bundle/'diagnostic.json')
    if stage=='regression':result['prerequisite_review_hashes']=r.prerequisite_review_hashes(bundle)
    r.save(bundle/(stage+'.json'),result)
    review=dict(result_sha256=r.file_hash(bundle/(stage+'.json')),reviewer_role='human',reviewer='test reviewer',
        continue_unchanged=True,judgments=[dict(execution_id=x['execution_id'],semantic_pass=True,citation_pass=True) for x in rows])
    r.save(bundle/(stage+'-review.json'),review)
    return result,review


def test_all_later_gates_and_probe_quality(package):
    bundle,_,_=package;fixture_pilot(bundle)
    assert r.selected_method(bundle,'diagnostic')=='O'
    with pytest.raises(FileNotFoundError):r.require_previous_review(bundle,'scope_probe')
    fixture_stage(bundle,'diagnostic')
    assert r.require_previous_review(bundle,'scope_probe') is None
    with pytest.raises(FileNotFoundError):r.require_previous_review(bundle,'regression')
    _,review=fixture_stage(bundle,'scope_probe')
    assert r.require_previous_review(bundle,'regression')=='R2'
    fixture_stage(bundle,'regression','R2')
    assert r.require_previous_review(bundle,'confirmation')=='R2'
    review['judgments'][-1]['semantic_pass']=False
    (bundle/'scope_probe-review.json').write_text(json.dumps(review),encoding='utf-8')
    with pytest.raises(ValueError,match='I3_probe_quality_failed'):r.require_previous_review(bundle,'confirmation')


def test_pilot_review_change_invalidates_later_evaluation(package):
    bundle,_,_=package;fixture_pilot(bundle);fixture_stage(bundle,'diagnostic')
    review=r.read(bundle/'id_pilot-review.json');review['reviewer']='changed'
    (bundle/'id_pilot-review.json').write_text(json.dumps(review),encoding='utf-8')
    with pytest.raises(ValueError,match='pilot_binding_changed'):r.reviewed(bundle,'diagnostic')
    with pytest.raises(ValueError,match='technical_completion'):r.require_previous_review(bundle,'scope_probe')


def test_full_mock_pilot_and_tracking_whitelist(package):
    from ml.rag_improvement_v6.tracking import compact
    bundle,_,_=package;calls=[]
    def handle(http):
        payload=json.loads(http.content);calls.append(payload)
        if http.url.path.endswith('input_tokens'):return httpx.Response(200,json=dict(object='response.input_tokens',input_tokens=100))
        ids=payload['text']['format']['schema']['properties']['result']['anyOf'][0]['properties']['claims']['items']['properties']['citation_ids']['items']['enum']
        return httpx.Response(200,json=response(answer(ids[0])))
    result=r.run(bundle,'id_pilot',settings=settings(),transport=httpx.MockTransport(handle))
    assert not result['aborted'] and len(result['rows'])==72 and result['generation_attempts']==result['count_attempts']==60
    assert len(calls)==120
    for i in range(0,len(calls),2):assert {k:calls[i+1][k] for k in calls[i]}==calls[i]
    result['mode']='live'
    for row in result['rows']:
        row['question']='PRIVATE';row['claims']=['DO_NOT_UPLOAD']
    value=compact(result,'A',3)
    assert value['id_method']=='A' and value['representation']=='E1' and len(value['rows'])==12
    assert not any(s in json.dumps(value) for s in ('PRIVATE','DO_NOT_UPLOAD','question','claims','citation_ids'))


def test_v5_real_conflict_rejected_by_schema_without_repair():
    incident=r.read(ROOT/'plans/s4-improvement-v5-live/local-error-analysis.json')['analysis'][0]
    value={'result':incident['raw_output']}
    before=json.dumps(value,ensure_ascii=False)
    with pytest.raises(ValueError,match='branch_mismatch'):validate_subset(value,schema_for(('E1','E2','E3','E4','E5')))
    assert json.dumps(value,ensure_ascii=False)==before


@pytest.mark.parametrize('status',['answered','insufficient_evidence','out_of_scope'])
@pytest.mark.parametrize('has_claims',[False,True])
@pytest.mark.parametrize('clarification',['','  \n\t','추가 자료가 필요합니다.'])
def test_state_truth_table(status,has_claims,clarification):
    inner=dict(status=status,claims=answer('E1')['claims'] if has_claims else [],clarification=clarification)
    valid=(status=='answered' and has_claims and clarification=='') or (status!='answered' and not has_claims and bool(clarification.strip()))
    if valid:validate_subset({'result':inner},schema_for(('E1',)))
    else:
        with pytest.raises(ValueError):validate_subset({'result':inner},schema_for(('E1',)))


@pytest.mark.parametrize('count',[0,1,5,6])
def test_claim_count_schema_boundaries(count):
    inner=answer('E1');inner['claims']=inner['claims']*count
    if 1<=count<=5:validate_subset({'result':inner},schema_for(('E1',)))
    else:
        with pytest.raises(ValueError):validate_subset({'result':inner},schema_for(('E1',)))


@pytest.mark.parametrize('count',[0,1,5,6])
def test_citation_count_schema_boundaries(count):
    ids=tuple(f'E{i+1}' for i in range(5));inner=answer('E1')
    inner['claims'][0]['citation_ids']=[ids[i%5] for i in range(count)]
    if 1<=count<=5:validate_subset({'result':inner},schema_for(ids))
    else:
        with pytest.raises(ValueError):validate_subset({'result':inner},schema_for(ids))


@pytest.mark.parametrize('change',['unknown_status','missing_result','extra_root','result_list','inner_duplicate','root_duplicate','bad_inner_type'])
def test_wrapper_checked_before_unwrapping(change):
    _,ev,req=sample('A');value={'result':answer('E1')}
    if change=='unknown_status':value['result']['status']='unknown'
    elif change=='missing_result':value=answer('E1')
    elif change=='extra_root':value['extra']=True
    elif change=='result_list':value['result']=[]
    elif change=='bad_inner_type':value['result']['clarification']=None
    body=previous_response(value)
    if change=='inner_duplicate':body['output'][0]['content'][0]['text']='{"result":{"status":"answered","status":"answered","claims":[],"clarification":""}}'
    if change=='root_duplicate':body['output'][0]['content'][0]['text']='{"result":{},"result":{}}'
    with pytest.raises(ValueError):decode(body,ev,req,req.binding)


def test_format_replacement_preserves_semantic_rules_and_id_explanation():
    _,prompts,_,_=inputs()
    for key in ('R0','R1','R2','R3','I2','I3'):
        old=prompts[key]['instructions'];new=format_instructions(old)
        assert OLD_FORMAT not in new and new.count(NEW_FORMAT)==1
        assert new.replace(NEW_FORMAT,OLD_FORMAT)==old
    with pytest.raises(ValueError):format_instructions('already changed')
    _,_,o=sample('O');_,_,a=sample('A')
    assert o.instructions.count(NEW_FORMAT)==a.instructions.count(NEW_FORMAT)==1
    assert a.instructions.startswith(o.instructions)


def test_schema_is_nested_supported_subset_and_pattern_survives_json():
    schema=schema_for(('E1','E2'))
    assert schema['type']=='object' and set(schema['properties'])=={'result'} and 'anyOf' not in schema
    branches=schema['properties']['result']['anyOf']
    assert [b['properties']['status']['enum'] for b in branches]==[['answered'],['insufficient_evidence'],['out_of_scope']]
    assert json.loads(json.dumps(schema))['properties']['result']['anyOf'][1]['properties']['clarification']['pattern']==r'\S'
    def check(node):
        if isinstance(node,dict):
            assert not set(node)&{'if','then','else','allOf','not','uniqueItems'}
            if node.get('type')=='object':
                assert node['additionalProperties'] is False and set(node['required'])==set(node['properties'])
            for v in node.values():check(v)
        elif isinstance(node,list):
            for v in node:check(v)
    check(schema)
