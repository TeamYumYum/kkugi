"""Embed every question, generate once, release verified claims incrementally."""
import asyncio
from contextlib import aclosing
import hashlib
import json
import re

from app.server_config import load_settings
from app.services import claude_service
from app.services.rag_output import _object
from ..errors import ChatFailure
from .embedding import get_embedding_index
from .integrity import pipeline_version
from .response import SCHEMA, SYSTEM, guidance, finish, question_parts
from .verification import MODEL, MEASURE, UNIT
from fractions import Fraction
from decimal import Decimal, localcontext

PREFIX = re.compile(r'^\s*\{\s*"status"\s*:\s*"answered"\s*,\s*"claims"\s*:\s*\[')
DECODER = json.JSONDecoder(object_pairs_hook=_object)
MOCK = dict(status='insufficient_evidence', claims=[], calculation=None,
            clarification=[dict(field='evidence',context_ids=[],start='',end='')])


def complete_claims(raw):
    prefix = PREFIX.match(raw)
    if not prefix:
        return
    pos = prefix.end()
    while True:
        pos += len(raw[pos:]) - len(raw[pos:].lstrip())
        if raw[pos:pos+1] != '{':
            return
        try:
            obj, pos = DECODER.raw_decode(raw, pos)
        except json.JSONDecodeError:
            return
        yield obj
        tail = raw[pos:].lstrip()
        if not tail.startswith(','):
            return
        pos = len(raw) - len(tail) + 1


def normalized_quantity(match):
    value=Fraction(match[1].replace(',',''))*UNIT[match[2].lower()][1]
    with localcontext() as context:
        context.prec=max(28,len(match[1])+10)
        exact=format(Decimal(value.numerator)/Decimal(value.denominator),'f')
    return dict(quote=match.group(0),value=exact,unit=UNIT[match[2].lower()][0])


def request(question, hits):
    passages = [{'id': i+1, 'source': c['title'], 'quote': c['text']} for i,c in enumerate(hits)]
    return dict(model=MODEL, reasoning_effort='none', max_completion_tokens=650,
                messages=[{'role':'system', 'content':SYSTEM}, {'role':'user', 'content':
                    json.dumps(dict(question=question, passages=passages, question_segments=[dict(id=i,text=text)
                        for i,text in enumerate(question_parts(question),1)], normalized_quantities=[
                        normalized_quantity(n) for n in MEASURE.finditer(question)]), ensure_ascii=False)}],
                response_format={'type':'json_schema', 'json_schema':
                    {'name':'rag_answer', 'strict':True, 'schema':SCHEMA}},
                stream=True, stream_options={'include_usage':True})


class MockIndex:
    version = 'mock-e5'

    def retrieve(self, question):
        # Deliberately no semantic simulation, weights, or question rules.
        return []


async def answer(question):
    version = pipeline_version()
    mock = load_settings().claude_mock
    index = MockIndex() if mock else await asyncio.to_thread(get_embedding_index)
    hits = await asyncio.to_thread(index.retrieve, question)
    payload = request(question, hits)
    source = await claude_service.call_claude('', verified_chat_request=payload, chat_mock=MOCK)
    seq = 0
    raw = ''
    emitted = []
    try:
        async with aclosing(source):
            async for delta in source:
                if not isinstance(delta, str):
                    raise ValueError('delta type')
                raw += delta
                if len(raw.encode()) > 20000:
                    raise ValueError('response size')
                for i, claim in enumerate(complete_claims(raw), 1):
                    if i <= seq:
                        continue
                    if i > 5:
                        raise ValueError('claim limit')
                    frame = guidance(claim, hits)
                    emitted.append(claim)
                    seq = i
                    yield 'claim', dict(seq=i, **frame)
        root = json.loads(raw, object_pairs_hook=_object)
        if (root.get('status')=='answered' and root.get('claims') != emitted or
                root.get('status')!='answered' and emitted):
            raise ValueError('inconsistent streamed claims')
        status, clarification, frame = finish(question, root, hits, seq)
        if frame:
            seq += 1
            yield 'claim', dict(seq=seq, **frame)
    except (ValueError, KeyError, TypeError, AttributeError, ZeroDivisionError, SyntaxError,
            RecursionError, OverflowError):
        raise ChatFailure('ANSWER_VALIDATION_FAILED') from None
    version += '-' + index.version + '-' + hashlib.sha256(
        json.dumps(payload['response_format'], sort_keys=True).encode()+SYSTEM.encode()).hexdigest()[:12]
    if mock:
        clarification = '[mock] ' + clarification
    yield 'done', dict(status=status, claimCount=seq, clarification=clarification, pipelineVersion=version)
