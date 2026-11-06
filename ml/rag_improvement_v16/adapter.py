import json
from dataclasses import replace
from ml.rag_improvement_v15.adapter import request_for as previous_request
from ml.rag_improvement_v15.adapter import decode, usage

def request_for(question, evidence, condition):
    request = previous_request(question, evidence, condition)
    if request is None:
        return None
    data = json.loads(request.prompt)
    data['evidence'] = []
    return replace(request, prompt=json.dumps(data, ensure_ascii=False))
