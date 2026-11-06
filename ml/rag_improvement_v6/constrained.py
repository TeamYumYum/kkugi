"""State-dependent structured outputs; original JSON remains immutable."""
import copy
import json
import re
from dataclasses import dataclass, replace

from ai.app.services.openai_service import encode, OpenAIError
from ai.app.services.rag_output import _object
from ml.rag_improvement_v5.constrained import ConstrainedRequest as PreviousRequest
from ml.rag_improvement_v5.constrained import request_for as previous_request

OLD_FORMAT = '응답은 다음 필드만 가진 JSON 객체다: status, claims, clarification.'
NEW_FORMAT = '''응답은 result 필드만 가진 JSON 객체다.
result는 status, claims, clarification만 가진다.
이하 status, claims, clarification은 모두 result 내부의 필드를 뜻한다.
상태는 질문·지원 범위·근거의 충분성으로 정한다. 형식을 맞추려고 상태를 바꾸지 않는다.'''


def format_instructions(instructions):
    if instructions.count(OLD_FORMAT) != 1:
        raise ValueError('format_block_changed')
    return instructions.replace(OLD_FORMAT, NEW_FORMAT)


def schema_for(ids):
    if (not ids or len(ids) > 5 or any(not isinstance(i,str) or not i for i in ids)
            or len(set(ids)) != len(ids)):
        raise ValueError('invalid_allowed_ids')
    claim=dict(type='object', properties=dict(text=dict(type='string'),
        citation_ids=dict(type='array',minItems=1,maxItems=5,
            items=dict(type='string',enum=list(ids)))),
        required=['text','citation_ids'],additionalProperties=False)
    branches=[]
    for status in ('answered','insufficient_evidence','out_of_scope'):
        claims=dict(type='array',items=copy.deepcopy(claim),maxItems=5 if status=='answered' else 0)
        if status=='answered':claims['minItems']=1
        clarification=dict(type='string',enum=['']) if status=='answered' else dict(type='string',pattern=r'\S')
        branches.append(dict(type='object',properties=dict(status=dict(type='string',enum=[status]),
            claims=claims,clarification=clarification),required=['status','claims','clarification'],
            additionalProperties=False))
    return dict(type='object',properties=dict(result=dict(anyOf=branches)),required=['result'],additionalProperties=False)


def validate_subset(value, schema):
    """Validate only this generated schema's subset, not arbitrary JSON Schema."""
    if 'anyOf' in schema:
        for branch in schema['anyOf']:
            try:
                validate_subset(value,branch)
                return
            except ValueError:
                pass
        raise ValueError('state_branch_mismatch')
    kind=schema['type']
    if kind=='object':
        if (not isinstance(value,dict) or not set(schema['required']) <= set(value)
                or not set(value) <= set(schema['properties'])):
            raise ValueError('invalid_object_fields')
        for k,v in value.items():validate_subset(v,schema['properties'][k])
    elif kind=='array':
        if not isinstance(value,list) or not schema.get('minItems',0) <= len(value) <= schema.get('maxItems',len(value)):
            raise ValueError('invalid_array_size')
        for v in value:validate_subset(v,schema['items'])
    elif kind=='string':
        if not isinstance(value,str):raise ValueError('invalid_string_type')
        if 'enum' in schema and value not in schema['enum']:raise ValueError('invalid_enum')
        if 'pattern' in schema and re.search(schema['pattern'],value) is None:raise ValueError('invalid_string_pattern')
    else:
        raise ValueError('unsupported_local_schema_type')


@dataclass(frozen=True)
class ConstrainedRequest(PreviousRequest):
    @property
    def common(self):
        return {**super().common,'text':dict(format=dict(type='json_schema',name='rag_answer_v6',
            strict=True,schema=schema_for(self.wire_ids)))}


def request_for(question,evidence,instructions,representation,mode):
    # Reuse frozen ID serialization while replacing the contradictory root format.
    base=previous_request(question,evidence,format_instructions(instructions),representation,mode)
    if base is None:return None
    request=ConstrainedRequest(base.prompt,base.instructions,base.mode,base.original_ids)
    if len(encode(request.payload)) > 12000:raise ValueError('request_byte_limit')
    return request


def decode(body,evidence,request,binding):
    evidence=tuple(evidence)
    if (request is None or request.binding != binding or tuple(e.id for e in evidence) != request.original_ids):
        raise ValueError('request_mapping_changed')
    if body.get('status') != 'completed' or body.get('error') or body.get('incomplete_details'):
        raise OpenAIError('incomplete_generation')
    output=body.get('output')
    if not isinstance(output,list) or not output:raise OpenAIError('invalid_generation_output')
    raw_text=[]
    for item in output:
        if (not isinstance(item,dict) or item.get('type') != 'message' or
                item.get('role') != 'assistant' or item.get('status') != 'completed' or
                not isinstance(item.get('content'),list)):
            raise OpenAIError('unexpected_output_item')
        for block in item['content']:
            if not isinstance(block,dict) or block.get('type') != 'output_text' or block.get('annotations'):
                raise OpenAIError('unexpected_output_block')
            if not isinstance(block.get('text'),str):raise OpenAIError('invalid_generation_output')
            raw_text.append(block['text'])
    raw=''.join(raw_text)
    if len(raw.encode()) > 20000:raise ValueError('response_limit')
    value=json.loads(raw,object_pairs_hook=_object)
    validate_subset(value,schema_for(request.wire_ids))
    inner=value['result']
    from ai.app.services.rag_output import parse_output
    wire_evidence=tuple(replace(e,id=i) for e,i in zip(evidence,request.wire_ids))
    parsed=parse_output(json.dumps(inner,ensure_ascii=False),wire_evidence)
    canonical=dict(status=parsed.status,claims=[dict(text=c['text'],
        citation_ids=[request.mapping[i] for i in c['citation_ids']]) for c in parsed.claims],
        clarification=parsed.clarification)
    return parse_output(json.dumps(canonical,ensure_ascii=False),evidence),canonical,inner
