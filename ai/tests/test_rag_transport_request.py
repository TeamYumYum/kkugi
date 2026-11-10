import asyncio
import json

import pytest

from app.rag_chat.provider import events
from app.rag_chat.request import split_segments, schema_for

class Response:
    def __init__(self,chunks):self.chunks=chunks
    async def aiter_bytes(self):
        for chunk in self.chunks:yield chunk

def read(chunks):
    async def collect():return [item async for item in events(Response(chunks))]
    return asyncio.run(collect())

def test_fragmented_utf8_provider_event_preserves_text():
    raw=('data: '+json.dumps({'type':'delta','text':'영양표'},ensure_ascii=False)+'\r\n\r\n').encode()
    assert read([raw[i:i+1] for i in range(len(raw))])==[{'type':'delta','text':'영양표'}]

@pytest.mark.parametrize('chunks',[[b'data: {"a":1,"a":2}\n\n'],[b'data: {"a":1}\n'],[b'x'*100001]])
def test_duplicate_truncated_or_oversized_provider_data_is_rejected(chunks):
    with pytest.raises(ValueError):read(chunks)

def test_segments_preserve_abbreviations_unicode_and_every_source_byte():
    original='Dr. Kim은 1.5g이라고 말했다. 다음 문장은 🥛이다.'
    segments=split_segments(original)
    assert ''.join(s['text'] for s in segments)==original
    assert all(s['text']==original[s['start']:s['end']] for s in segments)
    assert segments[0]['text'].startswith('Dr. Kim은')

def test_request_schema_binds_claims_to_only_supplied_ids():
    schema=schema_for(['source-one'])
    answered=schema['properties']['result']['anyOf'][0]['properties']
    assert answered['claims']['minItems']==1
    assert answered['claims']['items']['properties']['citation_ids']['items']['enum']==['source-one']
    with pytest.raises(ValueError):schema_for(['source-one','source-one'])
