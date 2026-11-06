"""Preserve original provider output; account for reasoning tokens explicitly."""
import copy
from dataclasses import dataclass

from ai.app.services.openai_service import OpenAIError, usage as original_usage
from ml.rag_improvement_v6.constrained import ConstrainedRequest, decode as original_decode
from ml.rag_improvement_v14.prompt import request_for as original_request

@dataclass(frozen=True)
class ReasoningRequest(ConstrainedRequest):
    @property
    def common(self):
        return {**super().common, 'reasoning': {'effort': 'low'}}

def request_for(question, evidence, condition):
    if condition != 'B':
        raise ValueError('only_frozen_B_prompt')
    base = original_request(question, evidence, condition)
    if base is None:
        return None
    return ReasoningRequest(base.prompt, base.instructions, base.mode, base.original_ids)

def usage(body):
    accounting = copy.deepcopy(body)
    u = accounting.get('usage')
    if not isinstance(u, dict) or not isinstance(u.get('output_tokens_details'), dict):
        raise OpenAIError('missing_reasoning_usage')
    count = u['output_tokens_details'].get('reasoning_tokens')
    total = u.get('output_tokens')
    if type(count) is not int or type(total) is not int or not 0 <= count <= total:
        raise OpenAIError('invalid_reasoning_usage')
    # The shared validator only accepts none. Zero this category in a private
    # accounting view, while retaining TOTAL output (including reasoning) for cost.
    u['output_tokens_details']['reasoning_tokens'] = 0
    result = original_usage(accounting)
    return dict(**result, reasoning_tokens=count, visible_output_tokens=total-count)

def decode(body, evidence, request, binding):
    value = copy.deepcopy(body)
    output = value.get('output')
    if not isinstance(output, list):
        raise OpenAIError('invalid_generation_output')
    messages = []
    for item in output:
        if not isinstance(item, dict):
            raise OpenAIError('unexpected_output_item')
        if item.get('type') == 'reasoning':
            if not isinstance(item.get('summary'), list) or not isinstance(item.get('id'), str):
                raise OpenAIError('invalid_reasoning_output')
            if not set(item) <= {'id', 'type', 'summary', 'status', 'encrypted_content', 'content'}:
                raise OpenAIError('unexpected_reasoning_fields')
        else:
            messages.append(item)
    value['output'] = messages
    return original_decode(value, evidence, request, binding)
