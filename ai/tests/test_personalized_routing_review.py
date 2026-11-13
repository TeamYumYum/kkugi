"""Privacy and supported-period regressions for the v2 account lookup route."""
import pytest

from app.rag_chat import personalized_routing as routing


@pytest.mark.parametrize(
    "question,previous,diet,workout,period,clarify",
    [
        ("지지난주 내 식단은?", None, False, False, "today", True),
        ("오늘 목표를 채웠나요?", None, False, False, "today", True),
        ("오늘을 포함한 최근 7일 중 식사를 기록한 날은 며칠인가요?", None, True, False, "recent7", False),
        ("지난주 내 운동은 몇 회였죠?", "오늘 먹은 열량을 합쳐 줘.", False, True, "lastWeek", False),
        ("오늘 돼지 지방은 포화지방인가요?", None, False, False, "today", False),
        ("단백질이 하는 역할을 알려줘", None, False, False, "today", False),
        ("하루에 물은 얼마나 마셔야 해?", None, False, False, "today", False),
        ("오늘 내 운동 기록을 남기는 방법을 알려줘", None, False, False, "today", False),
        ("어제 배운 운동 기록 방법을 다시 설명해줘", None, False, False, "today", False),
        ("오늘 어떤 운동?", None, False, False, "today", False),
        ("친구의 운동 기록을 보여줘", None, False, False, "today", False),
        ("식단 기록 없이 설명해줘", None, False, False, "today", False),
        ("운동과 식단 기록은 조회하지 마", None, False, False, "today", False),
        ("오늘 내 운동 기록을 빼고 식단만 알려줘", None, True, False, "today", False),
        ("내 식단은 보지 말고 운동 기록을 보여줘", None, False, True, "today", False),
        ("내 운동 기록은 필요 없고 식단은 어때?", None, True, False, "today", False),
        ("운동 전에 먹은 열량 기록을 알려줘", None, True, False, "today", False),
        ("내 목표까지 얼마나 더 먹어도 돼?", None, True, False, "today", False),
        ("얼마나 더 먹을 수 있어?", None, True, False, "today", False),
        ("시간은 얼마나 남았어?", None, False, False, "today", True),
        ("어제 내 운동 횟수 알려줘", None, False, False, "today", True),
        ("이번 주 식단을 보여줘", None, False, False, "today", True),
        ("최근 14일 내 운동은?", None, False, False, "recent7", True),
        ("지난주 화요일의 식단 기록은?", None, False, False, "lastWeek", True),
        ("지난달 먹은 열량이 얼마야?", None, False, False, "today", True),
        ("지난 7일 전에는 얼마나 운동했어?", None, False, False, "recent7", True),
        ("11월 7일 내 운동 기록은?", None, False, False, "today", True),
        ("이번 주는?", "최근 7일 내 식단을 보여줘", False, False, "today", True),
        ("오늘은?", "지난주 나의 식사와 운동은 어땠어?", True, True, "today", False),
        ("그럼 지난주는요?", "최근 7일 운동 기록은 빼고 식단만 알려줘", True, False, "lastWeek", False),
        ("최근 일주일은요?", "오늘 운동 기록을 남기는 방법은?", False, False, "recent7", True),
        ("이번엔 오늘 내 운동 기록은?", "최근 일주일 내 식단은?", False, True, "today", False),
    ],
)
def test_account_scope_and_period(question, previous, diet, workout, period, clarify, monkeypatch):
    expected = dict(diet=diet, workout=workout, period=period, clarify=clarify)
    assert routing.classify_route(question, previous, mock=True) == expected
    # Account guards must hold even when the embedding wrongly predicts both subjects.
    monkeypatch.setattr(routing, "get_embedding_index", object)
    monkeypatch.setattr(routing, "_intent", lambda text, index: "both")
    assert routing.classify_route(question, previous) == expected
