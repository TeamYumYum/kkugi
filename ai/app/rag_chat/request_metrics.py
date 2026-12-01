"""One JSON log line per v2 chat request, to compare legacy and lcel during the rollout (S15P31E101-823).

Logger ai.personal_chat.requests, event chat_request_metrics. Only labels, counts, codes and timings are
recorded: never the question, previous question, account summary, sources, draft, answer, rollout key or
credentials. ai/scripts/rag_chat_metrics.py aggregates the lines per path.

Both orchestrators call the same helpers in personalized_generation (_retrieval_plan, _context,
_repair_context) and every generation reports CallMetadata, so the hooks below see both paths alike.
The request object lives in a ContextVar; LCEL copies the context into its executor threads but the
object is shared, so notes from those threads land on the same request.
"""
from contextvars import ContextVar
from dataclasses import dataclass, field
import json
import logging
from time import perf_counter

from app.server_config import load_settings
from .errors import ChatFailure

EVENT = "chat_request_metrics"
logger = logging.getLogger("ai.personal_chat.requests")
_current = ContextVar("chat_request_metrics", default=None)
_MODEL_FIELDS = {"claude": "claude_model", "openai": "openai_model", "xai": "xai_model"}


def route_kind(route):
    if route.clarify:
        return "clarify"
    if route.diet and route.workout:
        return "both"
    return "diet" if route.diet else "workout" if route.workout else "general"


def _provider():
    settings = load_settings()
    provider = settings.llm_provider if settings.llm_provider in _MODEL_FIELDS else "unknown"
    model = getattr(settings, _MODEL_FIELDS[provider]) if provider in _MODEL_FIELDS else None
    return provider, model


@dataclass
class RequestMetrics:
    rollout_key: str  # header | request_id: where the split key came from, never the key
    route: str
    period: str
    started: float = field(default_factory=perf_counter)
    orchestrator: str | None = None  # the path that produced the result (legacy after a fallback)
    selected: str | None = None  # the path the rollout chose
    mode: str | None = None  # forced | ratio | mock
    ratio: int | None = None
    bucket: int | None = None
    retrieval_skipped: bool | None = None
    evidence_count: int | None = None  # documents that passed DOCUMENT_THRESHOLD (0.857)
    repair_attempted: bool = False
    status: str | None = None
    error_type: str | None = None
    fallback_error: str | None = None
    llm_calls: int = 0
    input_tokens: int | None = None
    output_tokens: int | None = None
    model: str | None = None

    def decided(self, decision):
        self.orchestrator = self.selected = decision.path
        self.mode, self.ratio, self.bucket = decision.mode, decision.ratio, decision.bucket

    def mocked(self):
        self.orchestrator = self.selected = self.mode = "mock"

    def failed(self, error):
        self.error_type = error.code if isinstance(error, ChatFailure) else type(error).__name__

    def record(self):
        provider, configured = ("mock", None) if self.mode == "mock" else _provider()
        ran_retrieval = self.retrieval_skipped is False and self.evidence_count is not None
        return dict(
            event=EVENT, orchestrator=self.orchestrator, selected=self.selected, mode=self.mode,
            ratio=self.ratio, bucket=self.bucket, rolloutKey=self.rollout_key,
            route=self.route, period=self.period,
            latencyMs=round((perf_counter() - self.started) * 1000, 1),
            outcome="error" if self.error_type else "ok", status=self.status, errorType=self.error_type,
            fallback=self.fallback_error is not None, fallbackError=self.fallback_error,
            retrievalSkipped=self.retrieval_skipped, evidenceCount=self.evidence_count,
            zeroEvidence=(self.evidence_count == 0) if ran_retrieval else None,
            repairAttempted=self.repair_attempted, llmCalls=self.llm_calls,
            inputTokens=self.input_tokens, outputTokens=self.output_tokens,
            provider=provider, model=self.model or configured,
        )


def begin(request, rollout_key):
    metrics = RequestMetrics(rollout_key, route_kind(request.route), request.route.period)
    return metrics, _current.set(metrics)


def end(metrics, token):
    """Runs in the request's finally block: a metrics failure must never replace the answer or its error."""
    _current.reset(token)
    try:
        line = json.dumps(metrics.record(), ensure_ascii=False)
    except Exception as error:  # noqa: BLE001 - only the type, never the message
        logger.warning(json.dumps(dict(event="chat_request_metrics_failed", error=type(error).__name__)))
        return
    logger.info(line)


def note_plan(skip):
    if metrics := _current.get():
        metrics.retrieval_skipped = bool(skip)


def note_evidence(hits):
    if metrics := _current.get():
        metrics.evidence_count = len(hits)


def note_repair():
    if metrics := _current.get():
        metrics.repair_attempted = True


def note_llm(calls):
    """Gateway CallMetadata of one call_claude call. Tokens stay None until a provider reports them."""
    if not (metrics := _current.get()):
        return
    for call in calls:
        metrics.llm_calls += 1
        for name in ("input_tokens", "output_tokens"):
            value = getattr(call, name, None)
            if isinstance(value, int) and not isinstance(value, bool):
                setattr(metrics, name, (getattr(metrics, name) or 0) + value)
        model = getattr(call, "model", None)
        if isinstance(model, str) and model:
            metrics.model = model


def note_fallback(error):
    """lcel failed unexpectedly and legacy answers instead. Tokens already spent stay counted."""
    if metrics := _current.get():
        metrics.fallback_error = type(error).__name__
        metrics.orchestrator = "legacy"
        metrics.retrieval_skipped = metrics.evidence_count = None
        metrics.repair_attempted = False
