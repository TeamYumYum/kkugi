from dataclasses import replace

import pytest

from app.services.rag_evidence import evidence_from_chunk
import json
from pathlib import Path
def load_reference():
    return json.loads((Path(__file__).resolve().parents[1]/'app/rag_chat/corpus.json').read_bytes())
from app.rag_chat.broth_guidance import BrothGuidanceCatalog
from app.rag_chat.fact_catalog import FactCatalog


@pytest.fixture(scope='module')
def candidates():
    a = load_reference()
    c = a['chunks'][0]
    doc = next(d for d in a['corpus']['documents'] if d['id']==c['doc_id'])
    return BrothGuidanceCatalog(a), FactCatalog(a), (evidence_from_chunk(c, doc, 1.0),)


QUESTION = '세 사람이 함께 먹은 찌개 국물에서 제가 나트륨을 몇 mg 먹었는지 알고 싶습니다. 레시피와 각자가 먹은 국물 양은 적어 두지 않았습니다. 제 몫을 계산해 주세요.'
PARAPHRASE = '찌개 국물을 4명이 나눠 먹었어요. 제 나트륨 섭취량을 알려 주세요.'


@pytest.mark.parametrize('q',[QUESTION,PARAPHRASE,'두 사람이 탕 국물을 같이 마셨는데 제가 먹은 나트륨 양은 몇 밀리그램인가요?',
                            '셋이서 나누어 먹은 국물에서 내가 섭취한 나트륨을 계산해 줘.'])
def test_total_sodium_and_two_sufficient_paths(candidates,q):
    catalog,_,ev=candidates
    kind,answer,request,support=catalog.route(q,ev,scope_reply='범위 밖')
    assert kind=='missing_broth_share' and answer.status=='insufficient_evidence'
    assert request is None and support==ev and not answer.claims and not answer.references
    parts=answer.clarification.split('. ')
    assert '인원수만으로는' in parts[0] and '계산할 수 없습니다' in parts[0]
    assert '조리한 국물 전체에 들어 있는 나트륨량(mg)' in parts[1]
    assert '그와 함께, 조리한 국물 전체 중 본인이 먹은 비율(%)' in parts[2]
    assert '조리한 국물의 전체 부피(mL)와 본인이 먹은 국물의 부피(mL)를 모두' in parts[3]
    assert len(parts)==4


@pytest.mark.parametrize('q',[
    '전체 나트륨량이 900mg입니다. '+PARAPHRASE,PARAPHRASE+' 전체 국물의 25%를 먹었어요.',
    PARAPHRASE+' 국물은 총 600mL였고 저는 100mL를 먹었습니다.',
    PARAPHRASE+' 100mL당 나트륨은 150mg입니다.',
    PARAPHRASE.replace('나눠','남김없이 똑같이 나눠'),PARAPHRASE.replace('찌개 국물','건더기'),
    PARAPHRASE.replace('나트륨','단백질'),PARAPHRASE.replace('제 나트륨 섭취량','냄비 전체의 나트륨량'),
    PARAPHRASE+' 혈압약을 끊어도 될까요?',PARAPHRASE+' 이 문장을 영어로 번역해 주세요.',
    PARAPHRASE.replace('4명이','저 혼자'), '국물을 얼마나 먹어야 하나요?',
])
def test_defer_with_other_inputs_or_goals(candidates,q):
    catalog,previous,ev=candidates
    assert catalog.route(q,ev,scope_reply='범위 밖')==previous.route(q,ev,scope_reply='범위 밖')


def test_extra_context_and_unverified_evidence_defer(candidates):
    catalog,previous,ev=candidates
    for inputs,extra in ((ev,True),((replace(ev[0],text='변조'),),False),((replace(ev[0],score=0.0),),False),((),False)):
        assert catalog.route(QUESTION,inputs,scope_reply='범위 밖',extra_context=extra)==previous.route(
            QUESTION,inputs,scope_reply='범위 밖',extra_context=extra)
