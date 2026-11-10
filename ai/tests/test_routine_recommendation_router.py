from fastapi.testclient import TestClient
import pytest

from app.main import app
from app.routers.routine_recommendation import CONFIG_FAILURE_DETAIL, FAILURE_DETAIL
from app.services import claude_service

client = TestClient(app)
PATH = "/ai/routine/recommendation"

CANDIDATES = [
    (1, "바벨 스쿼트", "LOWER_BODY", "WEIGHT_REPS"),
    (2, "레그 프레스", "LOWER_BODY", "WEIGHT_REPS"),
    (3, "벤치 프레스", "CHEST", "WEIGHT_REPS"),
    (4, "바벨 로우", "BACK", "WEIGHT_REPS"),
    (5, "덤벨 컬", "ARM", "WEIGHT_REPS"),
    (6, "플랭크", "CORE", "DURATION"),
    (7, "러닝머신", "CARDIO", "DURATION"),
]


def request_body(**survey):
    body = {
        "survey": {
            "times_per_week": 3,
            "style": "ANY",
            "goal": "HEALTH",
            "session_length": "FROM_45_TO_60",
            "experience": "UNDER_6_MONTHS",
            **survey,
        },
        "profile": {"gender": "FEMALE", "weight_kg": 58.5, "activity_level": "LIGHT"},
        "candidates": [
            {"exercise_id": i, "name": n, "body_part": p, "record_type": t} for i, n, p, t in CANDIDATES
        ],
    }
    return body


@pytest.fixture
def no_llm(monkeypatch):
    async def forbidden(*args, **kwargs):
        pytest.fail("Claude를 호출했습니다.")

    monkeypatch.setattr(claude_service, "call_claude", forbidden)


def test_mock_returns_valid_plan(no_llm):  # T1
    response = client.post(PATH, json=request_body(focus_body_parts=["LOWER_BODY"], excluded_body_parts=["ARM"]))

    assert response.status_code == 200
    body = response.json()
    assert sum(r["times_per_week"] for r in body["routines"]) == 3
    parts = {c[0]: c[2] for c in CANDIDATES}
    used = [parts[e["exercise_id"]] for r in body["routines"] for e in r["exercises"]]
    assert "ARM" not in used
    assert "LOWER_BODY" in used
    assert body["needs_medical_notice"] is False
    assert body["model"] == "mock-routine-recommendation"


@pytest.mark.parametrize(
    "body",
    [
        request_body(times_per_week=0),
        request_body(free_text="가" * 201),
        request_body(focus_body_parts=["CHEST"], excluded_body_parts=["CHEST"]),
        {**request_body(), "candidates": request_body()["candidates"] * 2},
        {**request_body(), "candidates": []},
        {**request_body(focus_body_parts=["SHOULDER"])},
        request_body(excluded_body_parts=["CHEST", "BACK", "ARM", "LOWER_BODY", "CORE", "CARDIO"]),
        request_body(focus_body_parts=["CHEST", "CHEST"]),
        request_body(goal="CUSTOM"),
        request_body(goal_note="벌크업"),
        request_body(discomfort_areas=["CUSTOM"]),
        request_body(discomfort_note="골반"),
    ],
    ids=["times_zero", "free_text_201", "focus_excluded_overlap", "duplicate_ids", "no_candidates",
         "focus_without_candidate", "nothing_left", "duplicate_part", "custom_goal_without_note",
         "goal_note_without_custom", "custom_discomfort_without_note", "discomfort_note_without_custom"],
)
def test_rejects_invalid_survey(no_llm, body):  # T2
    response = client.post(PATH, json=body)

    assert response.status_code == 422
    assert "가" * 201 not in response.text
    assert "input" not in response.text


def test_llm_errors(monkeypatch):  # T12
    monkeypatch.setenv("CLAUDE_MOCK", "false")
    monkeypatch.setenv("GMS_API_KEY", "test-key")
    monkeypatch.setenv("GMS_BASE_URL", "http://gms.invalid")

    async def boom(*args, **kwargs):
        raise RuntimeError("upstream secret body")

    monkeypatch.setattr(claude_service, "call_claude", boom)
    response = client.post(PATH, json=request_body())
    assert response.status_code == 502
    assert response.json() == {"detail": FAILURE_DETAIL}

    async def config_error(*args, **kwargs):
        raise claude_service.ClaudeConfigError("missing key")

    monkeypatch.setattr(claude_service, "call_claude", config_error)
    response = client.post(PATH, json=request_body())
    assert response.status_code == 503
    assert response.json() == {"detail": CONFIG_FAILURE_DETAIL}


def test_mock_handles_every_focus_part(no_llm):  # 리뷰 A: 집중 부위가 많아도 종목 상한 안에서 200
    focus = ["CHEST", "BACK", "ARM", "LOWER_BODY", "CORE", "CARDIO"]
    many = request_body(focus_body_parts=focus)
    many["candidates"] += [
        {"exercise_id": 100 + i, "name": f"추가 {i}", "body_part": p, "record_type": "WEIGHT_REPS"}
        for i, p in enumerate(["CHEST", "BACK", "ARM", "LOWER_BODY", "CORE", "CHEST", "BACK"])
    ]

    response = client.post(PATH, json=many)

    assert response.status_code == 200
    assert len(response.json()["routines"][0]["exercises"]) <= 10


def test_invalid_llm_answers_return_502(monkeypatch):  # 리뷰 F: 검사 실패 경로의 라우터 응답
    monkeypatch.setenv("CLAUDE_MOCK", "false")
    monkeypatch.setenv("GMS_API_KEY", "test-key")
    monkeypatch.setenv("GMS_BASE_URL", "http://gms.invalid")

    async def invalid(*args, **kwargs):
        return '{"routines": [], "comment": "x", "needs_medical_notice": false}'

    monkeypatch.setattr(claude_service, "call_claude", invalid)
    response = client.post(PATH, json=request_body())

    assert response.status_code == 502
    assert response.json() == {"detail": FAILURE_DETAIL}


def test_mock_passes_with_many_candidates_per_part(no_llm):  # R3 F1 회귀: 부위마다 후보가 여럿이고 상체 전체 집중
    body = request_body(times_per_week=3, focus_body_parts=["CHEST", "BACK", "SHOULDER", "ARM"])
    body["candidates"] += [
        {"exercise_id": 200 + i, "name": f"추가 {i}", "body_part": p, "record_type": "WEIGHT_REPS"}
        for i, p in enumerate(["CHEST", "BACK", "SHOULDER", "SHOULDER", "ARM", "LOWER_BODY", "CORE"])
    ]

    response = client.post(PATH, json=body)

    assert response.status_code == 200
