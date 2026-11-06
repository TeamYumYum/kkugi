"""Lossless sentence boundaries from the pinned SO detector; never pack sentences."""
import json
import re

from ai.app.services.openai_service import encode, prepare
from ml.rag_improvement.policy import ConditionRequest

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


def request_for(question, evidence, instructions, representation):
    evidence = tuple(evidence)
    original = prepare(question, evidence)
    if representation not in ('E0','E1'):
        raise ValueError('invalid_representation')
    prompt = original.prompt
    if representation == 'E1':
        value = json.loads(prompt)
        value['evidence'] = [dict(id=e.id, segments=split_segments(e.text)) for e in evidence]
        prompt = json.dumps(value, ensure_ascii=False)
    request = ConditionRequest(prompt, instructions)
    if len(encode(request.payload)) > 12000:
        raise ValueError('request_byte_limit')
    return request
