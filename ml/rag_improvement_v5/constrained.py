"""Request-scoped enums and exact alias normalization; never repair citations."""
import json
from dataclasses import dataclass, replace

from ai.app.services.openai_service import decode_result, encode
from ai.app.services.rag_evidence import digest
from ml.rag_improvement.policy import ConditionRequest
from ml.rag_improvement_v4.representation import request_for as original_request


def schema_for(ids):
    if not ids or len(ids) > 5 or len(set(ids)) != len(ids):
        raise ValueError('invalid_allowed_ids')
    claim = dict(type='object', properties=dict(text=dict(type='string'),
        citation_ids=dict(type='array', items=dict(type='string', enum=list(ids)))),
        required=['text', 'citation_ids'], additionalProperties=False)
    return dict(type='object', properties=dict(
        status=dict(type='string', enum=['answered','insufficient_evidence','out_of_scope']),
        claims=dict(type='array', items=claim), clarification=dict(type='string')),
        required=['status','claims','clarification'], additionalProperties=False)


@dataclass(frozen=True)
class ConstrainedRequest(ConditionRequest):
    mode: str
    original_ids: tuple

    @property
    def wire_ids(self):
        if self.mode not in ('O','A'):
            raise ValueError('invalid_id_method')
        return self.original_ids if self.mode == 'O' else tuple(f'E{i+1}' for i in range(len(self.original_ids)))

    @property
    def mapping(self):
        return dict(zip(self.wire_ids, self.original_ids))

    @property
    def common(self):
        return {**super().common, 'text':dict(format=dict(type='json_schema',
            name='rag_answer_v5', strict=True, schema=schema_for(self.wire_ids)))}

    @property
    def binding(self):
        return dict(payload_sha256=self.fingerprint, allowed_ids_sha256=digest(self.original_ids),
            schema_sha256=digest(self.common['text']['format']), mapping_sha256=digest(self.mapping),
            id_method=self.mode)


def request_for(question, evidence, instructions, representation, mode):
    evidence = tuple(evidence)
    base = original_request(question, evidence, instructions, representation)
    ids = tuple(e.id for e in evidence)
    # Empty evidence stays on the local pipeline route; never create an empty enum.
    if not ids:
        return None
    request = ConstrainedRequest(base.prompt, instructions, mode, ids)
    value = json.loads(base.prompt)
    for entry, expected, wire_id in zip(value['evidence'], ids, request.wire_ids):
        if entry['id'] != expected:
            raise ValueError('evidence_order_changed')
        entry['id'] = wire_id
    if mode == 'A':
        request = replace(request, prompt=json.dumps(value, ensure_ascii=False),
            instructions=instructions+'\n\n근거의 id는 이 요청에서만 사용하는 별칭이다. citation_ids에는 전달된 id만 그대로 쓴다.')
    if len(encode(request.payload)) > 12000:
        raise ValueError('request_byte_limit')
    return request


def decode(body, evidence, request, binding):
    evidence = tuple(evidence)
    if (request is None or request.binding != binding or
            tuple(e.id for e in evidence) != request.original_ids):
        raise ValueError('request_mapping_changed')
    wire_evidence = tuple(replace(e,id=i) for e,i in zip(evidence,request.wire_ids))
    # This enforces duplicate JSON keys, all fields, status, lengths and exact IDs
    # BEFORE normalization. Do not rebuild a permissive subset of the raw JSON.
    raw = decode_result(body, wire_evidence)
    canonical = dict(status=raw.status,
        claims=[dict(text=c['text'],citation_ids=[request.mapping[i] for i in c['citation_ids']]) for c in raw.claims],
        clarification=raw.clarification)
    from ai.app.services.rag_output import parse_output
    result = parse_output(json.dumps(canonical,ensure_ascii=False), evidence)
    return result, canonical
