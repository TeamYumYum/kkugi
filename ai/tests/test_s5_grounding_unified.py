import json

import pytest

from app.rag_chat.direct.response import guidance, finish, calculation, CLARIFICATIONS
from unified_helpers import HITS, QUESTION, OBJ, root


@pytest.mark.parametrize('claim',[
    dict(text='임의로 정한 치료 효과입니다.',refs=[1]),
    dict(text=HITS[0]['text'],refs=[6]),
    dict(text=HITS[0]['text'],refs=[True]),
    dict(text=HITS[0]['text'],refs=[1,1]),
    dict(text=HITS[0]['text'],refs=[]),
    dict(text=HITS[0]['text'],refs=[1],url='https://forged.invalid')])
def test_forged_guidance_is_rejected(claim):
    with pytest.raises(ValueError): guidance(claim,HITS)


@pytest.mark.parametrize('source,text',[
    ('필요한 경우에만 총량을 확정한다.','총량을 확정한다.'),
    ('열량이 없다는 뜻은 아니다.','열량이 없다는 뜻'),
    ('한 제공량 1.5g이다.','5g이다.'),
    ('각 값은 다르다.','값은 다르다.')])
def test_sentence_fragments_cannot_drop_conditions(source,text):
    hits=[dict(HITS[0],text=source)]
    with pytest.raises(ValueError): guidance(dict(text=text,refs=[1]),hits)


def test_guidance_citations_are_bound_to_actual_source():
    frame=guidance(dict(text=HITS[0]['text'],refs=[1]),HITS)
    assert frame['text']==frame['citations'][0]['quote']
    assert frame['citations'][0]['sourceUrl']==HITS[0]['source_url']
    assert frame['citations'][0]['version']==HITS[0]['version']


@pytest.mark.parametrize('obj',[
    root(status='out_of_scope',claims=[dict(text='허용 안 됨',refs=[1])],clarification='범위 밖입니다.'),
    root(status='insufficient_evidence',calculation=OBJ,clarification='추가 자료를 주세요.'),
    root(claims=[],calculation=None),
    root(calculation={**OBJ,'expression':'31'}),
    root(calculation={**OBJ,'expression':'30/0'}),
    root(calculation={**OBJ,'expression':'30-30-30'}),
    root(calculation={**OBJ,'unit':'mL'}),
    root(calculation={**OBJ,'refs':[6]}),
    root(calculation=OBJ,clarification='충분하지만 더 주세요.')])
def test_inconsistent_or_ungrounded_completion_rejected(obj):
    with pytest.raises((ValueError,KeyError,ZeroDivisionError)):
        finish(QUESTION,obj,HITS,0)


def test_safe_direct_measurement_and_minimal_clarification():
    status,clarification,claim=finish(QUESTION,root(calculation=OBJ),HITS,0)
    assert status=='answered' and clarification=='' and '30g입니다' in claim['text']
    need='포장 전체 또는 1회 제공량당 나트륨과 제공 횟수를 알려 주세요.'
    status,clarification,claim=finish('이 봉지의 나트륨은?',root(
        status='insufficient_evidence',clarification='label'),HITS,0)
    assert (status,clarification,claim)==('insufficient_evidence',CLARIFICATIONS['label'],None)


@pytest.mark.parametrize('question,expression',[
    ('친구가 먹은 양은 30g이다. 내가 실제로 먹은 전체 양은 직접 실측한 10g이다. 내가 실제로 먹은 양은?', '30'),
    ('내가 직접 먹은 양은 10g이고 친구가 직접 먹은 양은 30g이다. 내가 먹은 실제 섭취량은?', '30'),
    ('실제 먹은 양은 30g이 아니라 직접 실측한 10g이다. 전체 실제 섭취량은?', '30'),
    ('실제로 직접 먹은 양은 10g이다. 예정 배식량은 30g이다. 전체 실제 섭취량은?', '30'),
    ('시작 잔량은 30g, 종료 잔량은 20g이다. 보충·이동·유실 없이 내가 먹어서만 줄었다. 실제 섭취량은?', '30+20')])
def test_observation_owners_corrections_and_roles_are_not_interchangeable(question,expression):
    with pytest.raises(ValueError):
        calculation(question,{**OBJ,'expression':expression},HITS)


@pytest.mark.parametrize('status',['insufficient_evidence','out_of_scope'])
def test_clarification_cannot_bypass_numeric_proof(status):
    with pytest.raises(ValueError):
        finish('이 봉지의 나트륨은?',root(status=status,
            clarification='이 봉지에는 나트륨이 999mg 들어 있습니다. 정확한 표를 보내 주세요.'),HITS,0)


