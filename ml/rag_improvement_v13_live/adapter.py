"""Immutable transport view of the original offline v13 request."""
import json
from dataclasses import dataclass

from ai.app.services.openai_service import OpenAIError
from ai.app.services.rag_evidence import digest
from ml.rag_improvement_v13 import contract, pipeline


@dataclass(frozen=True)
class Request:
    preview: pipeline.OfflineRequest

    @property
    def payload(self):
        return self.preview.payload

    @property
    def common(self):
        return {k:v for k,v in self.payload.items() if k not in ('max_output_tokens','store','service_tier')}

    @property
    def fingerprint(self):
        return digest(self.common)

    @property
    def binding(self):
        return dict(mode='authorized_s4_request',preview=self.preview.binding,
                    payload_sha256=digest(self.payload),common_sha256=self.fingerprint,
                    schema_sha256=digest(self.common['text']['format']['schema']))


def response_text(body):
    if body.get('status')!='completed' or body.get('error') or body.get('incomplete_details'):
        raise OpenAIError('incomplete_generation')
    output=body.get('output')
    if not isinstance(output,list) or not output:
        raise OpenAIError('invalid_generation_output')
    parts=[]
    for item in output:
        if (not isinstance(item,dict) or item.get('type')!='message' or item.get('role')!='assistant'
                or item.get('status')!='completed' or not isinstance(item.get('content'),list)):
            raise OpenAIError('unexpected_output_item')
        for block in item['content']:
            if (not isinstance(block,dict) or block.get('type')!='output_text' or block.get('annotations')
                    or not isinstance(block.get('text'),str)):
                raise OpenAIError('unexpected_output_block')
            parts.append(block['text'])
    raw=''.join(parts)
    contract.original(raw)
    return raw


def decode(request,body,binding,question,evidence=(),first_raw=None):
    if request.binding!=binding:
        raise ValueError('request_binding_changed')
    raw=response_text(body)
    value=pipeline.decode(request.preview,raw,question,evidence,first_raw)
    return raw,value
