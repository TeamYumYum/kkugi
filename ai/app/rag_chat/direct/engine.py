"""Embed the question, generate once through the shared gateway, verify, then emit."""
import asyncio
import hashlib
import json

from app.server_config import load_settings
from app.services import claude_service
from app.services.rag_output import _object
from ..errors import ChatFailure
from .embedding import get_embedding_index
from .verification import MODEL, SCHEMA, SYSTEM, render


def request(question, hits):
    passages = [{'id': i+1, 'source': c['title'], 'quote': c['text']} for i, c in enumerate(hits)]
    return dict(model=MODEL, reasoning_effort='none', max_completion_tokens=650,
                messages=[{'role': 'system', 'content': SYSTEM},
                          {'role': 'user', 'content': json.dumps(
                              dict(question=question, passages=passages), ensure_ascii=False)}],
                response_format={'type': 'json_schema', 'json_schema':
                                 {'name': 'rag_answer', 'strict': True, 'schema': SCHEMA}})


def validate(question, obj, hits):
    if not isinstance(obj, dict) or set(obj) != set(SCHEMA['required']):
        raise ValueError('response fields')
    if (any(not isinstance(obj[k], str) for k in ('target','status','expression','unit','need')) or
            any(not isinstance(obj[k], list) or any(not isinstance(v, str) for v in obj[k])
                for k in ('basis', 'missing')) or
            obj['status'] not in SCHEMA['properties']['status']['enum'] or
            not isinstance(obj['refs'], list) or len(obj['refs']) > 5 or
            any(type(i) is not int or not 1 <= i <= len(hits) for i in obj['refs'])):
        raise ValueError('response types')
    if obj['status'] == 'answered' and (obj['missing'] or obj['need'].strip() or not obj['refs']):
        raise ValueError('inconsistent answer')
    final = render(question, obj)
    if final['status'] == 'answered' and not final['refs']:
        raise ValueError('uncited answer')
    if not final['text'].strip() or len(final['text']) > 2000:
        raise ValueError('answer size')
    citations = []
    for i in dict.fromkeys(final['refs']):
        c = hits[i-1]
        citations.append(dict(evidenceId=c['id'], documentId=c['doc_id'], version=c['version'],
                              title=c['title'], sourceUrl=c['source_url'], quote=c['text']))
    return final, citations


async def answer(question, *, pipeline_version='e5-mock'):
    if load_settings().claude_mock:
        # Default development never loads model weights or calls a paid provider.
        yield 'done', dict(status='insufficient_evidence', claimCount=0,
            clarification='실제 측정한 섭취량과 요청한 시작·종료 구간을 알려 주세요.', pipelineVersion=pipeline_version)
        return
    # CPU inference runs off the event loop so cancellation/deadlines stay responsive.
    index = await asyncio.to_thread(get_embedding_index)
    hits = await asyncio.to_thread(index.retrieve, question)
    payload = request(question, hits)
    body = await claude_service.call_claude('', verified_chat_request=payload)
    try:
        obj = json.loads(body['choices'][0]['message']['content'], object_pairs_hook=_object)
        final, citations = validate(question, obj, hits)
    except (ValueError, KeyError, TypeError, ZeroDivisionError, SyntaxError, RecursionError, OverflowError):
        raise ChatFailure('ANSWER_VALIDATION_FAILED') from None
    version = pipeline_version + '-' + index.version + '-' + hashlib.sha256(json.dumps(payload['response_format'], sort_keys=True).encode()
                                                   + SYSTEM.encode()).hexdigest()[:12]
    answered = final['status'] == 'answered'
    if answered:
        yield 'claim', dict(seq=1, text=final['text'], citations=citations)
    yield 'done', dict(status=final['status'], claimCount=int(answered),
        clarification='' if answered else final['text'], pipelineVersion=version)
