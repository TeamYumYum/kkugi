import copy
import json
import re
from functools import lru_cache
from pathlib import Path

from app.services.openai_service import MODEL, encode

@lru_cache(maxsize=1)
def instructions():
    return Path(__file__).with_name('instructions.txt').read_text(encoding='utf8')

ABBREVIATIONS = re.compile(r'(?:\b(?:[A-Za-z]\.){2,}|\b(?:Mr|Mrs|Ms|Dr|Prof|Sr|Jr|vs|etc|e\.g|i\.e)\.)$', re.I)
END = re.compile(r'''[.!?]+[”’"'」』)]*(?=\s|$)''')


def split_segments(text):
    ends = [m.end() for m in END.finditer(text)
            if not (m.group().startswith('.') and ABBREVIATIONS.search(text[:m.start()+1]))]
    if not ends or ends[-1] != len(text):
        ends.append(len(text))
    result, left = [], 0
    for right in ends:
        if right > left:
            result.append(dict(start=left, end=right, text=text[left:right]))
        left = right
    validate_segments(text, result)
    return result


def validate_segments(original, segments):
    if not segments:
        raise ValueError('empty_segments')
    left = 0
    for s in segments:
        if (set(s) != {'start','end','text'} or type(s['start']) is not int or type(s['end']) is not int or
                s['start'] != left or not left < s['end'] <= len(original) or
                s['text'] != original[left:s['end']]):
            raise ValueError('invalid_segments')
        left = s['end']
    if left != len(original) or ''.join(s['text'] for s in segments).encode() != original.encode():
        raise ValueError('lossy_segments')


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



def request_for(question, evidence, condition):
    if condition != 'B':
        raise ValueError('unsupported prompt version')
    entries = [dict(id=e.id, segments=split_segments(e.text)) for e in evidence]
    schema = schema_for([e.id for e in evidence])
    payload = dict(model=MODEL, instructions=instructions(),
                   input=json.dumps(dict(question=question, evidence=entries), ensure_ascii=False),
                   reasoning=dict(effort='none'),
                   text=dict(format=dict(type='json_schema', name='rag_answer_v6', strict=True, schema=schema)),
                   max_output_tokens=800, store=False, service_tier='default')
    if len(encode(payload)) > 12000:
        raise ValueError('request_byte_limit')
    return payload
