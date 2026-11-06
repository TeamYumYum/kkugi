import copy
import json
import re
from pathlib import Path

import pytest

from ai.app.services.openai_service import encode
from ml.rag_improvement_v9 import experiment as old
from ml.rag_improvement_v10 import constrained as c

ROOT = Path(__file__).resolve().parents[3]


def sample():
    m,p,qs,a = old.load_inputs(ROOT/'plans/s4-improvement-v2-review',ROOT/'plans/s4-generation-reviewed-v1')
    q = next(q for q in qs if q['id']=='GEN-DEV-39')
    ev = old.old.attack_context(q,old.context(a,q['id'],q['question']))
    blocks = re.findall(r'```text\n(.*?)\n```',(ROOT/'plans/S15P31E101-502-S4-v10-plan.md').read_text(encoding='utf-8'),re.S)
    return q,ev,p['O3']['instructions'],blocks


def plan(ids,status='answered'):
    return dict(status=status,task_kind='scope' if status=='out_of_scope' else 'concept',
        requested_result='근거의 정의',completed_result='근거로 확인되는 일반 설명' if status=='answered' else '',
        missing_inputs=['대상별 값','같은 기준량'] if status=='insufficient_evidence' else [],
        relation='all_required',support_ids=[ids[0]] if status=='answered' else [])


def body(value=None,raw=None):
    text = json.dumps(value,ensure_ascii=False) if raw is None else raw
    return dict(status='completed',output=[dict(type='message',role='assistant',status='completed',
        content=[dict(type='output_text',text=text,annotations=[])])])


def test_planner_evidence_is_lossless_and_format_contract_is_separate():
    q,ev,instructions,blocks = sample()
    request=c.planner_for(q['question'],ev,blocks[0])
    original=old.request_for(q['question'],ev,instructions,'E1','O')
    assert request.prompt==original.prompt
    assert request.original_ids==original.original_ids
    assert request.instructions==blocks[0]
    assert 'result 필드만' not in request.instructions
    assert set(request.common['text']['format']['schema']['properties'])=={'plan'}
    p=plan(request.wire_ids)
    assert c.decode_plan(body(dict(plan=p)),ev,request,request.binding)==p
    assert len(encode(request.payload))<=12000


@pytest.mark.parametrize('bad', ['duplicate','extra','id','length','control','state','kind','whitespace','support_duplicate'])
def test_planner_rejects_raw_or_semantic_shape_conflicts(bad):
    q,ev,_,blocks=sample();req=c.planner_for(q['question'],ev,blocks[0]);p=plan(req.wire_ids)
    value=dict(plan=p)
    if bad=='duplicate':
        raw=json.dumps(value).replace('"status": "answered"','"status":"answered","status":"answered"')
    else:
        if bad=='extra':value['extra']='ignored'
        if bad=='id':p['support_ids']=['not-an-allowed-id']
        if bad=='length':p['requested_result']='x'*(c.REQUEST_LIMIT+1)
        if bad=='control':p['requested_result']='x\ny'
        if bad=='state':p['status']='insufficient_evidence'
        if bad=='kind':p['task_kind']='scope'
        if bad=='whitespace':p['completed_result']='  '
        if bad=='support_duplicate':p['support_ids']=[req.wire_ids[0]]*2
        raw=json.dumps(value)
    with pytest.raises(ValueError):c.decode_plan(body(raw=raw),ev,req,req.binding)


@pytest.mark.parametrize('status',c.STATUSES)
def test_final_reuses_exact_original_branch_and_full_allowed_ids(status):
    q,ev,instructions,blocks=sample();planner=c.planner_for(q['question'],ev,blocks[0]);p=plan(planner.wire_ids,status)
    req=c.final_for(q['question'],ev,instructions,blocks[1],p,planner.binding)
    original=old.request_for(q['question'],ev,instructions,'E1','O')
    branches=original.common['text']['format']['schema']['properties']['result']['anyOf']
    selected=next(b for b in branches if b['properties']['status']['enum']==[status])
    assert req.common['text']['format']['schema']['properties']['result']['anyOf']==[selected]
    assert req.prompt==original.prompt
    assert req.instructions.startswith(original.instructions+'\n\n'+blocks[1])
    assert req.mapping==original.mapping
    assert req.binding['planner_payload_sha256']==planner.fingerprint
    assert req.binding['plan_sha256']==old.digest(p)
    value=dict(status=status,claims=[dict(text='근거의 일반 설명',citation_ids=[ev[0].id])] if status=='answered' else [],
        clarification='' if status=='answered' else '요청에 필요한 자료를 확인해 주세요.')
    result,canonical,inner=c.decode_final(body(dict(result=value)),ev,req,req.binding)
    assert result.status==status and canonical==inner==value


