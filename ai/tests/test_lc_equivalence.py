"""RAG_ORCHESTRATOR=lcel behaves exactly like legacy on the frozen question sets (S15P31E101-822).

Same evidence ids, same provider request bodies (messages, model, limits) and the same
result or error code, for every question in ml/evaluation/personalized_chat_674/*.jsonl.
"""
import asyncio
import json
import logging
import os
from pathlib import Path
from uuid import uuid4

import pytest
from fastapi.testclient import TestClient

from app.main import app
from app.rag_chat import personalized_generation as pg
from app.rag_chat.lc.callbacks import StageTimingHandler
from app.rag_chat.lc.chain import run_personal_chain
from app.schemas.personalized_chat import GenerationRequest
from scripts import rag_orchestrator_equivalence as eq

pytestmark = pytest.mark.skipif(not eq.EVAL_DIR.is_dir(), reason="evaluation sets are not in this checkout")


@pytest.fixture
def live_xai(monkeypatch):
    monkeypatch.setenv("CLAUDE_MOCK", "false")
    monkeypatch.setenv("LLM_PROVIDER", "xai")
    monkeypatch.setenv("XAI_API_KEY", "synthetic-equivalence-key")


def _check(report):
    summary = eq.summarize(report)
    total = summary["questions"]
    assert summary["same_evidence"] == summary["same_requests"] == summary["same_result"] == total, \
        [r for r in report if not (r["same_evidence"] and r["same_requests"] and r["same_result"])]
    return summary


@pytest.mark.parametrize("name", eq.SETS)
def test_synthetic_index_equivalence(live_xai, name):
    rows = eq.load_sets([name])
    summary = _check(asyncio.run(eq.compare(rows, eq.SyntheticIndex())))
    assert summary["questions"] == len(rows) > 0


def test_synthetic_index_covers_every_branch(live_xai):
    summary = _check(asyncio.run(eq.compare(eq.load_sets(), eq.SyntheticIndex())))
    assert summary["questions"] == 109
    assert summary["retrieval_skipped"] > 0 and summary["with_evidence"] > 0 and summary["repaired"] > 0


@pytest.mark.skipif(not os.environ.get("KKUGI_RAG_CACHE_DIR"), reason="set KKUGI_RAG_CACHE_DIR to the E5 model cache")
def test_real_e5_equivalence(live_xai, monkeypatch):
    monkeypatch.setenv("MODEL_CACHE_DIR", os.environ["KKUGI_RAG_CACHE_DIR"])
    summary = _check(asyncio.run(eq.compare(eq.load_sets())))
    assert summary["questions"] == 109 and summary["with_evidence"] > 0


def _post(body):
    return TestClient(app).post("/ai/chat/v2", json=body, headers={
        "X-Request-Id": str(uuid4()), "X-Request-Timeout-Ms": "10000"})


def _stub(monkeypatch, drafts, hits):
    calls = []
    monkeypatch.setattr(pg.claude_service, "is_mock", lambda: False)
    monkeypatch.setattr(pg, "retrieve_evidence", lambda question: [dict(h) for h in hits])

    async def call_claude(prompt, *, system, max_tokens, on_metadata):
        calls.append((prompt, system, max_tokens))
        on_metadata(pg.claude_service.CallMetadata("m", False, 10, 5, "stop"))
        return json.dumps(drafts[len(calls) - 1], ensure_ascii=False)
    monkeypatch.setattr(pg.claude_service, "call_claude", call_claude)
    return calls


SOURCE = "운동선수의 하루 단백질 섭취 범위는 체중 1kg당 1.2~2.0g이다."
HIT = dict(id="c1", doc_id="d1", version="v1", source_url="https://example.org/1", text=SOURCE, title="단백질")
BODY = dict(question="오늘 내 식단을 평가해 줘. 단백질은 운동선수 기준으로 해석해 줘.",
            route=dict(diet=True, workout=False, period="today", clarify=False),
            context=dict(mealCount=2, loggedDays=1, proteinG=55))
FIRST = dict(status="answered", text="체중 60kg이라면 72~120g이 필요해요. 오늘 단백질은 55g이에요.", refs=[])
OK = dict(status="answered", text="오늘 단백질은 55g이에요. 운동선수 기준은 체중을 알아야 비교할 수 있어요.", refs=[])


def _frames(response):
    return [{k: v for k, v in json.loads(line[6:]).items() if k != "messageId"}
            for line in response.text.splitlines() if line.startswith("data: ")]


def test_http_stream_is_identical(monkeypatch):
    outputs = {}
    for orchestrator in ("legacy", "lcel"):
        monkeypatch.setenv("RAG_ORCHESTRATOR", orchestrator)
        calls = _stub(monkeypatch, (FIRST, OK), (HIT,))
        response = _post(BODY)
        outputs[orchestrator] = (response.status_code, _frames(response), calls)
    assert outputs["legacy"] == outputs["lcel"]
    assert outputs["lcel"][0] == 200 and len(outputs["lcel"][2]) == 2


def test_unknown_orchestrator_fails_clearly(monkeypatch):
    monkeypatch.setenv("RAG_ORCHESTRATOR", "langgraph")
    calls = _stub(monkeypatch, (OK,), (HIT,))
    response = _post(BODY)
    assert response.status_code == 503 and response.json()["code"] == "RAG_NOT_READY"
    assert calls == []


def test_stage_timing_log_has_stages_and_tokens_only(monkeypatch, caplog):
    _stub(monkeypatch, (FIRST, OK), (HIT,))
    request = GenerationRequest.model_validate(dict(BODY, question="오늘 단백질 메뉴 추천해 줘"))
    handler = StageTimingHandler()
    with caplog.at_level(logging.INFO, logger="ai.personal_chat.stages"):
        asyncio.run(run_personal_chain(request, pg._summary(request), handler=handler))
    record = json.loads([r.getMessage() for r in caplog.records if "chat_stage_timing" in r.getMessage()][-1])
    assert set(record["stages"]) == {"plan", "retrieve", "context", "generate", "validate", "repair"}
    assert len(record["stages"]["validate"]) == 2
    assert record["llmCalls"] == 2 and record["inputTokens"] == 20 and record["outputTokens"] == 10
    assert record["failedStage"] == "validate"  # the first draft's mismatch, recovered by repair
    text = caplog.text
    assert "단백질" not in text and SOURCE not in text


def test_skip_branch_is_recorded(monkeypatch, caplog):
    _stub(monkeypatch, (dict(status="answered", text="오늘 기록을 확인했어요.", refs=[]),), (HIT,))
    request = GenerationRequest.model_validate(dict(BODY, question="오늘 먹은 기록 보여줘"))
    handler = StageTimingHandler()
    try:
        asyncio.run(run_personal_chain(request, pg._summary(request), handler=handler))
    except Exception:
        pass
    assert "skip_retrieval" in handler.stages and "retrieve" not in handler.stages
