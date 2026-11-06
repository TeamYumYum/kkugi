import copy
import json
import re
from pathlib import Path

import pytest

from ai.app.services.rag_prompt import SYSTEM
from ai.app.services.openai_service import encode
from ml.rag_improvement_v10.tests.test_v10_constrained import body, sample as old_sample
from ml.rag_improvement_v12 import constrained as c

ROOT=Path(__file__).resolve().parents[3]


def sample():
    q,evidence,_,_=old_sample()
    blocks=re.findall(r'```text\n(.*?)\n```',(ROOT/'plans/S15P31E101-502-S4-v11-plan.md').read_text(encoding='utf-8'),re.S)
    return q,evidence,blocks


def plan(ids):
    return dict(task_kind='calculation',requested_result='A requested result',
        paths=[dict(all_of=[dict(input='Numerator',evidence_ids=[ids[0]]),
                            dict(input='Denominator',evidence_ids=[])])])


def test_sufficient_paths_and_conjunctive_inputs_are_separate():
    q,ev,blocks=sample();req=c.planner_for(q['question'],ev,blocks[0]);p=plan(req.wire_ids)
    assert all('status' not in b['properties'] for b in req.common['text']['format']['schema']['properties']['plan']['anyOf'])
    assert c.decode_plan(body(dict(plan=p)),ev,req,req.binding)==p
    p['paths'].append(dict(all_of=[dict(input='Direct result per basis',evidence_ids=[])]))
    assert c.decode_plan(body(dict(plan=p)),ev,req,req.binding)==p
    assert req.original_ids==tuple(x.id for x in ev)


@pytest.mark.parametrize('bad',['extra','status','id','empty','long','whitespace','control','duplicate_id','duplicate_input','duplicate_path','scope_paths','no_paths','too_many_paths','too_many_inputs','duplicate_key'])
def test_decomposition_rejects_invalid_original_data(bad):
    q,ev,blocks=sample();req=c.planner_for(q['question'],ev,blocks[0]);p=plan(req.wire_ids)
    item=p['paths'][0]['all_of'][0]
    if bad=='extra':p['extra']='ignored'
    if bad=='status':p['status']='answered'
    if bad=='id':item['evidence_ids']=['FAKE-999']
    if bad=='empty':item['input']=''
    if bad=='long':item['input']='x'*(c.INPUT_LIMIT+1)
    if bad=='whitespace':item['input']='  '
    if bad=='control':item['input']='x\ny'
    if bad=='duplicate_id':item['evidence_ids']*=2
    if bad=='duplicate_input':p['paths'][0]['all_of'].append(copy.deepcopy(item))
    if bad=='duplicate_path':p['paths'].append(copy.deepcopy(p['paths'][0]))
    if bad=='scope_paths':p['task_kind']='scope'
    if bad=='no_paths':p['paths']=[]
    if bad=='too_many_paths':p['paths']*=3
    if bad=='too_many_inputs':p['paths'][0]['all_of']*=2
    raw=json.dumps(dict(plan=p))
    if bad=='duplicate_key':raw=raw.replace('"task_kind": "calculation"','"task_kind":"concept","task_kind":"calculation"')
    with pytest.raises(ValueError):c.decode_plan(body(raw=raw),ev,req,req.binding)


@pytest.mark.parametrize('status',c.STATUSES)
def test_final_can_select_every_original_status_after_incomplete_decomposition(status):
    q,ev,blocks=sample();planner=c.planner_for(q['question'],ev,blocks[0]);p=plan(planner.wire_ids)
    req=c.final_for(q['question'],ev,SYSTEM,blocks[1],p,planner.binding)
    branches=req.common['text']['format']['schema']['properties']['result']['anyOf']
    assert [b['properties']['status']['enum'][0] for b in branches]==list(c.STATUSES)
    assert branches==c.previous.schema_for(req.wire_ids)['properties']['result']['anyOf']
    value=dict(status=status,claims=[dict(text='Supported concept',citation_ids=[ev[0].id])] if status=='answered' else [],
               clarification='' if status=='answered' else 'Need actual values')
    original=body(dict(result=value));before=copy.deepcopy(original)
    result,canonical,inner=c.decode_final(original,ev,req,req.binding)
    assert result.status==status and original==before and canonical==inner==value
    assert req.prompt==planner.prompt and len(encode(req.payload))<=12000