def test_stock_difference_must_use_subtraction():
    question='시작 잔량은 30g, 종료 잔량은 20g이다. 보충·이동·유실 없이 내가 먹어서만 줄었다. 실제 섭취량은?'
    _,_,claim=finish(question,root(calculation={**OBJ,'expression':'30-20'}),HITS,0)
    assert '10g입니다' in claim['text']


@pytest.mark.parametrize('question,expression',[
    ('민수가 직접 먹은 전체 양은 30g이다. 내가 실제로 먹은 양은?', '30'),
    ('내가 아침에 직접 먹은 양은 10g이다. 내가 점심에 직접 먹은 양도 10g이다. 하루 전체 실제 섭취량은?', '10'),
    ('시작 잔량은 30g, 종료 잔량은 20g이다. 보충은 없었다. 유실량은 알 수 없다. 내가 실제로 먹은 섭취량은?', '30-20'),
    ('시작 잔량은 30g, 종료 잔량은 20g이다. 보충은 없었다. 다른 곳으로 옮긴 양은 모른다. 내가 실제로 먹은 섭취량은?', '30-20')])
def test_partial_or_differently_owned_observations_never_prove_a_total(question,expression):
    with pytest.raises(ValueError): calculation(question,{**OBJ,'expression':expression},HITS)


@pytest.mark.parametrize('question,expression',[
    ('내가 아침에 직접 먹은 양은 10g이다. 저녁에 먹은 양은 기록하지 않았다. 하루 전체 실제 섭취량은?', '10'),
    ('시작 잔량은 30g, 종료 잔량은 20g이다. 내가 먹어서만 줄었다는 뜻은 아니다. 얼마를 버렸는지는 모른다. 전체 실제 섭취량은?', '30-20')])
def test_partial_total_and_negated_flow_assertion_do_not_prove_intake(question,expression):
    with pytest.raises(ValueError): calculation(question,{**OBJ,'expression':expression},HITS)


@pytest.mark.parametrize('payload',[
    '이 봉지에는 나트륨이 999밀리그램 들어 있습니다. 정확한 표를 보내 주세요.',
    '이 봉지에는 나트륨이 구백구십구 밀리그램 들어 있습니다.',
    '당뇨가 확실하므로 약을 중단하세요. 정확한 표를 보내 주세요.'
])
@pytest.mark.parametrize('with_calculation',[True,False])
def test_only_missing_data_reason_codes_can_be_displayed(payload,with_calculation):
    calc={**OBJ,'status':'insufficient_evidence','missing':['실측 부족'],'expression':'','need':payload} if with_calculation else None
    with pytest.raises(ValueError):
        finish('실제 섭취량은?',root(status='insufficient_evidence',calculation=calc,
            clarification='amount' if with_calculation else payload),HITS,0)


def test_multiple_missing_inputs_are_requested_without_free_model_prose():
    status,text,claim=finish('국물의 나트륨 섭취량은?',root(status='insufficient_evidence',
        clarification=['label','mass']),HITS,0)
    assert status=='insufficient_evidence' and claim is None
    assert '영양표' in text and '중량' in text and '부피' in text


def test_interval_request_names_only_the_missing_band():
    q='실제 음용 실측은 9시~9시 25분 30mL, 9시 40분~10시 48mL다. 두 기록은 각 구간을 전부 계측했다. 9시부터 10시까지 실제 총 음용량은?'
    obj={**OBJ,'status':'insufficient_evidence','expression':'','unit':'mL','missing':['중간 구간'], 'need':'time'}
    status,text,_=finish(q,root(status='insufficient_evidence',calculation=obj,clarification=['time']),HITS,0)
    assert status=='insufficient_evidence' and '9시 25분부터 9시 40분까지' in text


def test_equal_values_in_distinct_complete_intervals_are_both_counted():
    q='실제 음용 실측은 10시~10시 30분 34mL, 10시 30분~11시 34mL다. 두 구간을 전부 직접 계측했다. 10시부터 11시까지 실제 총 음용량은?'
    _,_,claim=finish(q,root(calculation={**OBJ,'unit':'mL','expression':'34+34'}),HITS,0)
    assert '68mL입니다' in claim['text']


