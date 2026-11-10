"""Async server adapter for the accepted local candidate; no experiment imports."""
from . import semantic, state, decisions, grounding
from ..errors import ChatFailure


async def answer(question, index, support):
    prior=dict(status='insufficient_evidence',claims=[],clarification='검토된 자료에서 질문에 맞는 근거를 확인할 수 없습니다.')
    try:
        result,trace=await semantic.answer(question,index,support,prior)
        resolved=grounding.resolve(question,index,support,result,trace)
        if resolved is None:
            result,trace=await state.complete(question,index,support,result,trace)
        else:
            result,trace=resolved
        result,trace=decisions.finalize(question,result,trace)
        if 'validation_error' in trace.get('checked',{}) and not trace.get('repair_valid'):
            raise ValueError('unrecovered validation failure')
        if result['status'] not in semantic.STATUS:
            raise ValueError('status')
        if bool(result['claims']) != (result['status']=='answered'):
            raise ValueError('claim status')
        if not result['claims'] and not result['clarification'].strip():
            raise ValueError('empty response')
        for claim in result['claims']:
            if not claim['citations']:
                raise ValueError('missing citations')
            for ref in claim['citations']:
                evidence=index.originals[ref['evidenceId']]
                if (ref['quote'] not in evidence.text or ref['version']!=evidence.version or
                        ref['sourceUrl']!=evidence.source_url):
                    raise ValueError('citation mismatch')
        return result
    except (ValueError,KeyError,TypeError,SyntaxError,ZeroDivisionError):
        raise ChatFailure('ANSWER_VALIDATION_FAILED') from None
