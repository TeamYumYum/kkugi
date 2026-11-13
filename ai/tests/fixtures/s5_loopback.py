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
from app.rag_chat.direct import engine
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
from legacy_rag.retrieval import get_index
from app.services import claude_service
from app.rag_chat.direct.verification import MODEL
from app.server_config import load_settings


directory=Path(sys.argv[1])
settings=replace(load_settings(),claude_mock=False,llm_provider='openai',
                 openai_base_url='https://api.openai.com',openai_api_key='loopback-only')
call=claude_service.call_claude


class Delayed(httpx.AsyncByteStream):
    def __init__(self,question):
        self.question=question

    async def __aiter__(self):
        def packet(delta=None,finish=None):
            body=dict(id='resp-test',model=MODEL,object='chat.completion.chunk',
                choices=[dict(index=0,delta={} if delta is None else {'content':delta},finish_reason=finish)])
            return ('data: '+json.dumps(body)+'\n\n').encode()
        hits=get_index().retrieve(self.question)
        from app.rag_chat.direct.response import guidance
        material=Index().retrieve(self.question)
        first=None
        for i,hit in enumerate(material,1):
            import re
            for match in re.finditer(r'[^.!?]+[.!?](?=\s|$)',hit['text']):
                candidate=dict(text=match[0].strip(),refs=[i])
                try:guidance(candidate,material)
                except ValueError:continue
                first=candidate;break
            if first:break
        assert first is not None
        raw=json.dumps(dict(status='answered',claims=[first,first],calculation=None,clarification=[]),ensure_ascii=False)
        split=raw.index('},',raw.index('"claims"'))+1
        for i,delta in enumerate((raw[:split],raw[split:])):
            if not i and (directory/'block_first').exists():
                (directory/'first_waiting').touch()
                await asyncio.Future()
            if i:
                while not (directory/'continue').exists():
                    await asyncio.sleep(.01)
            yield packet(delta)
        yield packet(finish='stop')
        yield b'data: [DONE]\n\n'

    async def aclose(self):
        (directory/'closed').touch()


def provider(request):
    assert request.url.path=='/v1/chat/completions'
    # Both files count the one actual generation request. Retain fixture filenames
    # used by the Spring test; there is no separate token-count API call.
    for name in ('counts','generations'):
        with (directory/name).open('a') as f: f.write('1\n')
    q=json.loads(json.loads(request.content)['messages'][1]['content'])['question']
    return httpx.Response(200,headers={'Content-Type':'text/event-stream'},stream=Delayed(q))


async def gateway(*args,**kwargs):
    return await call(*args,**kwargs,settings=settings,transport=httpx.MockTransport(provider))


class Index:
    version='loopback-test-double'
    def retrieve(self,q):
        return [dict(id=e.id,doc_id=e.doc_id,title=e.title,source_url=e.source_url,version=e.version,
                     start=e.start,text=e.text,document_text=get_index().docs[e.doc_id]['text']) for e in get_index().retrieve(q)]


if __name__=='__main__':
    engine.load_settings=lambda:settings
    engine.get_embedding_index=lambda:Index()
    claude_service.call_claude=gateway
    sock=socket.socket()
    sock.bind(('127.0.0.1',0))
    sock.listen()
    (directory/'port').write_text(str(sock.getsockname()[1]))
    server=uvicorn.Server(uvicorn.Config(app,log_level='warning',lifespan='off'))
    asyncio.run(server.serve(sockets=[sock]))
