import copy
from dataclasses import dataclass
from ai.app.services.openai_service import OpenAIError
from ml.rag_improvement_v17.adapter import Client, MODEL, RESERVATION, ModelRequest
from ml.rag_improvement_v17.adapter import request_for as previous_request, usage as previous_usage
from ml.rag_improvement_v15.adapter import decode

@dataclass(frozen=True)
class ReasoningRequest(ModelRequest):
    @property
    def common(self):
        return {**super().common, 'reasoning': {'effort': 'low'}}

def request_for(question, evidence, condition):
    base = previous_request(question, evidence, condition)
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
    u['output_tokens_details']['reasoning_tokens'] = 0
    result = previous_usage(accounting)
    result.update(reasoning_tokens=count, visible_output_tokens=total-count)
    return result