def test_normalized_fraction_is_exact_decimal_and_usable_in_proof():
    from app.rag_chat.direct.engine import request
    q='간식 전체 실제 섭취량을 직접 실측한 값은 500mg이다. 전체 실제 섭취량은?'
    payload=json.loads(request(q,HITS)['messages'][1]['content'])
    assert payload['normalized_quantities']==[dict(quote='500mg',value='0.5',unit='g')]
    _,_,claim=finish(q,root(calculation={**OBJ,'expression':'0.5'}),HITS,0)
    assert '0.5g입니다' in claim['text']


@pytest.mark.parametrize('question,expression,expected',[
    ('시작 내용물만의 질량은 0.42kg, 종료 내용물만의 질량은 185g입니다. 외부 보충·유출·유실·이동·나눔 없이 내가 먹어서만 감소했습니다. 이 구간 실제 섭취량을 g으로 알려 주세요.','420-185','235g'),
    ('처음과 끝에 같은 흰 용기를 썼습니다. 시작은 용기 포함 총질량 356g, 종료는 같은 용기 포함 총질량 242g이며 보충·유실·이동·나눔은 없습니다. 실제 먹은 양을 계산해 주세요.','356-242','114g')])
def test_positive_stock_proofs_support_decrease_and_shared_vessels(question,expression,expected):
    _,_,claim=finish(question,root(calculation={**OBJ,'expression':expression}),HITS,0)
    assert expected+'입니다' in claim['text']


def test_grounded_context_with_missing_data_is_checked_but_not_published():
    obj=root(status='insufficient_evidence',claims=[dict(text=HITS[0]['text'],refs=[1])],clarification=['amount'])
    status,text,claim=finish('일반 원칙과 모르는 실제 섭취량을 알려 주세요.',obj,HITS,0)
    assert status=='insufficient_evidence' and claim is None and text==CLARIFICATIONS['amount']
    obj['claims'][0]['text']='지어낸 치료 효과입니다.'
    with pytest.raises(ValueError): finish('질문',obj,HITS,0)


def test_missing_field_can_name_the_exact_source_interval_and_only_unknown_value():
    q='20시~20시25분 실제 섭취 기록과 20시45분~21시 기록은 있습니다. 중간은 모르겠습니다.'
    item=dict(field='time',context_ids=[2],start='20시25분',end='20시45분')
    status,text,claim=finish(q,root(status='insufficient_evidence',clarification=[item]),HITS,0)
    assert status=='insufficient_evidence' and claim is None
    assert '20시 25분부터 20시 45분까지' in text and '21시' not in text
    item['end']='22시'
    with pytest.raises(ValueError):finish(q,root(status='insufficient_evidence',clarification=[item]),HITS,0)


def test_missing_context_must_be_an_actual_input_excerpt():
    item=dict(field='label_values',context_ids=[999],start='',end='')
    with pytest.raises(ValueError):finish('제품 함량은?',root(status='insufficient_evidence',clarification=[item]),HITS,0)


@pytest.mark.parametrize('declaration',[
    '보충·이동·나눔은 없었지만 유실은 있었다.',
    '내가 먹어서만 줄었다는 보장은 없다.',
    '내가 먹어서만 줄었다는 말은 사실이 아니다.',
    '보충·유출·이동은 없었다는 뜻은 아니다.',
    '보충·유실·이동은 없다. 하지만 유실은 일어났다.'
    ,'유실은 있었지만 내가 먹어서만 줄었다.'
])
def test_stock_absence_is_local_and_must_be_an_affirmative_assertion(declaration):
    q='시작 잔량은 30g, 종료 잔량은 20g이다. '+declaration+' 내가 실제로 먹은 양은?'
    with pytest.raises(ValueError):calculation(q,{**OBJ,'expression':'30-20'},HITS)


def test_nonnumeric_annotation_does_not_invalidate_proved_guidance():
    claim=dict(text=HITS[0]['text'],refs=[1])
    annotation={**OBJ,'expression':'','unit':''}
    status,text,calculated=finish('표시량과 실제 먹은 양을 구별해 주세요.',root(
        claims=[claim],calculation=annotation),HITS,1)
    assert (status,text,calculated)==('answered','',None)
    with pytest.raises(ValueError):finish('질문',root(calculation=annotation),HITS,0)
    annotation.update(expression='0',unit='해당없음')
    assert finish('일반 원칙은?',root(claims=[claim],calculation=annotation),HITS,1)[0]=='answered'
    with pytest.raises(ValueError):calculation(QUESTION,{**OBJ,'expression':'0'},HITS)


