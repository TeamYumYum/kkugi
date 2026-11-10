"""Internal verified-claim SSE endpoint. Delay HTTP 200 until a valid first event."""
import asyncio
from contextlib import aclosing
import json
import re
from uuid import UUID

from fastapi import APIRouter, Request, Response
from fastapi.responses import JSONResponse
from pydantic import ValidationError
from starlette.requests import ClientDisconnect

from app.schemas.chat import ChatQuestion, ChatError
from app.rag_chat import pipeline
from app.rag_chat.errors import ChatFailure, ERRORS

router = APIRouter(tags=['AI Chat'])


def unique(pairs):
    obj = {}
    for key, value in pairs:
        if key in obj:
            raise ChatFailure('INVALID_INPUT')
        obj[key] = value
    return obj


def accepts(value):
    choices = []
    for media in value.lower().split(','):
        name, *params = media.strip().split(';')
        if name.strip() in ('*/*','text/*','text/event-stream'):
            q = next((s.strip()[2:] for s in params if s.strip().startswith('q=')),'1')
            if not re.fullmatch(r'(?:0(?:\.\d{0,3})?|1(?:\.0{0,3})?)',q):
                continue
            choices.append((2-name.count('*') if name.strip() != 'text/*' else 1,float(q)))
    return bool(choices and max(choices)[1] > 0)


def frame(event, data):
    return ('event: '+event+'\ndata: '+json.dumps(data,ensure_ascii=False,separators=(',',':'))+'\n\n').encode()


class ChatStream(Response):
    media_type = 'text/event-stream'

    async def __call__(self, scope, receive, send):
        req = Request(scope,receive)
        started = asyncio.get_running_loop().time()
        deadline = started + 120
        lost = asyncio.Event()
        sent = 0
        committed = writing = False

        async def write_error(exc):
            if writing or lost.is_set():
                return
            if not committed:
                await JSONResponse({'code':exc.code,'message':exc.message},exc.status)(scope,receive,send)
            else:
                data = dict(messageId=mid,code=exc.code,message=exc.message,lastSeq=sent)
                await send(dict(type='http.response.body',body=frame('error',data),more_body=False))

        async def report(exc):
            # A stalled downstream cannot keep the producer alive while reporting a failure.
            remaining = deadline - asyncio.get_running_loop().time()
            try:
                # Generation has already been cancelled at the deadline. Allow a
                # bounded terminal-error flush so a writable client gets the JSON
                # body as well as the 504 headers; never wait on a stalled peer.
                async with asyncio.timeout(max(.05, remaining)):
                    if remaining <= 0:
                        await write_error(exc)
                        return
                    writer = asyncio.create_task(write_error(exc))
                    watcher = asyncio.create_task(disconnected())
                    try:
                        ready, _ = await asyncio.wait((writer, watcher), return_when=asyncio.FIRST_COMPLETED)
                        if writer in ready:
                            await writer
                    finally:
                        writer.cancel()
                        watcher.cancel()
                        await asyncio.gather(writer, watcher, return_exceptions=True)
            except (TimeoutError, OSError):
                return

        async def produce():
            nonlocal committed, writing, sent
            async with aclosing(pipeline.answer(question)) as stream:
                async for event, data in stream:
                    body = frame(event,dict(messageId=mid,**data))
                    if asyncio.get_running_loop().time() >= deadline:
                        raise TimeoutError()
                    writing = True
                    if not committed:
                        await send(dict(type='http.response.start',status=200,headers=[
                            (b'content-type',b'text/event-stream; charset=utf-8'),(b'cache-control',b'no-store')]))
                        committed = True
                    await send(dict(type='http.response.body',body=body,more_body=event=='claim'))
                    writing = False
                    if event == 'claim':
                        sent = data['seq']
                    else:
                        return

        async def disconnected():
            while not lost.is_set():
                if (await receive())['type'] == 'http.disconnect':
                    lost.set()

        try:
            def header(name):
                values = req.headers.getlist(name)
                if len(values)!=1:
                    raise ChatFailure('INVALID_INPUT')
                return values[0]
            if req.headers.get('content-type','').split(';')[0].strip().lower() != 'application/json':
                raise ChatFailure('UNSUPPORTED_MEDIA_TYPE')
            if not accepts(','.join(req.headers.getlist('accept')) or '*/*'):
                raise ChatFailure('NOT_ACCEPTABLE')
            mid = header('x-request-id')
            budget = header('x-request-timeout-ms')
            if not re.fullmatch('[0-9]{1,6}',budget) or not 1<=int(budget)<=120000:
                raise ChatFailure('INVALID_INPUT')
            try:
                if str(UUID(mid)) != mid.lower():
                    raise ValueError()
            except ValueError:
                raise ChatFailure('INVALID_INPUT') from None
            deadline = started + int(budget)/1000
            async with asyncio.timeout_at(deadline):
                body = bytearray()
                async for chunk in req.stream():
                    body.extend(chunk)
                    if len(body)>32768:
                        raise ChatFailure('INVALID_INPUT')
                try:
                    obj = json.loads(body.decode(),object_pairs_hook=unique,parse_constant=reject_constant)
                except (ValueError,RecursionError):
                    raise ChatFailure('INVALID_JSON') from None
                try:
                    question = ChatQuestion.model_validate(obj).question
                    question.encode('utf8')
                except (ValidationError,UnicodeError):
                    raise ChatFailure('INVALID_INPUT') from None
                worker = asyncio.create_task(produce())
                watcher = asyncio.create_task(disconnected())
                try:
                    ready, _ = await asyncio.wait((worker,watcher),return_when=asyncio.FIRST_COMPLETED)
                    if worker in ready and not lost.is_set():
                        await worker
                finally:
                    for task in (worker,watcher):
                        task.cancel()
                    await asyncio.gather(worker,watcher,return_exceptions=True)
        except TimeoutError:
            await report(ChatFailure('CHAT_TIMEOUT'))
        except ChatFailure as exc:
            await report(exc)
        except (OSError, ClientDisconnect):
            return
        except Exception:
            await report(ChatFailure('INTERNAL_ERROR'))


def reject_constant(_):
    raise ValueError()


@router.post('/ai/chat',response_class=Response,response_model=None,
    responses={200:{'content':{'text/event-stream':{'schema':{'type':'string'}}}},
               **{code:{'model':ChatError} for code in sorted({v[0] for v in ERRORS.values()})}},
    openapi_extra={'requestBody':{'required':True,'content':{'application/json':{
        'schema':ChatQuestion.model_json_schema()}}},'parameters':[
        {'name':'X-Request-Id','in':'header','required':True,'schema':{'type':'string','format':'uuid'}},
        {'name':'X-Request-Timeout-Ms','in':'header','required':True,
         'schema':{'type':'integer','minimum':1,'maximum':120000}}]})
async def chat() -> Response:
    """검증된 주장과 인용을 claim으로 전송한다. done 또는 error가 스트림을 종료한다."""
    return ChatStream()
