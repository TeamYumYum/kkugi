"""Release claims at their closing brace, and commit the answer only at verified EOF."""
from contextlib import aclosing
import json
import re

from app.services import claude_service
from app.services.rag_output import GenerationResult, parse_output, _object
from .cited_guidance import GUIDANCE
from .errors import ChatFailure
from .proof import citation, invalid, mock_answer, objective, prove
from .retrieval import get_index
from app.server_config import load_settings

PREFIX = re.compile(r'^\s*\{\s*"result"\s*:\s*\{\s*"status"\s*:\s*"answered"\s*,\s*"claims"\s*:\s*\[')
DECODER = json.JSONDecoder(object_pairs_hook=_object)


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


def local_claim(claim, evidence, index):
    sources = {e.id:e for e in evidence}
    statement = next((s for g in GUIDANCE for s in (*g.required,*g.optional)
                      if s.answer == claim['text']), None)
    refs = []
    for eid in claim['citation_ids']:
        e = sources[eid]
        if e.id not in index.originals:
            raise invalid()
        passages = [p for p in statement.passages if p in e.text] if statement else []
        if statement and not passages:
            raise invalid()
        quote = e.text.strip()
        if passages:
            quote = e.text[min(e.text.index(p) for p in passages):
                           max(e.text.index(p)+len(p) for p in passages)]
        refs.append(citation(e,quote,index))
    return dict(text=claim['text'],citations=refs)


async def answer(question):
    index = get_index()
    try:
        kind, local, payload, support = index.route(question,index.retrieve(question))
    except ValueError as exc:
        if str(exc) == 'request_byte_limit':
            raise ChatFailure('INPUT_LIMIT_EXCEEDED') from None
        raise
    seq = 0
    intent = objective(question) if kind == 'model' else None
    if kind == 'model' and intent is None:
        if load_settings().s5_local_model_key:
            from .local.engine import answer as local_answer
            resolved = await local_answer(question,index,support)
            for claim in resolved['claims']:
                seq += 1
                yield 'claim',dict(seq=seq,**claim)
            yield 'done',dict(status=resolved['status'],claimCount=seq,
                clarification=resolved['clarification'],pipelineVersion=index.version)
            return
        # No reviewed proof rule can release an answer for this intent.
        result = GenerationResult('insufficient_evidence', clarification=
            '검토된 자료에서 질문에 맞는 근거를 확인할 수 없습니다. 궁금한 영양표 항목이나 비교할 내용을 알려 주세요.')
    elif kind != 'model':
        for claim in local.claims:
            seq += 1
            yield 'claim', dict(seq=seq, **local_claim(claim,support,index))
        result = local
    else:
        source = await claude_service.call_claude('',chat_payload=payload,chat_mock=mock_answer(intent,support))
        raw = ''
        topics = set()
        try:
            async with aclosing(source):
                async for delta in source:
                    raw += delta
                    if len(raw.encode()) > 20000:
                        raise invalid()
                    for i, claim in enumerate(complete_claims(raw),1):
                        if i <= seq:
                            continue
                        if i > 5:
                            raise invalid()
                        topic, frame = prove(claim,support,intent,index)
                        seq = i
                        topics.add(topic)
                        yield 'claim', dict(seq=i, **frame)
            root = json.loads(raw,object_pairs_hook=_object)
            if not isinstance(root,dict) or set(root) != {'result'}:
                raise invalid()
            result = parse_output(json.dumps(root['result'],ensure_ascii=False),support)
            if result.status == 'answered':
                if (not intent or not intent.required or len(result.claims)!=seq
                        or not set(intent.required).issubset(topics)):
                    raise invalid()
            elif (seq or result.status != 'insufficient_evidence' or
                    not intent.clarification or result.clarification != intent.clarification):
                raise invalid()
        except (ValueError,KeyError,TypeError,RecursionError):
            raise invalid() from None
    yield 'done',dict(status=result.status,claimCount=seq,clarification=result.clarification,
                      pipelineVersion=index.version)
