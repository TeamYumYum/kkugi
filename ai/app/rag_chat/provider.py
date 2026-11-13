"""Responses SSE transport used by the shared server model gateway."""
import json

from app.services.rag_output import _object


async def events(response, *, allow_done=False):
    pending = b''
    data = []
    size = 0
    async for part in response.aiter_bytes():
        pending += part
        while b'\n' in pending:
            line, pending = pending.split(b'\n', 1)
            line = line.rstrip(b'\r')
            size += len(line)
            if size > 100000:
                raise ValueError('event size')
            if line.startswith(b'data:'):
                data.append(line[5:].lstrip(b' '))
            elif not line:
                if data:
                    payload = b'\n'.join(data)
                    yield '[DONE]' if allow_done and payload == b'[DONE]' else json.loads(payload, object_pairs_hook=_object)
                    data.clear()
                size = 0
        if len(pending) + size > 100000:
            raise ValueError('event size')
    if data or pending:
        raise ValueError('truncated event')
