"""Synthetic transport and evidence fixtures; never call a live provider."""
import json

from app.rag_chat.direct.verification import MODEL

HITS = [dict(id=str(i), doc_id='D21', title='실제 섭취량', source_url='https://example.org/source',
             version='v1', start=0, text='표시된 양과 실제 섭취량은 다를 수 있다.') for i in range(5)]
QUESTION = '간식 전체를 실제 먹은 양을 직접 실측하니 30g이다. 전체 실제 섭취량은?'
OBJ = dict(target='전체', basis=['직접 실측 30g'], missing=[], status='answered',
           expression='30', unit='g', need='', refs=[1])


def root(*, status='answered', claims=None, calculation=None, clarification=''):
    if clarification=='': clarification=[]
    elif isinstance(clarification,str) and clarification in {'label','serving','mass','amount','time','tare','counter','conflict','evidence','scope'}:
        clarification=[clarification]
    if isinstance(clarification,list):
        clarification=[dict(field=v,context_ids=[],start='',end='') if isinstance(v,str) else v for v in clarification]
    return dict(status=status, claims=claims or [], calculation=calculation, clarification=clarification)


def chunk(text=None, reason=None, **extra):
    delta = {} if text is None else {'content':text}
    return dict(id='test-completion', object='chat.completion.chunk', model=MODEL,
                choices=[dict(index=0, delta=delta, finish_reason=reason)], **extra)


def packet(obj):
    return ('data: '+(obj if isinstance(obj, str) else json.dumps(obj, ensure_ascii=False))+'\n\n').encode()


def completion(obj=None):
    raw = json.dumps(root(calculation=OBJ) if obj is None else obj, ensure_ascii=False)
    return packet(chunk(raw))+packet(chunk(reason='stop'))+packet('[DONE]')


async def consume(awaitable):
    source = await awaitable
    return [delta async for delta in source]
