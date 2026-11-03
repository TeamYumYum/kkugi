"""`POST /ai/weekly-report/comment` 계약과 문장 규칙(S15P31E101-459 플랜 3장 T1-T11). 실제 Claude는 부르지 않는다."""

from __future__ import annotations

import asyncio

import pytest
from fastapi.testclient import TestClient

from app.main import app
from app.routers.weekly_report import FAILURE_DETAIL
from app.schemas.weekly_report import WeeklyReportCommentRequest
from app.services import claude_service, weekly_report_service

GOOD_COMMENT = "이번 주 식단을 잘 지켰어요. 다음 주는 단백질을 조금 더 챙겨 봐요."


def _request(**overrides) -> dict:
    body = {
        "periodDays": 7,
        "firstWeek": False,
        "healthGoal": "LOSE",
        "diet": {"loggedDays": 5, "achievedDays": 4, "avgIntakeKcal": 1820, "avgTargetKcal": 1900, "level": "FAIR"},
        "nutrients": {"carbRate": 104.0, "proteinRate": 72.0, "fatRate": 95.0, "weakest": "PROTEIN"},
        "workout": {"countedCount": 3, "targetCount": 4, "level": "MISSED"},
        "weight": {"firstKg": 72.4, "lastKg": 71.9, "changeKg": -0.5, "trend": "DOWN"},
    }
    body.update(overrides)
    return body


def _no_record_request() -> dict:
    return _request(
        diet={"loggedDays": 0, "achievedDays": 0, "avgIntakeKcal": None, "avgTargetKcal": None, "level": "NO_RECORD"},
        nutrients={"carbRate": None, "proteinRate": None, "fatRate": None, "weakest": None},
        workout={"countedCount": None, "targetCount": None, "level": "NO_GOAL"},
        weight={"firstKg": None, "lastKg": None, "changeKg": None, "trend": "NO_RECORD"},
    )


@pytest.fixture
def live(monkeypatch):
    """실제 호출 모드 설정. call_claude는 각 테스트가 가짜로 바꾼다."""
    monkeypatch.setenv("CLAUDE_MOCK", "false")
    monkeypatch.setenv("GMS_API_KEY", "test-key")
    monkeypatch.setenv("GMS_BASE_URL", "http://gms.invalid")


def _fake_claude(monkeypatch, replies: list):
    """replies를 차례로 돌려주는 가짜 call_claude. 값이 예외면 던진다. 받은 프롬프트를 calls에 남긴다."""
    calls: list[str] = []

    async def fake(prompt, **_kwargs):
        calls.append(prompt)
        reply = replies[len(calls) - 1]
        if isinstance(reply, BaseException):
            raise reply
        return reply

    monkeypatch.setattr(claude_service, "call_claude", fake)
    return calls


client = TestClient(app)


def test_returns_comment(live, monkeypatch):  # T1
    calls = _fake_claude(monkeypatch, [GOOD_COMMENT])
    res = client.post("/ai/weekly-report/comment", json=_request())
    assert res.status_code == 200
    assert res.json() == {"comment": GOOD_COMMENT}
    assert len(calls) == 1


def test_retries_once_when_digits(live, monkeypatch):  # T2
    calls = _fake_claude(monkeypatch, ["단백질이 72%예요.", GOOD_COMMENT])
    res = client.post("/ai/weekly-report/comment", json=_request())
    assert res.status_code == 200
    assert res.json()["comment"] == GOOD_COMMENT
    assert len(calls) == 2


def test_502_when_digits_twice(live, monkeypatch):  # T3
    leaked = "단백질이 72%예요."
    calls = _fake_claude(monkeypatch, [leaked, "운동은 3회였어요."])
    res = client.post("/ai/weekly-report/comment", json=_request())
    assert res.status_code == 502
    assert res.json() == {"detail": FAILURE_DETAIL}
    assert leaked not in res.text
    assert len(calls) == 2


