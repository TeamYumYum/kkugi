"""ai/scripts/rag_chat_metrics.py aggregates chat_request_metrics lines per path (S15P31E101-823)."""
import json
import logging
from uuid import uuid4

from fastapi.testclient import TestClient

from app.main import app
from app.rag_chat import personalized_generation as pg
from scripts import rag_chat_metrics as agg


def line(**fields):
    base = dict(event="chat_request_metrics", orchestrator="legacy", selected="legacy", mode="ratio", ratio=20,
                bucket=50, rolloutKey="header", route="general", period="today", latencyMs=100.0, outcome="ok",
                status="answered", errorType=None, fallback=False, fallbackError=None, retrievalSkipped=False,
                evidenceCount=1, zeroEvidence=False, repairAttempted=False, llmCalls=1, inputTokens=100,
                outputTokens=50, provider="xai", model="grok-test")
    base.update(fields)
    return "INFO:ai.personal_chat.requests:" + json.dumps(base, ensure_ascii=False)


def test_parse_keeps_only_metric_lines_behind_any_prefix():
    raw = [
        "ai-1  | " + line(latencyMs=1.0),
        'INFO:ai.personal_chat.stages:{"event": "chat_stage_timing", "orchestrator": "lcel"}',
        "INFO:     127.0.0.1 - POST /ai/chat/v2 200",
        "garbage {not json",
        line(latencyMs=2.0),
    ]
    assert [r["latencyMs"] for r in agg.parse(raw)] == [1.0, 2.0]


def test_percentile_is_nearest_rank():
    values = list(range(1, 101))
    assert (agg.percentile(values, 50), agg.percentile(values, 95), agg.percentile([7], 95)) == (50, 95, 7)
    assert agg.percentile([], 50) is None


def test_per_path_summary():
    raw = [line(latencyMs=float(ms)) for ms in range(1, 21)]
    raw += [line(selected="lcel", orchestrator="lcel", latencyMs=200.0, route="diet"),
            line(selected="lcel", orchestrator="lcel", latencyMs=300.0, zeroEvidence=True, evidenceCount=0),
            line(selected="lcel", orchestrator="legacy", latencyMs=400.0, fallback=True, fallbackError="RuntimeError"),
            line(selected="lcel", orchestrator="lcel", latencyMs=500.0, outcome="error", status=None,
                 errorType="GENERATION_FAILED", inputTokens=None, outputTokens=None, zeroEvidence=None,
                 retrievalSkipped=True)]
    summary = agg.summarize(list(agg.parse(raw)))
    legacy, lcel = summary["paths"]["legacy"], summary["paths"]["lcel"]
    assert legacy["requests"] == 20 and legacy["latencyMs"] == dict(p50=10.0, p95=19.0, max=20.0)
    assert legacy["errorRate"] == 0 and legacy["zeroEvidenceRate"] == 0
    assert lcel["requests"] == 4 and lcel["latencyMs"]["p95"] == 500.0
    assert lcel["errorRate"] == 0.25 and lcel["errors"] == {"GENERATION_FAILED": 1}
    assert lcel["fallbackRate"] == 0.25 and lcel["fallbackErrors"] == {"RuntimeError": 1}
    assert (lcel["zeroEvidenceRate"], lcel["retrievalRan"]) == (round(1 / 3, 4), 3)
    assert lcel["routes"] == {"general": 3, "diet": 1}
    assert lcel["statuses"] == {"answered": 3, "error": 1}
    assert lcel["tokens"] == dict(llmCalls=4, input=300, output=150, requestsReporting=3, avgPerRequest=150.0)
    assert summary["lcelMinusLegacy"]["p95LatencyMs"] == 481.0
    assert summary["lcelMinusLegacy"]["errorRate"] == 0.25
    text = agg.render(summary)
    assert "[legacy] requests 20" in text and "[lcel] requests 4" in text and "lcel - legacy" in text


def test_group_by_answering_path_moves_fallbacks_to_legacy():
    raw = [line(), line(selected="lcel", orchestrator="legacy", fallback=True, fallbackError="KeyError")]
    paths = agg.summarize(list(agg.parse(raw)), group="orchestrator")["paths"]
    assert list(paths) == ["legacy"] and paths["legacy"]["requests"] == 2


def test_empty_input():
    assert "no chat_request_metrics" in agg.render(agg.summarize([]))


def test_cli_reads_files_and_prints_json(tmp_path, capsys):
    log = tmp_path / "ai.log"
    log.write_text("\n".join([line(), line(selected="lcel", orchestrator="lcel")]) + "\n", encoding="utf-8")
    assert agg.main([str(log), "--json"]) == 0
    out = json.loads(capsys.readouterr().out)
    assert set(out["paths"]) == {"legacy", "lcel"}


def test_real_service_lines_round_trip(monkeypatch, caplog):
    """The service's own log lines feed the script unchanged."""
    monkeypatch.setattr(pg.claude_service, "is_mock", lambda: False)
    monkeypatch.setattr(pg, "retrieve_evidence", lambda question: [])
    monkeypatch.setenv("RAG_ORCHESTRATOR", "auto")
    monkeypatch.setenv("RAG_LCEL_RATIO", "50")

    async def call_claude(prompt, *, system, max_tokens, on_metadata):
        on_metadata(pg.claude_service.CallMetadata("grok-test", False, 12, 8, "stop"))
        return json.dumps(dict(status="answered", text="포장의 영양 표시를 먼저 확인해 보세요.", refs=[]),
                          ensure_ascii=False)
    monkeypatch.setattr(pg.claude_service, "call_claude", call_claude)
    body = dict(question="간식 고르는 방법 알려줘", route=dict(diet=False, workout=False, period="today", clarify=False),
                context={})
    with caplog.at_level(logging.INFO, logger="ai.personal_chat.requests"):
        for i in range(30):
            TestClient(app).post("/ai/chat/v2", json=body, headers={
                "X-Request-Id": str(uuid4()), "X-Request-Timeout-Ms": "10000", "X-Rollout-Key": f"member-{i}"})
    lines = [f"{r.levelname}:{r.name}:{r.getMessage()}" for r in caplog.records]
    summary = agg.summarize(list(agg.parse(lines)))
    assert sum(s["requests"] for s in summary["paths"].values()) == 30
    assert set(summary["paths"]) == {"legacy", "lcel"}
    for s in summary["paths"].values():
        assert s["errorRate"] == 0 and s["zeroEvidenceRate"] == 1.0
        assert s["tokens"]["input"] == 12 * s["requests"]
