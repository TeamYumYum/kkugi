"""Small immutable excerpt of the approved S4 retrieval fixture; no plans dependency."""
import json
from pathlib import Path
from app.services.rag_evidence import evidence_from_chunk

def reference_setup():
    root=Path(__file__).resolve().parents[1]
    artifact=json.loads((root/'tests/legacy_rag/corpus.json').read_bytes())
    fixture=json.loads((root/'tests/fixtures/rag_reference_cases.json').read_bytes())
    artifact['cases']=fixture['cases']
    materials=dict(confirmation=dict(cases=fixture['confirmation']),scope_policy=dict(reply=dict(clarification=fixture['scope_reply'])))
    return materials,None,fixture['cases'],artifact

def context(artifact,query_id,question):
    query=next(q for q in artifact['cases'] if q['id']==query_id)
    assert query['question']==question
    docs={d['id']:d for d in artifact['corpus']['documents']}
    chunks={c['id']:c for c in artifact['chunks']}
    return tuple(evidence_from_chunk(chunks[i],docs[chunks[i]['doc_id']],query['scores'][i]) for i in query['selected_ids'])
