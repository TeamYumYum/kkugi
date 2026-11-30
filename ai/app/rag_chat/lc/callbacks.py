"""Per-stage latency and token counts for one chat request, logged as one JSON line.

Never logs the question, sources, draft or answer (same rule as chat_validation_rejected).
"""
import json
import logging
from time import perf_counter

from langchain_core.callbacks import BaseCallbackHandler

STAGES = ("plan", "skip_retrieval", "retrieve", "context", "generate", "validate", "repair")
logger = logging.getLogger("ai.personal_chat.stages")


class StageTimingHandler(BaseCallbackHandler):
    run_inline = True

    def __init__(self):
        self._started = {}
        self.stages = {}
        self.llm_calls = 0
        self.input_tokens = 0
        self.output_tokens = 0
        self.failed = None

    def _start(self, run_id, name):
        if name in STAGES:
            self._started[run_id] = (name, perf_counter())

    def _end(self, run_id, error=None):
        started = self._started.pop(run_id, None)
        if started:
            name, at = started
            self.stages.setdefault(name, []).append(round((perf_counter() - at) * 1000, 3))
            if error is not None and self.failed is None:
                self.failed = name

    def on_chain_start(self, serialized, inputs, *, run_id, **kwargs):
        self._start(run_id, kwargs.get("name"))

    def on_chain_end(self, outputs, *, run_id, **kwargs):
        self._end(run_id)

    def on_chain_error(self, error, *, run_id, **kwargs):
        self._end(run_id, error)

    def on_llm_end(self, response, *, run_id, **kwargs):
        self.llm_calls += 1
        usage = (response.llm_output or {}).get("token_usage") or {}
        self.input_tokens += usage.get("input_tokens", 0)
        self.output_tokens += usage.get("output_tokens", 0)

    def summary(self):
        return dict(event="chat_stage_timing", orchestrator="lcel", stages=self.stages, failedStage=self.failed,
                    llmCalls=self.llm_calls, inputTokens=self.input_tokens, outputTokens=self.output_tokens)

    def log(self):
        logger.info(json.dumps(self.summary(), ensure_ascii=False))
