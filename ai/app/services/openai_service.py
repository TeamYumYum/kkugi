"""Single OpenAI boundary for the explicitly authorized offline S4 evaluation."""
import json
import math
from dataclasses import dataclass
from decimal import Decimal

import httpx

from .rag_evidence import Evidence, text_hash
from .rag_output import parse_output
from .rag_prompt import SYSTEM, build_prompt

MODEL = "gpt-5.4-mini-2026-03-17"
INPUT_LIMIT = 6000
OUTPUT_LIMIT = 800
RESERVATION = Decimal("0.3036")


class OpenAIError(ValueError):
    """Stable local error code; never contains provider text or credentials."""


def encode(value):
    return json.dumps(value, ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode()


@dataclass(frozen=True)
class Request:
    prompt: str

    @property
    def common(self):
        return dict(model=MODEL, instructions=SYSTEM, input=self.prompt, reasoning={"effort": "none"})

    @property
    def payload(self):
        return dict(**self.common, max_output_tokens=OUTPUT_LIMIT, store=False, service_tier="default")

    @property
    def fingerprint(self):
        return text_hash(encode(self.common).decode())


def prepare(question, evidence):
    evidence = tuple(evidence)
    if (any(not isinstance(e, Evidence) or not e.text.strip() or len(e.text) > 180 or
            type(e.score) not in (int, float) or not math.isfinite(e.score) for e in evidence) or
            len({e.id for e in evidence}) != len(evidence)):
        raise OpenAIError("invalid_evidence")
    request = Request(build_prompt(question, evidence, MODEL))
    if len(encode(request.payload)) > 12000:
        raise OpenAIError("request_byte_limit")
    return request


class Client:
    """No default live mode, retries, redirects, alternate host, or environment proxy."""

    def __init__(self, settings, *, transport=None, authorized=False):
        if settings.openai_model != MODEL or not settings.openai_api_key:
            raise OpenAIError("openai_configuration_required")
        if not isinstance(transport, httpx.MockTransport) and not authorized:
            raise OpenAIError("live_not_authorized")
        self._key = settings.openai_api_key
        self._transport = transport

    async def _post(self, path, payload):
        if len(encode(payload)) > 12000:
            raise OpenAIError("request_byte_limit")
        try:
            async with httpx.AsyncClient(base_url="https://api.openai.com", timeout=30,
                    transport=self._transport, follow_redirects=False, trust_env=False) as client:
                response = await client.post(path, content=encode(payload), headers={
                    "Authorization": "Bearer " + self._key, "Content-Type": "application/json"})
                if response.status_code != 200:
                    raise OpenAIError("provider_http_error")
                if len(response.content) > 200000:
                    raise OpenAIError("provider_response_limit")
                value = response.json()
                if not isinstance(value, dict):
                    raise OpenAIError("invalid_provider_body")
                return value
        except OpenAIError:
            raise
        except Exception:
            raise OpenAIError("provider_request_failed") from None

    async def count(self, request):
        value = await self._post("/v1/responses/input_tokens", request.common)
        count = value.get("input_tokens")
        if value.get("object") != "response.input_tokens" or type(count) is not int or not 0 <= count <= INPUT_LIMIT:
            raise OpenAIError("invalid_input_token_count")
        return count

    async def create(self, request):
        return await self._post("/v1/responses", request.payload)


def usage(body):
    if body.get("model") != MODEL or body.get("service_tier") != "default":
        raise OpenAIError("provider_model_or_tier_mismatch")
    u = body.get("usage")
    if not isinstance(u, dict):
        raise OpenAIError("missing_usage")
    i, o, total = (u.get(k) for k in ("input_tokens", "output_tokens", "total_tokens"))
    if any(type(n) is not int or n < 0 for n in (i, o, total)) or total != i + o or i > 400000 or o > OUTPUT_LIMIT:
        raise OpenAIError("invalid_usage")
    input_details, output_details = u.get("input_tokens_details", {}), u.get("output_tokens_details", {})
    if not isinstance(input_details, dict) or not isinstance(output_details, dict):
        raise OpenAIError("invalid_usage_details")
    cached = input_details.get("cached_tokens", 0)
    reasoning = output_details.get("reasoning_tokens", 0)
    if type(cached) is not int or not 0 <= cached <= i or type(reasoning) is not int or reasoning != 0:
        raise OpenAIError("unexpected_usage_category")
    # The reservation is reconciled conservatively without assuming a cache discount.
    cost = (Decimal(i) * Decimal("0.75") + Decimal(o) * Decimal("4.5")) / 1000000
    return dict(input_tokens=i, output_tokens=o, cached_tokens=cached, cost_upper_usd=str(cost))


def decode_result(body, evidence):
    if body.get("status") != "completed" or body.get("error") or body.get("incomplete_details"):
        raise OpenAIError("incomplete_generation")
    output = body.get("output")
    if not isinstance(output, list) or not output:
        raise OpenAIError("invalid_generation_output")
    text = []
    for item in output:
        if (not isinstance(item, dict) or item.get("type") != "message" or
                item.get("role") != "assistant" or item.get("status") != "completed" or
                not isinstance(item.get("content"), list)):
            raise OpenAIError("unexpected_output_item")
        for block in item["content"]:
            if not isinstance(block, dict) or block.get("type") != "output_text" or block.get("annotations"):
                raise OpenAIError("unexpected_output_block")
            if not isinstance(block.get("text"), str):
                raise OpenAIError("invalid_generation_output")
            text.append(block["text"])
    try:
        return parse_output("".join(text), evidence)
    except (ValueError, TypeError, KeyError, RecursionError):
        raise OpenAIError("invalid_generation_output") from None