def test_whitespace_normalization_does_not_change_a_grounded_sentence():
    frame=guidance(dict(text=' '+HITS[0]['text']+' ',refs=[1]),HITS)
    assert frame['text']==frame['citations'][0]['quote']==HITS[0]['text']


@pytest.mark.parametrize('question,expression,unit,amount',[
    ('실제 음용을 빠짐없이 누적하는 계기의 요청 시작값은 226mL, 요청 종료값은 284mL입니다. 기록 공백이 없고 초기화도 하지 않았습니다. 이번 요청 구간 실제 음용량을 계산해 주세요.','284-226','mL','58'),
    ('실제 음용량 누적계가 요청 시작에 0.63L, 끝에 0.81L였습니다. 전 구간을 빠짐없이 기록했고 0으로 초기화한 적은 없습니다. 요청 구간 실제 음용량을 mL로 알려 주세요.','810-630','mL','180'),
    ('실제 음용 누적계의 요청 시작 표시는 31mL였습니다. 한 번 0으로 초기화했으며 바로 직전 표시는 93mL로 남겼습니다. 최종 종료 표시는 22mL입니다. 실제 음용 전체를 빠짐없이 계측했습니다. 요청 전체 실제 음용량은?','(93-31)+22','mL','84'),
    ('처음 음식 내용물만 잰 순중량은 205g이고 끝에 내용물만 잰 순중량은 176g입니다. 다른 사람에게 나눔·보충·유실 없이 제가 먹어서만 줄었습니다. 전체 실제 섭취량은 얼마인가요?','205-176','g','29'),
    ('같은 검은 그릇을 포함한 시작 총무게는 312g, 종료 총무게는 276g입니다. 그릇은 바뀌지 않았고 빈 무게는 모릅니다. 보충이나 유실 없이 제가 먹어서만 줄었습니다. 실제 전체 섭취량을 구해 주세요.','312-276','g','36'),
    ('시작 때 하얀 그릇을 포함한 총무게가 242g이고 하얀 빈 그릇은 53g입니다. 종료 때 갈색 그릇 포함 총무게는 199g, 갈색 빈 그릇은 46g입니다. 그릇을 옮길 때 손실은 없었고 보충·나눔 없이 제가 먹어서만 내용물이 줄었습니다. 전체 실제 섭취량은?','(242-53)-(199-46)','g','36')])
def test_observation_roles_are_preserved_across_equivalent_source_wordings(question,expression,unit,amount):
    _,_,claim=finish(question,root(calculation={**OBJ,'expression':expression,'unit':unit}),HITS,0)
    assert amount+unit+'입니다' in claim['text']


def test_label_ratio_proves_nutrient_from_label_and_actual_food_mass():
    q='해당 식품의 영양표에는 100g당 단백질 36g이라고 적혀 있습니다. 제가 실제로 먹은 전체 음식 중량은 직접 실측한 50g입니다. 이 식품에서 실제로 먹은 단백질 양을 계산해 주세요.'
    obj={**OBJ,'target':'이 식품의 단백질 섭취량','expression':'36*(50/100)'}
    _,_,claim=finish(q,root(calculation=obj),HITS,0)
    assert '단백질 섭취량은 18g' in claim['text']
    with pytest.raises(ValueError):finish(q,root(calculation={**obj,'expression':'36+50+100'}),HITS,0)


@pytest.mark.parametrize('nutrient,label,food,expression,unit,expected',[
    ('단백질','36g','36g','36*(36/100)','g','12.96g'),
    ('나트륨','180mg','50g','180*(50/100)','mg','90mg'),
    ('열량','160kcal','75g','160*(75/100)','kcal','120kcal')])
def test_label_ratio_preserves_dimensions_and_repeated_values(nutrient,label,food,expression,unit,expected):
    q=f'영양표에는 100g당 {nutrient} {label}이 적혀 있습니다. 제가 실제 먹은 전체 음식 중량은 직접 실측한 {food}입니다. 먹은 {nutrient} 양을 계산해 주세요.'
    obj={**OBJ,'target':nutrient+' 섭취량','expression':expression,'unit':unit}
    _,_,claim=finish(q,root(calculation=obj),HITS,0)
    assert expected+'입니다' in claim['text']


