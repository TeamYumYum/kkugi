"""Regressions reproduced by the two independent MR !514 reviewers."""
import pytest
import json
from pathlib import Path
import re

from app.rag_chat.direct import response
from app.rag_chat.direct.response import calculation, finish
from unified_helpers import root
from app.rag_chat.direct.verification import calculate


HITS = [dict(id='review-source', doc_id='D21', version='v1', title='실제 섭취량',
             source_url='https://example.org/source', text='실제 관측으로 섭취량을 계산한다.')]
MISSING = dict(target='본인의 물', basis=[], missing=['물 음용량이 확인되지 않음'],
               status='insufficient_evidence', expression='', unit='mL',
               need='요청한 사람의 물 음용량을 알려 주세요.', refs=[1])
FOOD = ('9시부터 10시까지 물을 실제로 마신 양은 30mL이다. '
        '10시부터 11시까지 우유를 실제로 마신 양은 40mL이다. '
        '9시부터 11시까지 물을 얼마나 마셨나요?')
OWNER = ('9시부터 10시까지 저는 실제로 물 30mL를 마셨다. '
         '10시부터 11시까지 동료가 실제로 물 40mL를 마셨다. '
         '9시부터 11시까지 제가 물을 얼마나 마셨나요?')


@pytest.mark.parametrize('question', [FOOD, OWNER])
@pytest.mark.parametrize('refs', [[1], []])
def test_clock_coverage_cannot_promote_semantically_missing_records(question, refs):
    final, citations = calculation(question, {**MISSING, 'refs': refs, 'need':'amount'}, HITS)
    assert final['status'] == 'insufficient_evidence'
    assert '70' not in final['text']


@pytest.mark.parametrize('question', [FOOD, OWNER])
def test_clock_coverage_does_not_replace_selected_person_or_food(question):
    obj = dict(target='본인의 물', basis=['물 직접 실측 30mL'], missing=[],
               status='answered', expression='30', unit='mL', need='', refs=[1])
    with pytest.raises(ValueError):
        calculation(question, obj, HITS)
    # The user approved preserving the unknown 10–11 interval rather than
    # treating it as zero. A 9–10 request supplies the positive control.
    selected=question.rsplit('9시부터 11시까지',1)[0]+'9시부터 10시까지 제가 물을 얼마나 마셨나요?'
    final, citations = calculation(selected, obj, HITS)
    assert final['status'] == 'answered'
    assert '30mL입니다' in final['text']
    assert '70' not in final['text']
    assert len(citations) == 1


@pytest.mark.parametrize('expression', ['30*30', '30/30', '30+30', '30-30'])
def test_measured_operands_cannot_be_multiplied_divided_or_reused(expression):
    with pytest.raises(ValueError):
        calculate('실제로 직접 먹은 전체 양은 30g이다.', expression, 'g')


def test_distinct_equal_measurements_can_be_added_after_unit_conversion():
    assert calculate('처음 실제 섭취 0.03kg, 다음 실제 섭취 30g.', '30+30', 'g') == '60'


@pytest.mark.parametrize('source', ['30g씩 두 번', '30g씩 2회', '30g을 총 두 번'])
def test_explicit_equal_portion_repetitions_are_grounded(source):
    question = f'같은 간식을 {source} 실제로 먹었다. 총 실제 섭취량은?'
    assert calculate(question, '30+30', 'g') == '60'
    with pytest.raises(ValueError):
        calculate(question, '30+30+30', 'g')


@pytest.mark.parametrize('split', ['두 번에 나눠', '두 번으로 나누어', '두 번 나눠'])
def test_dividing_one_total_into_portions_does_not_multiply_it(split):
    question = f'간식 총 30g을 {split} 실제로 먹었다. 전체 섭취량은?'
    assert calculate(question, '30', 'g') == '30'
    with pytest.raises(ValueError):
        calculate(question, '30+30', 'g')


def test_rendered_answer_must_still_have_citations(monkeypatch):
    monkeypatch.setattr(response, 'render', lambda *args: dict(
        status='answered', text='30mL입니다.', refs=[]))
    with pytest.raises(ValueError, match='uncited answer'):
        calculation(OWNER, {**MISSING,'need':'amount'}, HITS)


RECORDED = json.loads((Path(__file__).resolve().parents[2] /
    'docs/ml/rag-s5-embedding-service-2026-11-12.json').read_text(encoding='utf8'))['rows']


@pytest.mark.parametrize('row', [r for r in RECORDED if r['expected'] == 'answered'],
                         ids=lambda row: row['id'])
def test_previously_recorded_answer_arithmetic_remains_valid(row):
    # Replay only the recorded arithmetic; this is not a new provider evaluation.
    claim = next(data for event, data in row['frames'] if event == 'claim')
    expression = re.search(r'계산은 (.+?) = ', claim['text'])[1]
    assert calculate(row['question'], expression, row['unit']) == row['amount']
