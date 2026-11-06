"""Validate immutable evidence against the trusted offline document snapshot."""
import hashlib
import json
import math
from dataclasses import dataclass
from urllib.parse import urlsplit


def digest(value):
    return hashlib.sha256(json.dumps(value, ensure_ascii=False, sort_keys=True).encode()).hexdigest()


def text_hash(value):
    return hashlib.sha256(value.encode()).hexdigest()


@dataclass(frozen=True)
class Evidence:
    id: str
    doc_id: str
    text: str
    title: str
    source_url: str
    document_hash: str
    source_hash: str
    version: str
    start: int
    end: int
    score: float
    kind: str = 'reviewed_summary'


def evidence_from_chunk(chunk, document, score):
    start, end = chunk['start'], chunk['end']
    if (type(start) is not int or type(end) is not int or
            not 0 <= start < end <= len(document['text']) or end - start > 180):
        raise ValueError('invalid evidence coordinates')
    if any(chunk.get(k) != document[k] for k in ('version', 'source_id', 'source_hash',
                                                'source_url', 'source_start', 'source_end')):
        raise ValueError('evidence source/version mismatch')
    if (chunk['doc_id'] != document['id'] or chunk['document_hash'] != text_hash(document['text']) or
            chunk['text'] != document['text'][start:end] or
            chunk['id'] != digest([document['id'], digest(document), start, end])[:24]):
        raise ValueError('evidence identity mismatch')
    url = urlsplit(document['source_url'])
    if url.scheme != 'https' or not url.netloc or url.username or url.password:
        raise ValueError('invalid source URL')
    if isinstance(score, bool) or not math.isfinite(float(score)):
        raise ValueError('invalid retrieval score')
    return Evidence(chunk['id'], document['id'], chunk['text'], document['title'],
                    document['source_url'], chunk['document_hash'], document['source_hash'],
                    document['version'], start, end, float(score))