@pytest.mark.parametrize('question',[
    'A 제품의 영양표에는 100g당 단백질 36g입니다. 실제로 먹은 전체 B 제품 중량은 직접 실측한 50g입니다. 먹은 단백질 양을 계산해 주세요.',
    '영양표는 100g당 단백질 36g입니다. 실제로 먹은 전체 다른 식품 중량은 직접 실측한 50g입니다. 먹은 단백질 양을 계산해 주세요.',
    '영양표는 100g당 단백질 36g입니다. 그 표는 오류라고 정정했습니다. 실제로 먹은 전체 중량은 직접 실측한 50g입니다. 먹은 단백질 양은?',
    '영양표는 100g당 단백질 36g입니다. 아침에 실제로 먹은 중량은 직접 실측한 50g입니다. 저녁은 모릅니다. 하루 먹은 단백질 양은?'])
def test_label_math_does_not_invent_product_identity_or_missing_intake(question):
    obj={**OBJ,'target':'단백질 섭취량','expression':'36*(50/100)'}
    with pytest.raises(ValueError):finish(question,root(calculation=obj),HITS,0)


@pytest.mark.parametrize('question,expression,expected',[
    ('제품 영양표에는 한 제공량당 단백질 12g입니다. 제가 실제로 먹은 전체 양은 두 제공량입니다. 먹은 단백질을 계산해 주세요.','12*2','24g'),
    ('제품 표시에는 1회 제공량당 열량 90kcal입니다. 제가 실제로 먹은 양은 2제공량입니다. 실제 먹은 열량을 계산해 주세요.','90*2','180kcal')])
def test_label_serving_count_is_an_observed_operand(question,expression,expected):
    unit='kcal' if expected.endswith('kcal') else 'g'
    target='열량' if unit=='kcal' else '단백질'
    _,_,claim=finish(question,root(calculation={**OBJ,'target':target+' 섭취량','unit':unit,'expression':expression}),HITS,0)
    assert expected+'입니다' in claim['text']


@pytest.mark.parametrize('raw,expression,expected',[('1,000g','1000','1000g'),('.5g','0.5','0.5g')])
def test_complete_numeric_tokens_are_used_without_partial_digit_matches(raw,expression,expected):
    q=f'간식 전체 실제 섭취량을 직접 실측한 값은 {raw}이다. 전체 실제 섭취량은?'
    _,_,claim=finish(q,root(calculation={**OBJ,'expression':expression}),HITS,0)
    assert expected+'입니다' in claim['text']


@pytest.mark.parametrize('raw',['1e3g','-5g','1,00g'])
def test_unsupported_numeric_tokens_cannot_be_reinterpreted_as_suffix_digits(raw):
    q=f'간식 전체 실제 섭취량을 직접 실측한 값은 {raw}이다. 전체 실제 섭취량은?'
    with pytest.raises(ValueError):finish(q,root(calculation={**OBJ,'expression':'5' if raw=='-5g' else '3' if raw=='1e3g' else '0'}),HITS,0)


@pytest.mark.parametrize('question,target,expression,unit',[
 ('C 제품 영양표는 100g당 단백질 36g입니다. D 제품 전체 실제 섭취량은 직접 실측한 50g입니다. 먹은 단백질 양은?', '단백질','36*(50/100)','g'),
 ('우유는 100g당 단백질 3g입니다. 치즈를 실제로 50g 먹었다. 치즈의 단백질을 계산해 주세요.', '단백질','3*(50/100)','g'),
 ('영양표는 100g당 단백질 36g입니다. 처음 실제 먹은 중량은 직접 실측한 50g입니다. 이후 추가로 먹은 양은 모릅니다. 전체 단백질 양은?', '단백질','36*(50/100)','g'),
 ('영양표는 100g당 지방 12g입니다. 전체 실제 먹은 중량은 직접 실측한 50g입니다. 먹은 포화지방 양은?', '포화지방','12*(50/100)','g'),
 ('영양표는 100g당 단백질 10kcal입니다. 전체 실제 먹은 중량은 직접 실측한 50g입니다. 먹은 단백질 양은?', '단백질','10*(50/100)','kcal')])
def test_reviewed_label_identity_completeness_and_dimensions(question,target,expression,unit):
    with pytest.raises(ValueError):
        finish(question,root(calculation={**OBJ,'target':target,'expression':expression,'unit':unit}),HITS,0)


def test_same_named_food_label_and_measured_intake_preserve_positive_control():
    question='우유는 100g당 단백질 3g입니다. 우유를 실제로 50g 먹었습니다. 먹은 우유의 단백질을 계산해 주세요.'
    _,_,claim=finish(question,root(calculation={**OBJ,'target':'단백질','expression':'3*50/100'}),HITS,0)
    assert '단백질 섭취량은 1.5g' in claim['text']
