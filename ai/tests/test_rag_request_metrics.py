"""chat_request_metrics: one privacy-safe JSON line per v2 chat request on both paths (S15P31E101-823)."""
import json
import logging
from uuid import uuid4

import pytest
from fastapi.testclient import TestClient

from app.main import app
from app.rag_chat import personalized_generation as pg
from app.rag_chat import request_metrics, rollout
from app.rag_chat.lc import chain

FIELDS = {
    "event", "orchestrator", "selected", "mode", "ratio", "bucket", "rolloutKey", "route", "period",
    "latencyMs", "outcome", "status", "errorType", "fallback", "fallbackError", "retrievalSkipped",
    "evidenceCount", "zeroEvidence", "repairAttempted", "llmCalls", "inputTokens", "outputTokens",
    "provider", "model",
}
SOURCE = "운동선수의 하루 단백질 섭취 범위는 체중 1kg당 1.2~2.0g이다."
HIT = dict(id="c1", doc_id="d1", version="v1", source_url="https://example.org/1", text=SOURCE, title="단백질")
QUESTION = "오늘 내 식단을 평가해 줘. 단백질은 운동선수 기준으로 해석해 줘."
BODY = dict(question=QUESTION, route=dict(diet=True, workout=False, period="today", clarify=False),
            context=dict(mealCount=2, loggedDays=1, proteinG=55))
FIRST = dict(status="answered", text="체중 60kg이라면 72~120g이 필요해요. 오늘 단백질은 55g이에요.", refs=[])
OK = dict(status="answered", text="오늘 단백질은 55g이에요. 운동선수 기준은 체중을 알아야 비교할 수 있어요.", refs=[])
GENERAL = dict(question="단백질 간식 추천해 줘", route=dict(diet=False, workout=False, period="today", clarify=False),
               context={})
SECRET_KEY = "synthetic-metrics-xai-key"


@pytest.fixture(autouse=True)
def live(monkeypatch):
    monkeypatch.setattr(pg.claude_service, "is_mock", lambda: False)
    monkeypatch.setenv("LLM_PROVIDER", "xai")
    monkeypatch.setenv("XAI_API_KEY", SECRET_KEY)
    monkeypatch.setenv("RAG_ORCHESTRATOR", "legacy")


def stub(monkeypatch, drafts, hits=(), metadata=None):
    calls = []
    monkeypatch.setattr(pg, "retrieve_evidence", lambda question: [dict(h) for h in hits])

    async def call_claude(prompt, *, system, max_tokens, on_metadata):
        calls.append(prompt)
        on_metadata(metadata or pg.claude_service.CallMetadata("grok-test", False, 10, 5, "stop"))
        return json.dumps(drafts[len(calls) - 1], ensure_ascii=False)
    monkeypatch.setattr(pg.claude_service, "call_claude", call_claude)
    return calls


def post(body=BODY, headers=None):
    return TestClient(app).post("/ai/chat/v2", json=body, headers={
        "X-Request-Id": str(uuid4()), "X-Request-Timeout-Ms": "10000", **(headers or {})})


def records(caplog):
    return [json.loads(r.getMessage()) for r in caplog.records
            if r.name == "ai.personal_chat.requests" and request_metrics.EVENT in r.getMessage()]


def one(caplog, body=BODY, headers=None):
    with caplog.at_level(logging.INFO, logger="ai.personal_chat.requests"):
        response = post(body, headers)
    lines = records(caplog)
    assert len(lines) == 1, lines
    assert set(lines[0]) == FIELDS
    return response, lines[0]


@pytest.mark.parametrize("path", ["legacy", "lcel"])
def test_full_request_on_each_path(monkeypatch, caplog, path):
    monkeypatch.setenv("RAG_ORCHESTRATOR", path)
    stub(monkeypatch, (FIRST, OK), (HIT,))
    response, line = one(caplog)
    assert response.status_code == 200
    assert line["latencyMs"] >= 0
    assert {k: v for k, v in line.items() if k != "latencyMs"} == dict(
        event="chat_request_metrics", orchestrator=path, selected=path, mode="forced", ratio=None, bucket=None,
        rolloutKey="request_id", route="diet", period="today", outcome="ok", status="answered", errorType=None,
        fallback=False, fallbackError=None, retrievalSkipped=False, evidenceCount=1, zeroEvidence=False,
        repairAttempted=True, llmCalls=2, inputTokens=20, outputTokens=10, provider="xai", model="grok-test")


def test_both_paths_report_the_same_request(monkeypatch, caplog):
    seen = {}
    for path in ("legacy", "lcel"):
        caplog.clear()
        monkeypatch.setenv("RAG_ORCHESTRATOR", path)
        stub(monkeypatch, (FIRST, OK), (HIT,))
        _, line = one(caplog)
        seen[path] = {k: v for k, v in line.items() if k not in {"latencyMs", "orchestrator", "selected"}}
    assert seen["legacy"] == seen["lcel"]


@pytest.mark.parametrize("path", ["legacy", "lcel"])
def test_zero_evidence_after_threshold(monkeypatch, caplog, path):
    monkeypatch.setenv("RAG_ORCHESTRATOR", path)
    stub(monkeypatch, (dict(status="answered", text="포장의 영양 표시를 먼저 확인해 보세요.", refs=[]),), ())
    _, line = one(caplog, GENERAL)
    assert (line["route"], line["retrievalSkipped"], line["evidenceCount"], line["zeroEvidence"]) == \
        ("general", False, 0, True)


