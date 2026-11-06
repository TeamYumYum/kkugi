"""Bound planning and original state-branch generation; never repair model output."""
import copy
import json
import re
from dataclasses import dataclass

from ai.app.services.openai_service import OpenAIError, encode
from ai.app.services.rag_evidence import digest
from ai.app.services.rag_output import _object
from ml.rag_improvement_v4.representation import request_for as evidence_request
from ml.rag_improvement_v6 import constrained as previous

STATUSES = ('answered', 'insufficient_evidence', 'out_of_scope')
REQUEST_LIMIT = 40
RESULT_LIMIT = 100
MISSING_LIMIT = 45
MISSING_COUNT = 3


def plan_schema(ids):
    previous.schema_for(ids)  # Reuse the existing actual-ID validation.
    branches = []
    for status in STATUSES:
        fields = dict(
            status=dict(type='string', enum=[status]),
            task_kind=dict(type='string', enum=['scope'] if status == 'out_of_scope' else
                           ['concept', 'calculation', 'comparison']),
            requested_result=dict(type='string', minLength=1, maxLength=REQUEST_LIMIT),
            completed_result=(dict(type='string', minLength=1, maxLength=RESULT_LIMIT)
                              if status == 'answered' else dict(type='string', enum=[''])),
            missing_inputs=dict(type='array', minItems=1 if status == 'insufficient_evidence' else 0,
                maxItems=MISSING_COUNT if status == 'insufficient_evidence' else 0,
                items=dict(type='string', minLength=1, maxLength=MISSING_LIMIT)),
            relation=dict(type='string', enum=['all_required']),
            support_ids=dict(type='array', minItems=1 if status == 'answered' else 0,
                maxItems=5 if status == 'answered' else 0,
                items=dict(type='string', enum=list(ids))))
        branches.append(dict(type='object', properties=fields, required=list(fields), additionalProperties=False))
    return dict(type='object', properties=dict(plan=dict(anyOf=branches)), required=['plan'], additionalProperties=False)


def validate_plan(plan, ids):
    previous.validate_subset(dict(plan=plan), plan_schema(ids))
    fields = [('requested_result', REQUEST_LIMIT), ('completed_result', RESULT_LIMIT)]
    for name, limit in fields:
        value = plan[name]
        if len(value) > limit or (value and (not value.isprintable() or not value.strip())):
            raise ValueError('invalid_plan_text')
    for value in plan['missing_inputs']:
        if not value.strip() or not value.isprintable() or len(value) > MISSING_LIMIT:
            raise ValueError('invalid_plan_text')
    if not plan['requested_result'].strip() or (plan['status'] == 'answered' and not plan['completed_result'].strip()):
        raise ValueError('invalid_plan_text')
    if len(set(plan['support_ids'])) != len(plan['support_ids']):
        raise ValueError('duplicate_plan_support')


def _raw(body):
    if body.get('status') != 'completed' or body.get('error') or body.get('incomplete_details'):
        raise OpenAIError('incomplete_generation')
    output = body.get('output')
    if not isinstance(output, list) or not output:
        raise OpenAIError('invalid_generation_output')
    parts = []
    for item in output:
        if (not isinstance(item, dict) or item.get('type') != 'message' or
                item.get('role') != 'assistant' or item.get('status') != 'completed' or
                not isinstance(item.get('content'), list)):
            raise OpenAIError('unexpected_output_item')
        for block in item['content']:
            if (not isinstance(block, dict) or block.get('type') != 'output_text' or
                    block.get('annotations') or not isinstance(block.get('text'), str)):
                raise OpenAIError('unexpected_output_block')
            parts.append(block['text'])
    raw = ''.join(parts)
    if len(raw.encode()) > 20000:
        raise ValueError('response_limit')
    return json.loads(raw, object_pairs_hook=_object)


def _bound(request, evidence, binding):
    if (request is None or request.binding != binding or
            tuple(e.id for e in evidence) != request.original_ids):
        raise ValueError('request_mapping_changed')


@dataclass(frozen=True)
class PlannerRequest(previous.ConstrainedRequest):
    @property
    def common(self):
        return {**super().common, 'text':dict(format=dict(type='json_schema', name='rag_plan_v10',
            strict=True, schema=plan_schema(self.wire_ids)))}


