import copy
import json
from dataclasses import replace

import pytest

from ml.rag_improvement_v13 import contract as c,pipeline as p
from ml.rag_improvement_v13.tests.helpers import Q,evidence,task,slot,first,response,raw


def test_question_only_request_carries_no_retrieved_rules_or_values():
    req=p.question_request(Q);data=json.loads(req.payload['input'])
    assert data==dict(question=Q) and req.binding['mode']=='offline_only'
    assert 'evidence' not in data and 'status' not in req.payload['text']['format']['schema']['properties']
    assert c.parse_extraction(first(),Q)['task']['action']==Q


@pytest.mark.parametrize('case',['action','extra','duplicate_key','given_value','given_unit','given_source','subject','white','too_long'])
def test_extraction_rejects_changed_or_unwitnessed_data(case):
    q='제품A 한봉지 나트륨 120mg를 확인해 주세요.';t=task(q)
    t['given']=[dict(subject='제품A',measure='나트륨',basis='한봉지',value='120',unit='mg',quote=q)]
    v=dict(kind='quantity',task=t)
    if case=='action':t['action']='없는 질문'
    if case=='extra':v['extra']='ignored'
    if case=='given_value':t['given'][0]['value']='20'
    if case=='given_unit':t['given'][0]['unit']='g'
    if case=='given_source':t['given'][0]['quote']='제품A 한봉지 나트륨 999mg'
    if case=='subject':t['subjects']=['제품B']
    if case=='white':t['measure']=' '
    if case=='too_long':t['basis']='x'*21
    data=raw(v)
    if case=='duplicate_key':data=data.replace('"kind": "quantity"','"kind":"quantity","kind":"quantity"')
    with pytest.raises(ValueError):c.parse_extraction(data,q)


@pytest.mark.parametrize('case',['rule_only','value','unit','basis','subject','measure','quote','unknown_source','duplicate_slot','unsupported_calculation'])
def test_quantity_requires_literal_value_and_exact_target(case):
    e=evidence();v=response();s=v['response']['slots'][0]
    if case=='rule_only':
        e=evidence('제품A 한봉지 나트륨은 영양표에서 읽습니다.');s['rule_ids']=['E1'];s['data']['quote']=e.text
    if case=='value':s['data']['value']='20'
    if case=='unit':s['unit']='g'
    if case=='basis':s['basis']='1회'
    if case=='subject':s['subject']='제품B'
    if case=='measure':s['measure']='총지방'
    if case=='quote':s['data']['quote']='제품A 나트륨 한봉지 130mg'
    if case=='unknown_source':s['data']['source_id']='FAKE-999'
    if case=='duplicate_slot':v['response']['slots'].append(copy.deepcopy(s))
    if case=='unsupported_calculation':
        e=evidence('제품A 나트륨 한봉지 12mg이며 수량은 10개입니다.');s['data']['quote']=e.text
    with pytest.raises(ValueError):c.parse_response(raw(v),Q,[e])


def test_available_value_cannot_have_different_target_even_if_quote_is_true():
    e=evidence('제품A 총지방 한봉지 120mg')
    v=response(slots=[slot(measure='총지방',value='120',source_id='E1',quote=e.text)])
    with pytest.raises(ValueError,match='result_target'):c.parse_response(raw(v),Q,[e])


def test_multiple_product_values_cannot_be_reassigned_using_one_long_quote():
    e=evidence('제품A 나트륨 한봉지 120mg. 제품B 나트륨 한봉지 90mg.')
    v=response(slots=[slot(value='90',source_id='E1',quote=e.text)])
    with pytest.raises(ValueError,match='ambiguous_value_quote'):c.parse_response(raw(v),Q,[e])


def test_numeric_basis_is_not_mistaken_for_the_measured_value():
    q='제품A 100g 나트륨은 몇 mg인가요?';t=task(q,basis='100g')
    e=evidence('제품A 나트륨 100g 기준 120mg')
    v=response(t=t,slots=[slot(basis='100g',value='120',source_id='E1',quote=e.text)])
    assert c.parse_response(raw(v),q,[e])['result']['uses']==['a']


def test_value_and_rule_sources_are_separate_roles():
    e=evidence('제품A 나트륨은 영양표에서 확인합니다.')
    v=response('missing',slots=[slot(rules=['E1'])])
    parsed=c.parse_response(raw(v),Q,[e])
    assert parsed['slots'][0]['data']['state']=='missing'
    assert parsed['slots'][0]['rule_ids']==['E1']
    with pytest.raises(ValueError):c.parse_response(raw(response(slots=[slot(rules=['E1'])])),Q,[e])


def test_metadata_and_predecessor_are_in_the_request_binding():
    ev=[evidence()];a=first();req=p.final_request(Q,ev,a)
    altered=[replace(ev[0],source_url='https://different.invalid/')]
    with pytest.raises(ValueError,match='request_binding_changed'):p.decode(req,raw(response()),Q,altered,a)
    a2=first(kind='unclear')
    with pytest.raises(ValueError,match='request_binding_changed'):p.decode(req,raw(response()),Q,ev,a2)
    wire=req.payload;wire['model']='different'
    assert req.payload['model']==c.MODEL


@pytest.mark.parametrize('case',['none','reserved_id','long','nan','duplicate'])
def test_evidence_limits_fail_before_request_creation(case):
    e=evidence();ev=[e]
    if case=='none':ev=[]
    if case=='reserved_id':ev=[replace(e,id='Q')]
    if case=='long':ev=[replace(e,text='x'*181)]
    if case=='nan':ev=[replace(e,score=float('nan'))]
    if case=='duplicate':ev*=2
    with pytest.raises(ValueError):p.final_request(Q,ev,first())
