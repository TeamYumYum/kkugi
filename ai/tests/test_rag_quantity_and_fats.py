from dataclasses import replace

import pytest

from rag_reference_cases import context
from rag_reference_cases import reference_setup
from app.rag_chat.inputs import ReferenceIndex
from app.rag_chat.quantity_and_fats import route


@pytest.fixture(scope='module')
def routing():
    materials, _, cases, artifact = reference_setup()
    reference = ReferenceIndex(artifact['corpus'], artifact['chunks'])
    def evaluate(key, question=None, transform=lambda x:x, extra=False):
        case = next(c for c in cases if c['id']==key)
        ev = transform(context(artifact,key,case['question']))
        return route(question or case['question'],ev,reference,scope_reply=materials['scope_policy']['reply']['clarification'],extra_context=extra),ev
    return evaluate


def test_fat_claims_are_directly_supported(routing):
    (kind,answer,_),ev=routing('GEN-DEV-11','포화지방의 대체 방법과 산업적으로 생산된 트랜스지방의 권고를 비교해 주세요.')
    assert kind=='grounded_fat_comparison' and len(answer.claims)==2
    sources={item.id:item.text for item in ev}
    for claim in answer.claims:
        assert claim['text'] in sources[claim['citation_ids'][0]]


def test_missing_fat_source_falls_through(routing):
    (kind,_,_),_=routing('GEN-DEV-11',transform=lambda ev:ev[2:])
    assert kind=='model'


def test_mass_requests_sufficient_alternatives(routing):
    (kind,answer,_),_=routing('GEN-DEV-22','해당 음료 1컵당 몇 그램입니까?')
    assert kind=='product_cup_mass'
    assert '컵 수와 질량(g)' in answer.clarification and '용기 무게를 뺀 실측 질량' in answer.clarification


@pytest.mark.parametrize('q',['이 제품의 2컵이 300g이면 한 컵은 몇 g인가요?',
    '이 제품의 한 컵은 몇 g인지 계산하는 원리가 뭔가요?',
    '이 제품의 한 컵은 몇 g이고 나트륨은 얼마인가요?'])
def test_other_mass_intents_defer(routing,q):
    assert routing('GEN-DEV-22',q)[0][0]=='model'


def test_extra_context_and_untrusted_evidence_defer(routing):
    assert routing('GEN-DEV-22',extra=True)[0][0]=='model'
    assert routing('GEN-DEV-11',transform=lambda ev:[replace(ev[0],text='변경'),*ev[1:]])[0][0]=='model'
