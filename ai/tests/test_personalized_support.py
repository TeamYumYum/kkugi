"""Focused citation contradiction regressions; no model or retrieval calls."""
import pytest

from app.rag_chat.personalized_support import validate_support


@pytest.mark.parametrize(("quote", "answer"), [
    ("첨가당은 총당류에 포함된다.", "첨가당은 총당류에 포함되지 않아요."),
    ("첨가당은 총당류에 포함되지 않는다.", "첨가당은 총당류에 포함돼요."),
    ("끼니를 거르는 방법은 권장하지 않는다.", "끼니를 거르는 방법은 권장해요."),
    ("제공량은 개인 권장량이 아니다.", "제공량은 개인 권장량이에요."),
    ("제공량은 개인 권장량이다.", "제공량은 개인 권장량이 아니에요."),
    ("표시만으로 체중 변화를 보장할 수 없다.", "표시만으로 체중 변화를 보장할 수 있어요."),
    ("포장에는 여러 제공량이 들어갈 수 있다.", "포장에는 여러 제공량이 들어갈 수 없어요."),
])
def test_rejects_matching_clause_with_reversed_polarity(quote, answer):
    with pytest.raises(ValueError, match="contradicts"):
        validate_support(answer, [{"quote": quote}])


@pytest.mark.parametrize(("quote", "answer"), [
    ("첨가당은 총당류에 포함된다.", "첨가당은 총당류에 포함돼요."),
    ("제공량은 개인 권장량이 아니다.", "제공량은 개인 권장량이 아니에요."),
    ("끼니를 거르는 방법은 권장하지 않는다.", "끼니를 거르는 방법은 권장하지 않아요."),
    ("첨가당은 총당류에 포함된다.", "총당류에는 첨가당도 들어 있어요."),
    ("운동선수에게는 별도 확인이 필요하다.", "환자에게는 별도 확인이 필요하지 않아요."),
    ("단백질은 체중 1kg당 1.2~2.0g이다.", "단백질은 체중 1kg당 1.2~2.0g이에요."),
    ("제공량은 개인 권장량이 아니다.", "제공량은 개인 권장량인가요?"),
    ("제공량은 개인 권장량이 아니다.", "'제공량은 개인 권장량이다'라는 주장은 틀려요."),
    ("제공량은 개인 권장량이 아니다.", "자료에서는 제공량을 개인 권장량으로 정하지 않아요."),
])
def test_accepts_supported_or_differently_worded_clauses(quote, answer):
    validate_support(answer, [{"quote": quote}])


def test_checks_each_cited_sentence_and_answer_sentence():
    with pytest.raises(ValueError, match="contradicts"):
        validate_support(
            "표시는 식품 정보예요. 제공량은 개인 권장량이에요.",
            [{"quote": "표시는 식품 정보이다. 제공량은 개인 권장량이 아니다."}],
        )


def test_accepts_advice_without_citations():
    validate_support("두부와 채소를 함께 골라 보세요.", [])
