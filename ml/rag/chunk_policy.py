"""Frozen chunk-v3 policies. No gold labels are used in chunking or selection."""
import re
from collections import Counter

from ml.rag.core import chunk, digest, text_hash, validate

VERSION = 'chunk-v3'
POLICIES = {
    'R0': dict(chunk_policy='fixed', chunk_size=180, overlap=0, per_doc_cap=None),
    'S1': dict(chunk_policy='sentence', chunk_size=180, overlap=0, per_doc_cap=None),
    'O1': dict(chunk_policy='fixed', chunk_size=180, overlap=45, per_doc_cap=None),
    'D1': dict(chunk_policy='fixed', chunk_size=180, overlap=0, per_doc_cap=2),
}
ABBREVIATIONS = re.compile(r'(?:\b(?:[A-Za-z]\.){2,}|\b(?:Mr|Mrs|Ms|Dr|Prof|Sr|Jr|vs|etc|e\.g|i\.e)\.)$', re.I)
END = re.compile(r'''[.!?]+[”’"'」』)]*(?=\s|$)''')


def sentence_ranges(text, size=180):
    """Pack contiguous original sentence units; hard-split only oversized units."""
    if size < 1:
        raise ValueError('positive size required')
    ends = []
    for match in END.finditer(text):
        if match.group().startswith('.') and ABBREVIATIONS.search(text[:match.start() + 1]):
            continue
        ends.append(match.end())
    if not ends or ends[-1] != len(text):
        ends.append(len(text))
    spans, fallback, start, left = [], [], 0, 0
    for right in ends:
        if right - start > size:
            if left > start:
                spans.append((start, left))
            start = left
            if right - left > size:
                fallback.append((left, right))
                while right - start > size:
                    spans.append((start, start + size))
                    start += size
        left = right
    if start < len(text):
        spans.append((start, len(text)))
    return spans, fallback


def build_chunks(documents, variant):
    config = POLICIES[variant]
    if config['chunk_policy'] == 'fixed':
        return chunk(documents, config['chunk_size'], config['overlap']), []
    validate(documents)
    result, exceptions = [], []
    for doc in sorted(documents, key=lambda d: d['id']):
        if not doc['text'].strip():
            continue
        spans, fallback = sentence_ranges(doc['text'], config['chunk_size'])
        exceptions.extend(dict(doc_id=doc['id'], start=a, end=b) for a, b in fallback)
        for start, end in spans:
            result.append({**doc, 'doc_id': doc['id'], 'id': digest([doc['id'], digest(doc), start, end])[:24],
                           'document_hash': text_hash(doc['text']), 'text': doc['text'][start:end],
                           'start': start, 'end': end, 'document_length': len(doc['text'])})
    return result, exceptions


def select_candidates(ordered, k=5, cap=None):
    if k < 1 or (cap is not None and (type(cap) is not int or cap < 1)):
        raise ValueError('invalid selection limits')
    counts, selected, skipped = Counter(), [], []
    for candidate in ordered:
        if cap is not None and counts[candidate['doc_id']] >= cap:
            skipped.append(candidate)
            continue
        selected.append(candidate)
        counts[candidate['doc_id']] += 1
        if len(selected) == k:
            break
    return selected, skipped


def character_cost(chunks):
    raw = sum(c['end'] - c['start'] for c in chunks)
    groups = {}
    for c in chunks:
        identity = (c['doc_id'], c['document_hash'], c['source_id'], c['source_hash'])
        groups.setdefault(identity, []).append((c['start'], c['end']))
    unique = 0
    for intervals in groups.values():
        end = -1
        for left, right in sorted(intervals):
            unique += max(0, right - max(left, end))
            end = max(end, right)
    return dict(raw_characters=raw, unique_characters=unique, overlapping_characters=raw - unique)
