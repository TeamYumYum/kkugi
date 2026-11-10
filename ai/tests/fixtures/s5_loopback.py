"""Local-only cross-service fixture. The parent releases the second provider claim."""
import asyncio
from dataclasses import replace
import json
from pathlib import Path
import socket
import sys

import httpx
import uvicorn

from app.main import app
from app.rag_chat.proof import mock_answer, objective
from app.rag_chat.retrieval import get_index
from app.services import claude_service
from app.services.openai_service import MODEL
from app.server_config import load_settings


directory=Path(sys.argv[1])
settings=replace(load_settings(),claude_mock=False,llm_provider='openai',
                 openai_base_url='https://api.openai.com',openai_api_key='loopback-only')
call=claude_service.call_claude


class Delayed(httpx.AsyncByteStream):
    def __init__(self,question):
        self.question=question

    async def __aiter__(self):
        def packet(kind,**kwargs):
            return ('event: '+kind+'\ndata: '+json.dumps({'type':kind,**kwargs})+'\n\n').encode()
        body={'id':'resp-test','model':MODEL,'status':'in_progress','service_tier':'default'}
        yield packet('response.created',response=body)
        answer=mock_answer(objective(self.question),get_index().retrieve(self.question))
        raw=json.dumps({'result':answer},ensure_ascii=False)
        split=raw.index('},',raw.index('"claims"'))+1
        for i,delta in enumerate((raw[:split],raw[split:])):
            if not i and (directory/'block_first').exists():
                (directory/'first_waiting').touch()
                await asyncio.Future()
            if i:
                while not (directory/'continue').exists():
                    await asyncio.sleep(.01)
            yield packet('response.output_text.delta',output_index=0,content_index=0,item_id='msg',delta=delta)
        body.update(status='completed',incomplete_details=None,output=[dict(type='message',id='msg',
            status='completed',role='assistant',content=[dict(type='output_text',text=raw,annotations=[])])])
        yield packet('response.completed',response=body)

    async def aclose(self):
        (directory/'closed').touch()


def provider(request):
    if request.url.path.endswith('input_tokens'):
        with (directory/'counts').open('a') as f: f.write('1\n')
        return httpx.Response(200,json={'object':'response.input_tokens','input_tokens':400})
    assert request.url.path=='/v1/responses'
    with (directory/'generations').open('a') as f: f.write('1\n')
    q=json.loads(json.loads(request.content)['input'])['question']
    return httpx.Response(200,headers={'Content-Type':'text/event-stream'},stream=Delayed(q))


async def gateway(*args,**kwargs):
    return await call(*args,**kwargs,settings=settings,transport=httpx.MockTransport(provider))


if __name__=='__main__':
    claude_service.call_claude=gateway
    sock=socket.socket()
    sock.bind(('127.0.0.1',0))
    sock.listen()
    (directory/'port').write_text(str(sock.getsockname()[1]))
    server=uvicorn.Server(uvicorn.Config(app,log_level='warning',lifespan='off'))
    asyncio.run(server.serve(sockets=[sock]))
