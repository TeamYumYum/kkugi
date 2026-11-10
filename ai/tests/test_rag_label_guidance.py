from dataclasses import replace

import pytest

from app.services.rag_evidence import evidence_from_chunk
import json
from pathlib import Path
def load_reference():
    return json.loads((Path(__file__).resolve().parents[1]/'app/rag_chat/corpus.json').read_bytes())
from app.rag_chat.fact_catalog import FactCatalog
from app.rag_chat.label_guidance import SUGAR_ABSENT, SUGAR_QUANTITY


@pytest.fixture(scope='module')
def setup():
    a = load_reference()
    docs = {doc['id']:doc for doc in a['corpus']['documents']}
    chunks = [evidence_from_chunk(c,docs[c['doc_id']],1.0) for c in a['chunks']]
    anchor = next(c for c in chunks if SUGAR_ABSENT in c.text and SUGAR_QUANTITY not in c.text)
    return FactCatalog(a), (anchor,), chunks


def classify(setup, q, evidence=None, extra=False):
    catalog, default, _ = setup
    return catalog.route(q, default if evidence is None else evidence, scope_reply='범위 밖입니다.',extra_context=extra)


MASS = '간식 62.5g을 먹었는데 1회분당 90kcal이고 1회분이 몇 g인지 몰라요. 먹은 열량이 얼마인가요?'
FIBER = '두 제품의 식이섬유는 각각 4g과 1.5g입니다. 어느 제품의 칼로리가 더 높은가요?'
SUGAR = '미국 영양표에서 총당류의 %DV가 없으면 총당류가 0g인가요?'
NEW = {'missing_serving_mass','missing_comparable_energy','total_sugars_grams'}


@pytest.mark.parametrize('q',[MASS,'한 제공량이 몇 그램인지는 모릅니다. 표에는 한 제공량 155칼로리라고 적혀 있어요. 빵을 41그램 먹었어요. 제가 먹은 칼로리를 알려 주세요.'])
def test_only_missing_mass_requested(setup,q):
    kind,ans,req,_ = classify(setup,q)
    assert kind=='missing_serving_mass' and ans.status=='insufficient_evidence' and req is None
    assert ans.clarification.endswith('이 제품의 한 제공량이 몇 g인지 알려 주세요.')
    assert '포장' not in ans.clarification and 'kcal' not in ans.clarification


@pytest.mark.parametrize('q',[FIBER,'식이섬유 9그램인 빵과 5그램인 빵만 알아요. 어느 쪽의 열량이 더 낮은지 알려 주세요.'])
def test_energy_alternatives_both_sufficient(setup,q):
    kind,ans,req,_ = classify(setup,q)
    assert kind=='missing_comparable_energy' and ans.status=='insufficient_evidence' and req is None
    assert '식이섬유 양만으로는' in ans.clarification and '두 제품의 100g당 열량(kcal)' in ans.clarification
    assert '각 제품의 한 제공량 중량(g)과 그 제공량의 열량(kcal)' in ans.clarification


@pytest.mark.parametrize('q',[SUGAR,'총당류 %DV 표시가 비어 있어요. 총당류는 0그램이라는 의미인가요?'])
def test_both_sugar_facts_have_direct_support(setup,q):
    kind,ans,req,support=classify(setup,q)
    assert kind=='total_sugars_grams' and req is None and ans.status=='answered'
    assert len(support)==1 and len(ans.claims)==2
    anchor=setup[1][0]; source=support[0]
    assert source.doc_id==anchor.doc_id and source.id!=anchor.id and source.start<anchor.end
    assert all(c['citation_ids']==[source.id] for c in ans.claims)
    assert SUGAR_ABSENT in source.text and SUGAR_QUANTITY in source.text
    assert '총당류가 0g이라는 뜻은 아닙니다' in ans.claims[0]['text']
    assert 'g으로 표시된 값' in ans.claims[1]['text']


@pytest.mark.parametrize('q',[
    MASS.replace('몇 g인지 몰라요','30g입니다'), MASS.replace('62.5g','62.5mg'),
    MASS.replace('62.5g','0g'), MASS.replace('90kcal','0kcal'), MASS.replace('90kcal','90kJ'),
    MASS.replace('섭취','나트륨')+' 단백질도 계산해 주세요.',
    MASS.replace('1회분당','100g당'), MASS.replace('간식','약물'), MASS.replace('몇 g인지 몰라요','몇 g인지 알고 있어요'),
    FIBER.replace('칼로리','식이섬유'), FIBER.replace('더 높은가요','더 높지 않은가요'),
    '두 제품은 모두 100g당 100kcal예요. '+FIBER, FIBER+' 한 봉지씩 먹을 때로 비교해 주세요.',
    SUGAR.replace('총당류','첨가당'), SUGAR.replace('0g','10g'), SUGAR.replace('미국','한국'),
    SUGAR+' 식이섬유 함량도 알려 주세요.', SUGAR.replace('%DV가 없으면','g 표시가 없으면'),
])
def test_unknown_facts_units_or_second_goals_defer(setup,q):
    assert classify(setup,q)[0] not in NEW


@pytest.mark.parametrize('q',[MASS,FIBER,SUGAR])
def test_only_trusted_single_turn(setup,q):
    anchor=setup[1][0]
    assert classify(setup,q,extra=True)[0] not in NEW
    assert classify(setup,q,(replace(anchor,text='변조된 문서'),))[0] not in NEW
    assert classify(setup,q,(replace(anchor,score=0.0),))[0] not in NEW


def test_sugar_requires_related_retrieval(setup):
    evidence=next(c for c in setup[2] if c.doc_id=='D05')
    assert classify(setup,SUGAR,(evidence,))[0] not in NEW