@pytest.mark.parametrize("path", ["legacy", "lcel"])
def test_skipped_retrieval_is_not_zero_evidence(monkeypatch, caplog, path):
    monkeypatch.setenv("RAG_ORCHESTRATOR", path)
    stub(monkeypatch, (dict(status="answered", text="오늘 식사는 2번 기록했어요.", refs=[]),), (HIT,))
    _, line = one(caplog, dict(BODY, question="오늘 먹은 기록 보여줘"))
    assert (line["retrievalSkipped"], line["evidenceCount"], line["zeroEvidence"]) == (True, 0, None)


def test_ratio_mode_records_bucket_not_key(monkeypatch, caplog):
    monkeypatch.setenv("RAG_ORCHESTRATOR", "auto")
    monkeypatch.setenv("RAG_LCEL_RATIO", "50")
    stub(monkeypatch, (OK,), (HIT,))
    key = "member-private-rollout-key"
    _, line = one(caplog, headers={"X-Rollout-Key": key})
    expected = "lcel" if rollout.bucket(key) < 50 else "legacy"
    assert (line["mode"], line["ratio"], line["bucket"], line["rolloutKey"], line["selected"]) == \
        ("ratio", 50, rollout.bucket(key), "header", expected)
    assert key not in caplog.text


def test_fallback_is_recorded(monkeypatch, caplog):
    monkeypatch.setenv("RAG_ORCHESTRATOR", "lcel")
    stub(monkeypatch, (OK,), (HIT,))

    async def broken(request, summary, *, handler=None):
        pg._retrieval_plan(request)
        raise RuntimeError("wiring")
    monkeypatch.setattr(chain, "run_personal_chain", broken)
    response, line = one(caplog)
    assert response.status_code == 200
    assert (line["selected"], line["orchestrator"], line["fallback"], line["fallbackError"], line["outcome"]) == \
        ("lcel", "legacy", True, "RuntimeError", "ok")
    assert line["llmCalls"] == 1 and line["evidenceCount"] == 1


@pytest.mark.parametrize("path", ["legacy", "lcel"])
def test_failure_is_recorded_with_its_code(monkeypatch, caplog, path):
    monkeypatch.setenv("RAG_ORCHESTRATOR", path)
    stub(monkeypatch, (FIRST, FIRST), (HIT,))
    response, line = one(caplog)
    assert response.status_code == 502
    assert (line["outcome"], line["errorType"], line["status"], line["repairAttempted"], line["llmCalls"]) == \
        ("error", "ANSWER_VALIDATION_FAILED", None, True, 2)


def test_invalid_configuration_is_recorded(monkeypatch, caplog):
    monkeypatch.setenv("RAG_ORCHESTRATOR", "auto")
    monkeypatch.setenv("RAG_LCEL_RATIO", "200")
    calls = stub(monkeypatch, (OK,), (HIT,))
    response, line = one(caplog)
    assert response.status_code == 503 and calls == []
    assert (line["errorType"], line["orchestrator"], line["llmCalls"]) == ("RAG_NOT_READY", None, 0)


def test_tokens_stay_unknown_when_the_provider_omits_them(monkeypatch, caplog):
    stub(monkeypatch, (OK,), (HIT,), metadata=pg.claude_service.CallMetadata("grok-test", False, None, None, "stop"))
    _, line = one(caplog)
    assert (line["llmCalls"], line["inputTokens"], line["outputTokens"]) == (1, None, None)


def test_configured_model_when_metadata_has_none(monkeypatch, caplog):
    monkeypatch.setenv("XAI_MODEL", "grok-configured")
    stub(monkeypatch, (OK,), (HIT,), metadata=pg.claude_service.CallMetadata("", False, 3, 4, "stop"))
    _, line = one(caplog)
    assert (line["provider"], line["model"]) == ("xai", "grok-configured")


def test_mock_mode_is_its_own_path(monkeypatch, caplog):
    monkeypatch.setattr(pg.claude_service, "is_mock", lambda: True)
    _, line = one(caplog)
    assert (line["orchestrator"], line["mode"], line["provider"], line["llmCalls"]) == ("mock", "mock", "mock", 0)


@pytest.mark.parametrize("path", ["legacy", "lcel"])
def test_no_question_health_data_answer_or_secret_is_logged(monkeypatch, caplog, path):
    monkeypatch.setenv("RAG_ORCHESTRATOR", path)
    stub(monkeypatch, (FIRST, OK), (HIT,))
    _, line = one(caplog, headers={"X-Rollout-Key": "member-42-hash"})
    text = json.dumps(line, ensure_ascii=False)
    for private in (QUESTION, "단백질", "운동선수", SOURCE, OK["text"], "55g", "proteinG", "mealCount",
                    "member-42-hash", SECRET_KEY, "example.org"):
        assert private not in text


@pytest.mark.parametrize("path", ["legacy", "lcel"])
def test_metrics_failure_never_replaces_the_answer(monkeypatch, caplog, path):
    monkeypatch.setenv("RAG_ORCHESTRATOR", path)
    stub(monkeypatch, (OK,), (HIT,))

    def broken():
        raise RuntimeError("settings unavailable")
    monkeypatch.setattr(request_metrics, "load_settings", broken)
    with caplog.at_level(logging.INFO, logger="ai.personal_chat.requests"):
        response = post()
    assert response.status_code == 200
    assert [r["event"] for r in records(caplog)] == ["chat_request_metrics_failed"]
    assert '"event": "chat_request_metrics_failed", "error": "RuntimeError"' in caplog.text
    assert "settings unavailable" not in caplog.text