def test_fullwidth_digits_rejected(live, monkeypatch):  # T4
    calls = _fake_claude(monkeypatch, ["운동을 ７번 했어요.", GOOD_COMMENT])
    res = client.post("/ai/weekly-report/comment", json=_request())
    assert res.status_code == 200
    assert len(calls) == 2


def test_retries_when_too_long(live, monkeypatch):  # T5
    too_long = "가" * (weekly_report_service.MAX_CHARS + 1)
    short = "가" * 59 + "요"
    calls = _fake_claude(monkeypatch, [too_long, short])
    res = client.post("/ai/weekly-report/comment", json=_request())
    assert res.status_code == 200
    assert res.json()["comment"] == short
    assert len(calls) == 2


def test_retries_when_too_many_sentences(live, monkeypatch):  # T12
    three = "식단을 잘 지켰어요. 운동도 했어요. 다음 주도 힘내요."
    calls = _fake_claude(monkeypatch, [three, GOOD_COMMENT])
    res = client.post("/ai/weekly-report/comment", json=_request())
    assert res.status_code == 200
    assert res.json()["comment"] == GOOD_COMMENT
    assert len(calls) == 2


def test_retries_when_empty(live, monkeypatch):  # T13
    calls = _fake_claude(monkeypatch, ["   ", GOOD_COMMENT])
    res = client.post("/ai/weekly-report/comment", json=_request())
    assert res.status_code == 200
    assert res.json()["comment"] == GOOD_COMMENT
    assert len(calls) == 2


@pytest.mark.parametrize("error", [TimeoutError("timed out: secret-body"), RuntimeError("GMS 500: secret-body")])
def test_502_when_claude_fails(live, monkeypatch, error):  # T6
    calls = _fake_claude(monkeypatch, [error])
    res = client.post("/ai/weekly-report/comment", json=_request())
    assert res.status_code == 502
    assert res.json() == {"detail": FAILURE_DETAIL}
    assert "secret-body" not in res.text
    assert len(calls) == 1


@pytest.mark.parametrize(
    "body",
    [
        _request(periodDays=0),
        _request(diet={"loggedDays": 5, "achievedDays": 4, "avgIntakeKcal": 1820, "avgTargetKcal": 1900, "level": "GREAT"}),
        _request(unknownField=1),
    ],
)
def test_422_on_invalid_request(body):  # T7
    res = client.post("/ai/weekly-report/comment", json=body)
    assert res.status_code == 422


def test_nulls_accepted(live, monkeypatch):  # T8
    _fake_claude(monkeypatch, [GOOD_COMMENT])
    res = client.post("/ai/weekly-report/comment", json=_no_record_request())
    assert res.status_code == 200


def test_mock_mode_returns_fixed_sentence(monkeypatch):  # T9 (conftest가 CLAUDE_MOCK=true)
    calls = _fake_claude(monkeypatch, [GOOD_COMMENT])
    res = client.post("/ai/weekly-report/comment", json=_request())
    assert res.status_code == 200
    comment = res.json()["comment"]
    assert comment == weekly_report_service.MOCK_COMMENT
    assert weekly_report_service.violation(comment) is None
    assert calls == []


def test_prompt_contains_rules_and_labels(live, monkeypatch):  # T10
    calls = _fake_claude(monkeypatch, [GOOD_COMMENT])
    request = WeeklyReportCommentRequest.model_validate(_request(healthGoal="GAIN"))
    asyncio.run(weekly_report_service.generate_comment(request))
    prompt = calls[0]
    assert "숫자(아라비아 숫자)를 절대 쓰지 않는다" in prompt
    assert '"level": "FAIR"' in prompt
    assert '"weakest": "PROTEIN"' in prompt
    assert '"healthGoal": "GAIN"' in prompt
    assert "한글 수(예: 세 번, 칠십 퍼센트)로도 쓰지 않는다" in prompt


def test_openapi_has_weekly_report_path():  # T11
    paths = app.openapi()["paths"]
    assert "post" in paths["/ai/weekly-report/comment"]