def test_bound_plan_response_and_input_cannot_be_mutated():
    q,ev,blocks=sample();planner=c.planner_for(q['question'],ev,blocks[0]);p=plan(planner.wire_ids)
    bound=dict(planner.binding,raw_response_sha256='a'*64,normalized_plan_sha256=c.digest(p))
    req=c.final_for(q['question'],ev,SYSTEM,blocks[1],p,bound)
    before=req.payload,req.binding
    p['paths'][0]['all_of'][0]['input']='Modified';bound['raw_response_sha256']='b'*64
    assert (req.payload,req.binding)==before
    assert req.binding['planner_raw_response_sha256']=='a'*64
    with pytest.raises(ValueError):c.final_for(q['question'],ev,SYSTEM,blocks[1],p,bound)
    with pytest.raises(ValueError):c.decode_final(body({}),list(reversed(ev)),req,req.binding)


def test_scope_and_maximum_utf8_or_escape_plans():
    q,ev,blocks=sample();req=c.planner_for(q['question'],ev,blocks[0])
    scope=dict(task_kind='scope',requested_result='Personal prescription',paths=[])
    c.validate_plan(scope,req.wire_ids)
    for p in c.maximum_plans(req.wire_ids):
        final=c.final_for(q['question'],ev,SYSTEM,blocks[1],p,req.binding)
        assert len(encode(final.payload))<=12000


@pytest.mark.parametrize('kind',['concept','calculation','comparison','scope'])
@pytest.mark.parametrize('size',[0,1,2])
def test_scope_paths_provider_and_local_accept_exact_same_matrix(kind,size):
    ids=('real-1','real-2')
    p=dict(task_kind=kind,requested_result='Requested result',
        paths=[dict(all_of=[dict(input=f'Input{i}',evidence_ids=[])]) for i in range(size)])
    expected=(size==0) if kind=='scope' else size>0
    accepted=[]
    for validate in (lambda:c.previous.validate_subset(dict(plan=p),c.plan_schema(ids)),lambda:c.validate_plan(p,ids)):
        try:validate();accepted.append(True)
        except ValueError:accepted.append(False)
    assert accepted==[expected,expected]


def test_exact_v11_rejected_response_is_disallowed_by_provider_schema_too():
    base=ROOT/'plans/s4-improvement-v11-live'
    key='s4-generation-improvement-v11-diagnostic-R2-O5-GEN-DEV-25'
    request=json.loads((base/(key+'-planner-request.json')).read_text(encoding='utf-8'))
    response=json.loads((base/(key+'-planner-response.json')).read_text(encoding='utf-8'))
    ids=request['text']['format']['schema']['properties']['plan']['properties']['paths']['items']['properties']['all_of']['items']['properties']['evidence_ids']['items']['enum']
    value=c._raw(response)
    c.previous.validate_subset(value,request['text']['format']['schema'])
    with pytest.raises(ValueError):c.previous.validate_subset(value,c.plan_schema(ids))
    with pytest.raises(ValueError):c.validate_plan(value['plan'],ids)


def test_v11_instructions_are_byte_identical_in_v12():
    from ml.rag_improvement_v12 import experiment as r
    paths=(ROOT/'plans/s4-improvement-v2-review',ROOT/'plans/s4-generation-reviewed-v1')
    before=r.v11.load_inputs(*paths)[1]['O5']
    after=r.load_inputs(*paths)[1]['O6']
    assert before==after