def planner_for(question, evidence, instructions):
    evidence = tuple(evidence)
    if not evidence:
        return None
    base = evidence_request(question, evidence, instructions, 'E1')
    request = PlannerRequest(base.prompt, instructions, 'O', tuple(e.id for e in evidence))
    if len(encode(request.payload)) > 12000:
        raise ValueError('request_byte_limit')
    return request


def decode_plan(body, evidence, request, binding):
    evidence = tuple(evidence)
    _bound(request, evidence, binding)
    value = _raw(body)
    previous.validate_subset(value, request.common['text']['format']['schema'])
    validate_plan(value['plan'], request.wire_ids)
    return value['plan']


@dataclass(frozen=True)
class FinalRequest(previous.ConstrainedRequest):
    plan_json: str
    planner_binding_json: str

    @property
    def selected_status(self):
        return json.loads(self.plan_json)['status']

    @property
    def common(self):
        value = super().common
        schema = copy.deepcopy(value['text']['format']['schema'])
        schema['properties']['result']['anyOf'] = [branch for branch in schema['properties']['result']['anyOf']
            if branch['properties']['status']['enum'] == [self.selected_status]]
        value['text']['format']['schema'] = schema
        return value

    @property
    def binding(self):
        planner = json.loads(self.planner_binding_json)
        return dict(**super().binding, plan_sha256=digest(json.loads(self.plan_json)),
            planner_binding_sha256=digest(planner), planner_payload_sha256=planner['payload_sha256'],
            planner_schema_sha256=planner['schema_sha256'],
            planner_raw_response_sha256=planner.get('raw_response_sha256'))


def final_for(question, evidence, old_instructions, suffix, plan, planner_binding):
    evidence = tuple(evidence)
    if not evidence:
        return None
    ids = tuple(e.id for e in evidence)
    validate_plan(plan, ids)
    expected = PlannerRequest('', '', 'O', ids).binding
    extra = {'raw_response_sha256', 'normalized_plan_sha256'}
    if (set(planner_binding) not in (set(expected), set(expected) | extra) or
            any(planner_binding[k] != v for k,v in expected.items() if k != 'payload_sha256') or
            not isinstance(planner_binding['payload_sha256'], str) or
            not re.fullmatch(r'[a-f0-9]{64}', planner_binding['payload_sha256'])):
        raise ValueError('invalid_planner_binding')
    if extra <= set(planner_binding):
        raw_hash = planner_binding['raw_response_sha256']
        if (not isinstance(raw_hash, str) or not re.fullmatch(r'[a-f0-9]{64}', raw_hash) or
                planner_binding['normalized_plan_sha256'] != digest(plan)):
            raise ValueError('invalid_planner_binding')
    base = previous.request_for(question, evidence, old_instructions, 'E1', 'O')
    plan_json = json.dumps(plan, ensure_ascii=False, sort_keys=True, separators=(',', ':'))
    binding_json = json.dumps(planner_binding, sort_keys=True, separators=(',', ':'))
    request = FinalRequest(base.prompt, base.instructions+'\n\n'+suffix+'\n'+plan_json,
                           'O', ids, plan_json, binding_json)
    if len(encode(request.payload)) > 12000:
        raise ValueError('request_byte_limit')
    return request


def decode_final(body, evidence, request, binding):
    evidence = tuple(evidence)
    _bound(request, evidence, binding)
    previous.validate_subset(_raw(body), request.common['text']['format']['schema'])
    result, canonical, inner = previous.decode(body, evidence, request, binding)
    if result.status != request.selected_status:
        raise ValueError('selected_status_changed')
    return result, canonical, inner


def maximum_plans(ids):
    """Backslashes reach four bytes per character after the two JSON encodings."""
    plans = []
    for status in STATUSES:
        plan = dict(status=status, task_kind='scope' if status == 'out_of_scope' else 'calculation',
            requested_result='\\'*REQUEST_LIMIT, completed_result='\\'*RESULT_LIMIT if status == 'answered' else '',
            missing_inputs=['\\'*MISSING_LIMIT for _ in range(MISSING_COUNT)] if status == 'insufficient_evidence' else [],
            relation='all_required', support_ids=list(ids) if status == 'answered' else [])
        validate_plan(plan, ids)
        plans.append(plan)
    return plans
