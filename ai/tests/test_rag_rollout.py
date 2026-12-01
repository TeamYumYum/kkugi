"""RAG_LCEL_RATIO canary split, forced RAG_ORCHESTRATOR paths and the lcel → legacy fallback (S15P31E101-823)."""
import json
import logging
from uuid import uuid4

import pytest
from fastapi.testclient import TestClient

from app.main import app
from app.rag_chat import personalized_generation as pg
from app.rag_chat import rollout
from app.rag_chat.errors import ChatFailure
from app.rag_chat.lc import chain
from app.server_config import load_settings

BODY = dict(question="단백질이 많은 간식 추천해 줘", route=dict(diet=False, workout=False, period="today", clarify=False),
            context={})


def key_in(low, high):
    """A rollout key whose bucket is in [low, high)."""
    return next(k for k in (f"member-{i}" for i in range(10_000)) if low <= rollout.bucket(k) < high)


@pytest.fixture
def paths(monkeypatch):
    """Record which orchestrator answered; neither touches E5 or the provider."""
    ran = []
    monkeypatch.setattr(pg.claude_service, "is_mock", lambda: False)

    async def legacy(request, summary):
        ran.append("legacy")
        return "insufficient_evidence", "legacy", []

    async def lcel(request, summary, *, handler=None):
        ran.append("lcel")
        return "insufficient_evidence", "lcel", []
    monkeypatch.setattr(pg, "_legacy", legacy)
    monkeypatch.setattr(chain, "run_personal_chain", lcel)
    return ran


def post(headers=None, body=BODY):
    return TestClient(app).post("/ai/chat/v2", json=body, headers={
        "X-Request-Id": str(uuid4()), "X-Request-Timeout-Ms": "10000", **(headers or {})})


def done(response):
    frames = [json.loads(line[6:]) for line in response.text.splitlines() if line.startswith("data: ")]
    return frames[-1]


# --- decision -------------------------------------------------------------------------------------------

def test_defaults_keep_every_request_on_legacy(monkeypatch):
    monkeypatch.delenv("RAG_ORCHESTRATOR", raising=False)
    monkeypatch.delenv("RAG_LCEL_RATIO", raising=False)
    settings = load_settings()
    assert (settings.rag_orchestrator, settings.rag_lcel_ratio) == ("auto", "0")
    assert {rollout.decide("auto", "0", f"k{i}").path for i in range(500)} == {"legacy"}


def test_bucket_is_deterministic_and_in_range():
    assert rollout.bucket("member-1") == rollout.bucket("member-1")
    assert all(0 <= rollout.bucket(f"k{i}") < 100 for i in range(1000))


@pytest.mark.parametrize("ratio", [10, 20, 50])
def test_ratio_is_the_share_of_keys(ratio):
    keys = [f"member-{i}" for i in range(20_000)]  # fixed keys: the share is deterministic, not a random draw
    share = sum(rollout.decide("auto", str(ratio), k).path == "lcel" for k in keys) / len(keys)
    assert abs(share - ratio / 100) < 0.015


def test_extremes():
    assert {rollout.decide("auto", "0", f"k{i}").path for i in range(300)} == {"legacy"}
    assert {rollout.decide("auto", "100", f"k{i}").path for i in range(300)} == {"lcel"}


def test_raising_the_ratio_never_moves_a_key_back_to_legacy():
    steps = (0, 10, 20, 50, 100)
    for i in range(2000):
        on_lcel = [rollout.decide("auto", str(r), f"k{i}").path == "lcel" for r in steps]
        assert on_lcel == sorted(on_lcel)  # False...False True...True


@pytest.mark.parametrize("forced", ["legacy", "lcel"])
@pytest.mark.parametrize("ratio", ["0", "100", "broken"])
def test_forced_path_ignores_the_ratio(forced, ratio):
    decision = rollout.decide(forced, ratio, "k")
    assert decision == rollout.Decision(forced, "forced", None, None)


@pytest.mark.parametrize("raw", ["", "-1", "101", "10.5", "05", "ten", "1e2", " 20%"])
def test_invalid_ratio_is_rejected(raw):
    with pytest.raises(rollout.RolloutConfigError):
        rollout.parse_ratio(raw)


def test_ratio_allows_surrounding_spaces():
    assert rollout.parse_ratio(" 20 ") == 20


def test_unknown_orchestrator_is_rejected():
    with pytest.raises(rollout.RolloutConfigError):
        rollout.decide("canary", "10", "k")


# --- HTTP boundary ---------------------------------------------------------------------------------------

