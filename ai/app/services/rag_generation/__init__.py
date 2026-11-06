"""Offline S4 mock generation only. No router, retrieval, persistence or live calls."""
import math

import httpx

from ...server_config import load_settings
from .. import claude_service
from ..rag_evidence import Evidence
from ..rag_output import GenerationResult, parse_output
from ..rag_prompt import SYSTEM, build_prompt


async def generate(question, evidence, *, settings=None, transport=None, on_metadata=None):
    settings = settings or load_settings()
    # There is deliberately no live-enable switch in the S4-A/B implementation.
    if not settings.claude_mock and not isinstance(transport, httpx.MockTransport):
        return GenerationResult('error', error_code='live_evaluation_not_approved')
    try:
        evidence = tuple(evidence)
        if (any(not isinstance(e, Evidence) or not e.text.strip() or len(e.text) > 180 or
                not math.isfinite(e.score) for e in evidence) or
                len({e.id for e in evidence}) != len(evidence)):
            raise ValueError('invalid evidence')
        prompt = build_prompt(question, evidence, settings.claude_model)
    except (ValueError, TypeError):
        return GenerationResult('error', error_code='invalid_input')
    if not evidence or max(e.score for e in evidence) <= 0:
        return GenerationResult('insufficient_evidence', clarification='확인할 수 있는 근거가 부족합니다.')
    metadata = []

    def observe(value):
        metadata.append(value)
        if on_metadata is not None:
            on_metadata(value)

    try:
        raw = await claude_service.call_claude(prompt, system=SYSTEM, max_tokens=800,
            settings=settings, transport=transport, on_metadata=observe,
            log_context={'operation': 'rag_s4_mock'})
    except Exception:
        return GenerationResult('error', error_code='generation_failed')
    if metadata and metadata[-1].stop_reason == 'max_tokens':
        return GenerationResult('error', error_code='generation_truncated')
    try:
        return parse_output(raw, evidence)
    except (ValueError, TypeError, KeyError, RecursionError):
        return GenerationResult('error', error_code='invalid_generation_output')
