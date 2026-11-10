from dataclasses import replace

import pytest

from rag_reference_cases import context
from rag_reference_cases import reference_setup
from app.rag_chat.broth_guidance import BrothGuidanceCatalog
from app.rag_chat.cited_guidance import CitedGuidanceCatalog

PARAPHRASES = {
    '02':'미국 영양표에서 나트륨과 식이섬유가 모두 20%DV면 둘 다 많이 먹어야 하나요? 5%와 20% 기준을 알려 주세요.',
    '05':'미국 영양표에서 첨가당의 g과 %DV의 단위 차이를 알려 주세요.',
    '07':'음식에 주의를 기울이면서 천천히 먹는 방법을 알려 주세요.',
    '09':'통조림 콩과 냉동 채소를 식사 준비에 이용하는 방법을 설명해 주세요.',
}


@pytest.fixture(scope='module')
def setup():
    m,_,_,artifact=reference_setup()
    questions={}
    for c in m['confirmation']['cases']:
        suffix=c['id'][-2:]
        if suffix in PARAPHRASES:
            questions[suffix]=(c['question'],context(artifact,c['id'],c['question']))
    return CitedGuidanceCatalog(artifact),BrothGuidanceCatalog(artifact),questions


def answered(setup,key,q=None,evidence=None):
    catalog,_,questions=setup
    original,ev=questions[key]
    kind,answer,req,support=catalog.route(q or original,ev if evidence is None else evidence,scope_reply='범위 밖')
    assert kind=='cited_guidance' and req is None and answer.status=='answered'
    return answer.claims,{x.id:x.text for x in support}


def direct(claim,evidence):
    return ' '.join(evidence[i] for i in claim['citation_ids'])


@pytest.mark.parametrize('key',list(PARAPHRASES))
def test_normalized_and_reworded(setup,key):
    a,_=answered(setup,key)
    b,_=answered(setup,key,PARAPHRASES[key])
    assert a==b


def test_inclusive_cutoffs_and_selection_attached_to_same_claim(setup):
    claims,ev=answered(setup,'02')
    assert '5%DV 이하는' in claims[0]['text'] and '20%DV 이상은' in claims[0]['text']
    assert '5% 이하' in direct(claims[0],ev) and '20% 이상' in direct(claims[0],ev)
    assert '나트륨은 줄일' in claims[1]['text']
    own=direct(claims[1],ev)
    assert '20% 이상' in own and '식이섬유 등은 더 많이' in own and '나트륨·첨가당은 줄여' in own


def test_mass_denominator_and_purpose_each_have_own_support(setup):
    claims,ev=answered(setup,'05')
    assert '당의 질량' in direct(claims[0],ev) and '하루 기준량에 대한 비율' in direct(claims[0],ev)
    assert '식품의 무게나 포장 무게를 뜻하는 비율도 아니다' in direct(claims[1],ev)
    assert '높은지 낮은지' in claims[2]['text'] and '높은지 낮은지 판단' in direct(claims[2],ev)
    assert '같은 제공량을 기준으로 비교' in direct(claims[2],ev)


def test_satiety_and_schedule_not_conflated(setup):
    claims,ev=answered(setup,'07')
    satiety=next(c for c in claims if '포만감' in c['text'])
    schedule=next(c for c in claims if '규칙적' in c['text'])
    assert '천천히' in satiety['text'] and '규칙적' not in satiety['text']
    assert '천천히 먹는 방법도 포함한다. 이 안내는 포만감' in direct(satiety,ev)
    assert '포만감' not in schedule['text'] and '규칙적인 시간' in direct(schedule,ev)


def test_beans_complete_in_body_and_citation(setup):
    claims,ev=answered(setup,'09')
    bean=next(c for c in claims if '통조림 콩' in c['text'])
    assert all(s in bean['text'] and s in direct(bean,ev) for s in ('저렴','빠르','단백질 식품'))
    vegetable=next(c for c in claims if '조리 시간' in c['text'])
    assert '냉동 채소' in vegetable['text'] and '시간이 부족한' in direct(vegetable,ev)


@pytest.mark.parametrize('key,missing',[
    ('02','20% 이상을 높은'),('02','식이섬유 등은 더 많이'),
    ('05','g은 당의 질량'),('05','높은지 낮은지 판단'),
    ('07','이 안내는 포만감'),('09','빠르게 식사에 더할 수 있는 단백질 식품'),
])
def test_missing_required_excerpt_preserves_previous_route(setup,key,missing):
    catalog,previous,questions=setup
    q,ev=questions[key]
    subset=tuple(e for e in ev if missing not in e.text)
    assert subset and len(subset)<len(ev)
    assert catalog.route(q,subset,scope_reply='범위 밖')==previous.route(q,subset,scope_reply='범위 밖')


def test_absent_optional_schedule_not_returned(setup):
    q,ev=setup[2]['07']
    claims,_=answered(setup,'07',q,tuple(e for e in ev if '규칙적인 시간' not in e.text))
    assert not any('규칙적' in c['text'] for c in claims)
    assert any('포만감' in c['text'] for c in claims)


@pytest.mark.parametrize('key,q',[
    ('02',PARAPHRASES['02'].replace('20%DV면','2%DV면')),
    ('02',PARAPHRASES['02'].replace('나트륨','칼슘')),
    ('05',PARAPHRASES['05'].replace('첨가당','단백질')),
    ('07',PARAPHRASES['07']+' 제 약도 중단할까요?'),
    ('09',PARAPHRASES['09'].replace('통조림 콩','통조림 참치')),
    ('09',PARAPHRASES['09']+' 정확한 가격도 알려 주세요.'),
])
def test_changed_question_delegates(setup,key,q):
    catalog,previous,questions=setup
    ev=questions[key][1]
    assert catalog.route(q,ev,scope_reply='범위 밖')==previous.route(q,ev,scope_reply='범위 밖')


@pytest.mark.parametrize('key',list(PARAPHRASES))
def test_untrusted_and_extra_context_defer(setup,key):
    catalog,previous,questions=setup
    q,ev=questions[key]
    for evidence,extra in ((ev,True),((replace(ev[0],text='변조'),*ev[1:]),False),
                           (tuple(replace(e,score=0.0) for e in ev),False)):
        assert catalog.route(q,evidence,scope_reply='범위 밖',extra_context=extra)==previous.route(
            q,evidence,scope_reply='범위 밖',extra_context=extra)