def test_rollout_key_pins_one_member_to_one_path(monkeypatch, paths):
    monkeypatch.setenv("RAG_ORCHESTRATOR", "auto")
    monkeypatch.setenv("RAG_LCEL_RATIO", "50")
    low, high = key_in(0, 50), key_in(50, 100)
    for _ in range(3):
        assert post({"X-Rollout-Key": low}).status_code == 200
        assert post({"X-Rollout-Key": high}).status_code == 200
    assert paths == ["lcel", "legacy"] * 3


def test_without_rollout_key_each_request_is_a_draw(monkeypatch, paths):
    monkeypatch.setenv("RAG_ORCHESTRATOR", "auto")
    monkeypatch.setenv("RAG_LCEL_RATIO", "50")
    for _ in range(40):
        assert post().status_code == 200
    assert set(paths) == {"legacy", "lcel"}


@pytest.mark.parametrize("forced", ["legacy", "lcel"])
def test_forced_orchestrator_wins_over_ratio(monkeypatch, paths, forced):
    monkeypatch.setenv("RAG_ORCHESTRATOR", forced)
    monkeypatch.setenv("RAG_LCEL_RATIO", "100" if forced == "legacy" else "0")
    for key in (key_in(0, 1), key_in(99, 100)):
        assert post({"X-Rollout-Key": key}).status_code == 200
    assert paths == [forced, forced]


@pytest.mark.parametrize("value", ["", "a" * 129, "member 1", "a;b", "a/b"])
def test_invalid_rollout_key_is_rejected(monkeypatch, paths, value):
    response = post({"X-Rollout-Key": value})
    assert response.status_code == 422 and response.json()["code"] == "INVALID_INPUT"
    assert paths == []


def test_duplicate_rollout_key_is_rejected(paths):
    response = TestClient(app).post("/ai/chat/v2", json=BODY, headers=[
        ("X-Request-Id", str(uuid4())), ("X-Request-Timeout-Ms", "10000"),
        ("X-Rollout-Key", "a"), ("X-Rollout-Key", "b")])
    assert response.status_code == 422 and paths == []


@pytest.mark.parametrize("raw", ["101", "abc"])
def test_invalid_ratio_fails_the_chat_clearly(monkeypatch, paths, raw, caplog):
    monkeypatch.setenv("RAG_ORCHESTRATOR", "auto")
    monkeypatch.setenv("RAG_LCEL_RATIO", raw)
    with caplog.at_level(logging.WARNING, logger="ai.personal_chat"):
        response = post()
    assert response.status_code == 503 and response.json()["code"] == "RAG_NOT_READY"
    assert paths == []
    assert '"setting": "RAG_LCEL_RATIO"' in caplog.text and raw not in caplog.text.replace("RAG_LCEL_RATIO", "")


# --- fallback --------------------------------------------------------------------------------------------

@pytest.mark.parametrize("error", [RuntimeError("chain wiring"), ImportError("langchain_core"), KeyError("hits")])
def test_unexpected_lcel_error_falls_back_to_legacy(monkeypatch, paths, caplog, error):
    monkeypatch.setenv("RAG_ORCHESTRATOR", "lcel")

    async def broken(request, summary, *, handler=None):
        paths.append("lcel")
        raise error
    monkeypatch.setattr(chain, "run_personal_chain", broken)
    with caplog.at_level(logging.WARNING, logger="ai.personal_chat"):
        response = post()
    assert response.status_code == 200 and done(response)["clarification"] == "legacy"
    assert paths == ["lcel", "legacy"]
    fallback = [json.loads(r.getMessage()) for r in caplog.records if "chat_lcel_fallback" in r.getMessage()]
    assert fallback == [dict(event="chat_lcel_fallback", error=type(error).__name__)]
    assert str(error.args[0]) not in caplog.text


@pytest.mark.parametrize("code", ["GENERATION_FAILED", "ANSWER_VALIDATION_FAILED", "CHAT_TIMEOUT"])
def test_lcel_chat_failure_is_not_retried_on_legacy(monkeypatch, paths, code):
    monkeypatch.setenv("RAG_ORCHESTRATOR", "lcel")

    async def failing(request, summary, *, handler=None):
        paths.append("lcel")
        raise ChatFailure(code)
    monkeypatch.setattr(chain, "run_personal_chain", failing)
    response = post()
    assert response.json()["code"] == code and paths == ["lcel"]


def test_legacy_failure_has_no_fallback(monkeypatch, paths):
    monkeypatch.setenv("RAG_ORCHESTRATOR", "legacy")

    async def failing(request, summary):
        paths.append("legacy")
        raise ChatFailure("GENERATION_FAILED")
    monkeypatch.setattr(pg, "_legacy", failing)
    response = post()
    assert response.status_code == 502 and paths == ["legacy"]
