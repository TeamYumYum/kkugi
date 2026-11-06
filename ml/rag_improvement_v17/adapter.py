from dataclasses import dataclass
from decimal import Decimal
import httpx

from ai.app.services.openai_service import Client as OriginalClient, OpenAIError
from ml.rag_improvement_v6.constrained import ConstrainedRequest, decode
from ml.rag_improvement_v14.prompt import request_for as original_request

MODEL = 'gpt-5.4-2026-03-05'
# Covers the validated request's 6000 input and 800 output at standard prices.
RESERVATION = Decimal('0.027')

@dataclass(frozen=True)
class ModelRequest(ConstrainedRequest):
    @property
    def common(self):
        return {**super().common, 'model': MODEL}

def request_for(question, evidence, condition):
    if condition != 'B':
        raise ValueError('only_frozen_B_prompt')
    base = original_request(question, evidence, condition)
    if base is None:
        return None
    return ModelRequest(base.prompt, base.instructions, base.mode, base.original_ids)

class Client(OriginalClient):
    def __init__(self, settings, *, transport=None, authorized=False):
        if not settings.openai_api_key:
            raise OpenAIError('openai_configuration_required')
        if not isinstance(transport, httpx.MockTransport) and not authorized:
            raise OpenAIError('live_not_authorized')
        self._key = settings.openai_api_key
        self._transport = transport

    async def count(self, request):
        if request.common['model'] != MODEL:
            raise OpenAIError('unexpected_request_model')
        return await super().count(request)

    async def create(self, request):
        if request.payload['model'] != MODEL:
            raise OpenAIError('unexpected_request_model')
        return await super().create(request)

def usage(body):
    if body.get('model') != MODEL or body.get('service_tier') != 'default':
        raise OpenAIError('provider_model_or_tier_mismatch')
    u = body.get('usage')
    if not isinstance(u, dict):
        raise OpenAIError('missing_usage')
    i, o, total = (u.get(k) for k in ('input_tokens', 'output_tokens', 'total_tokens'))
    if any(type(n) is not int or n < 0 for n in (i, o, total)) or i+o != total or i > 6000 or o > 800:
        raise OpenAIError('invalid_usage')
    ins, outs = u.get('input_tokens_details', {}), u.get('output_tokens_details', {})
    if not isinstance(ins, dict) or not isinstance(outs, dict):
        raise OpenAIError('invalid_usage_details')
    cached, reasoning = ins.get('cached_tokens', 0), outs.get('reasoning_tokens', 0)
    if type(cached) is not int or not 0 <= cached <= i or type(reasoning) is not int or reasoning != 0:
        raise OpenAIError('unexpected_usage_category')
    cost = (Decimal(i)*Decimal('2.5')+Decimal(o)*15)/1000000
    return dict(input_tokens=i, output_tokens=o, cached_tokens=cached, reasoning_tokens=reasoning, cost_upper_usd=str(cost))