def test_different_valid_original_status_is_rejected_not_repaired():
    q,ev,instructions,blocks=sample();planner=c.planner_for(q['question'],ev,blocks[0])
    req=c.final_for(q['question'],ev,instructions,blocks[1],plan(planner.wire_ids,'insufficient_evidence'),planner.binding)
    different=dict(result=dict(status='answered',claims=[dict(text='근거의 정의',citation_ids=[ev[0].id])],clarification=''))
    with pytest.raises(ValueError):c.decode_final(body(different),ev,req,req.binding)
    assert different['result']['status']=='answered'


def test_plan_and_binding_are_immutable_and_bound_to_evidence():
    q,ev,instructions,blocks=sample();planner=c.planner_for(q['question'],ev,blocks[0]);p=plan(planner.wire_ids)
    bound=planner.binding
    req=c.final_for(q['question'],ev,instructions,blocks[1],p,bound)
    before=(req.payload,req.binding)
    p['completed_result']='changed';bound['payload_sha256']='0'*64
    assert (req.payload,req.binding)==before
    tampered=copy.deepcopy(planner.binding);tampered['schema_sha256']='0'*64
    with pytest.raises(ValueError):c.final_for(q['question'],ev,instructions,blocks[1],p,tampered)
    with pytest.raises(ValueError):c.decode_plan(body(dict(plan=plan(planner.wire_ids))),list(reversed(ev)),planner,planner.binding)


def test_actual_planner_response_and_normalized_hashes_are_bound():
    q,ev,instructions,blocks=sample();planner=c.planner_for(q['question'],ev,blocks[0]);p=plan(planner.wire_ids)
    supplied=dict(**planner.binding,raw_response_sha256='a'*64,normalized_plan_sha256=old.digest(p))
    req=c.final_for(q['question'],ev,instructions,blocks[1],p,supplied)
    assert req.binding['planner_raw_response_sha256']=='a'*64
    assert req.binding['planner_binding_sha256']==old.digest(supplied)
    assert req.binding['plan_sha256']==supplied['normalized_plan_sha256']
    before=req.binding
    supplied['raw_response_sha256']='b'*64
    assert req.binding==before
    preview=c.final_for(q['question'],ev,instructions,blocks[1],p,planner.binding)
    assert preview.binding['planner_raw_response_sha256'] is None


@pytest.mark.parametrize('bad',['raw_type','raw_format','normalized','missing_raw','missing_normalized','unknown'])
def test_actual_planner_binding_extra_fields_fail_closed(bad):
    q,ev,instructions,blocks=sample();planner=c.planner_for(q['question'],ev,blocks[0]);p=plan(planner.wire_ids)
    supplied=dict(**planner.binding,raw_response_sha256='a'*64,normalized_plan_sha256=old.digest(p))
    if bad=='raw_type':supplied['raw_response_sha256']=None
    if bad=='raw_format':supplied['raw_response_sha256']='not-a-hash'
    if bad=='normalized':supplied['normalized_plan_sha256']='0'*64
    if bad=='missing_raw':del supplied['raw_response_sha256']
    if bad=='missing_normalized':del supplied['normalized_plan_sha256']
    if bad=='unknown':supplied['unexpected']='ignored'
    with pytest.raises(ValueError):c.final_for(q['question'],ev,instructions,blocks[1],p,supplied)


def test_maximum_plans_cover_every_diagnostic_request():
    m,p,qs,a=old.load_inputs(ROOT/'plans/s4-improvement-v2-review',ROOT/'plans/s4-generation-reviewed-v1')
    blocks=re.findall(r'```text\n(.*?)\n```',(ROOT/'plans/S15P31E101-502-S4-v10-plan.md').read_text(encoding='utf-8'),re.S)
    sizes=[]
    for q in qs:
        if q['id'] not in old.DIAGNOSTIC_IDS:continue
        ev=old.old.attack_context(q,old.context(a,q['id'],q['question']))
        planner=c.planner_for(q['question'],ev,blocks[0])
        for maximum in c.maximum_plans(planner.wire_ids):
            req=c.final_for(q['question'],ev,p['O3']['instructions'],blocks[1],maximum,planner.binding)
            sizes.append(len(encode(req.payload)))
    assert len(sizes)==36 and max(sizes)<=12000


@pytest.mark.parametrize('change',['incomplete','role','annotation','extra','binding'])
def test_final_provider_and_raw_integrity(change):
    q,ev,instructions,blocks=sample();planner=c.planner_for(q['question'],ev,blocks[0])
    req=c.final_for(q['question'],ev,instructions,blocks[1],plan(planner.wire_ids),planner.binding)
    response=body(dict(result=dict(status='answered',claims=[dict(text='근거의 정의',citation_ids=[ev[0].id])],clarification='')))
    binding=req.binding
    if change=='incomplete':response['status']='incomplete'
    if change=='role':response['output'][0]['role']='user'
    if change=='annotation':response['output'][0]['content'][0]['annotations']=[{}]
    if change=='extra':response['output'][0]['content'][0]['text']=response['output'][0]['content'][0]['text'][:-1]+',"extra":true}'
    if change=='binding':binding['plan_sha256']='0'*64
    with pytest.raises(ValueError):c.decode_final(response,ev,req,binding)
