"""Strict internal JSON response checks; valid IDs do not prove entailment."""
import json
import re
from dataclasses import dataclass


@dataclass(frozen=True)
class GenerationResult:
    status: str
    claims: tuple = ()
    references: tuple = ()
    clarification: str = ''
    error_code: str | None = None


def _object(pairs):
    value = {}
    for k, v in pairs:
        if k in value:
            raise ValueError('duplicate response field')
        value[k] = v
    return value


def _text(value):
    if (not isinstance(value, str) or not value.strip() or len(value) > 500 or
            re.search(r'\b[a-z][a-z0-9+.-]*:\S|//|www\.|\[[^\]]*\]\s*\(|<[^>]*>', value, re.I)):
        raise ValueError('invalid response text')


def parse_output(raw, evidence):
    if not isinstance(raw, str) or len(raw.encode('utf-8')) > 20000:
        raise ValueError('response limit exceeded')
    value = json.loads(raw, object_pairs_hook=_object)
    if not isinstance(value, dict) or set(value) != {'status', 'claims', 'clarification'}:
        raise ValueError('invalid response fields')
    status, claims, clarification = value['status'], value['claims'], value['clarification']
    if status not in ('answered', 'insufficient_evidence', 'out_of_scope') or not isinstance(claims, list):
        raise ValueError('invalid response status')
    if status != 'answered':
        _text(clarification)
        if claims:
            raise ValueError('non-answer contains claims')
        return GenerationResult(status, clarification=clarification)
    if clarification != '' or not 1 <= len(claims) <= 5:
        raise ValueError('invalid answered response')
    available = {e.id: e for e in evidence}
    used = []
    for claim in claims:
        if not isinstance(claim, dict) or set(claim) != {'text', 'citation_ids'}:
            raise ValueError('invalid claim fields')
        _text(claim['text'])
        ids = claim['citation_ids']
        if (not isinstance(ids, list) or not 1 <= len(ids) <= 5 or
                any(not isinstance(i, str) or i not in available for i in ids) or len(set(ids)) != len(ids)):
            raise ValueError('invalid citation IDs')
        used.extend(i for i in ids if i not in used)
    references = tuple(dict(id=i, doc_id=available[i].doc_id, title=available[i].title,
        source_url=available[i].source_url, excerpt=available[i].text, excerpt_kind=available[i].kind,
        summary_start=available[i].start, summary_end=available[i].end,
        document_hash=available[i].document_hash, source_hash=available[i].source_hash,
        version=available[i].version) for i in used)
    return GenerationResult(status, tuple(claims), references)
