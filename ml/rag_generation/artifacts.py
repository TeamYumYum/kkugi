"""Read pinned keyword+SO results without importing unmerged retrieval code."""
import hashlib
import json
import math
from pathlib import Path

from ai.app.services.rag_evidence import digest, evidence_from_chunk

CORPUS_HASH = 'a3b8cc9fa0f51755a805e2ccccde8892d0ae1ba65b5b93c9c3b46c31f52766b9'
CHUNKS_HASH = '16b30a5eaf101ee84d365bc15915114becab728ba050dcc741e57979641293d9'
SEARCH_CODE_HASH = '8ac609426a58a1a407dcdbbe13c97c47cd55c9144909f0a9f5c45abbc5e8fd07'
POLICY = dict(model='keyword-bm25-ko-bigram', revision='1', variant='SO',
              chunk_size=180, overlap_target=45, top_k=5, per_doc_cap=None)


def read_artifact(path: Path, expected_sha256: str):
    return read_artifact_bytes(path.read_bytes(), expected_sha256)


def read_artifact_bytes(raw: bytes, expected_sha256: str):
    if hashlib.sha256(raw).hexdigest() != expected_sha256:
        raise ValueError('retrieval artifact checksum mismatch')
    value = json.loads(raw)
    if (value['policy'] != POLICY or value['search_code_hash'] != SEARCH_CODE_HASH or
            digest(value['corpus']) != CORPUS_HASH or digest(value['chunks']) != CHUNKS_HASH or
            len(value['chunks']) != 80):
        raise ValueError('unapproved retrieval configuration')
    docs = {d['id']: d for d in value['corpus']['documents']}
    chunks = {c['id']: c for c in value['chunks']}
    if len(chunks) != 80:
        raise ValueError('duplicate chunks')
    for c in chunks.values():
        evidence_from_chunk(c, docs[c['doc_id']], 0.0)
    cases = value['cases']
    if len({q['id'] for q in cases}) != len(cases):
        raise ValueError('duplicate retrieval query')
    for q in cases:
        validate_ranking(q, chunks)
    return value


def validate_ranking(query, chunks):
    scores = query['scores']
    if set(scores) != set(chunks) or any(type(s) not in (int, float) or not math.isfinite(s) for s in scores.values()):
        raise ValueError('incomplete or invalid scores')
    ordered = sorted(chunks, key=lambda i: (-scores[i], chunks[i]['doc_id'], chunks[i]['start']))
    if query['ordered_ids'] != ordered or query['selected_ids'] != ordered[:5]:
        raise ValueError('retrieval ranking mismatch')


def context(artifact, query_id, question):
    q = next(q for q in artifact['cases'] if q['id'] == query_id)
    if q['question'] != question:
        raise ValueError('question differs from frozen retrieval input')
    docs = {d['id']: d for d in artifact['corpus']['documents']}
    chunks = {c['id']: c for c in artifact['chunks']}
    validate_ranking(q, chunks)
    return tuple(evidence_from_chunk(chunks[i], docs[chunks[i]['doc_id']], q['scores'][i])
                 for i in q['selected_ids'])
