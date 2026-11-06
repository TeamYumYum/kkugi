"""Approved chunk-v4 sentence overlap; no document cap or gold-aware boundaries."""
from statistics import median

from ml.rag.chunk_policy import ABBREVIATIONS, END, POLICIES as V3_POLICIES, build_chunks as build_v3
from ml.rag.core import digest, text_hash, validate

VERSION = 'chunk-v4'
POLICIES = {name: dict(V3_POLICIES[name]) for name in ('R0', 'S1', 'O1')}
POLICIES['SO'] = dict(chunk_policy='sentence-overlap', chunk_size=180, overlap=None,
                      overlap_target=45, per_doc_cap=None)


def sentence_units(text, size):
    """Use v3's exact boundary rules, retaining original contiguous coordinates."""
    if size < 1:
        raise ValueError('positive size required')
    ends = []
    for match in END.finditer(text):
        if match.group().startswith('.') and ABBREVIATIONS.search(text[:match.start() + 1]):
            continue
        ends.append(match.end())
    if not ends or ends[-1] != len(text):
        ends.append(len(text))
    units, exceptions, left = [], [], 0
    for right in ends:
        split = right - left > size
        if split:
            exceptions.append((left, right))
        for start in range(left, right, size):
            units.append(dict(start=start, end=min(start + size, right), split_sentence=split))
        left = right
    return units, exceptions


def combined_ranges(text, size=180, target=45):
    if type(target) is not int or target < 0:
        raise ValueError('nonnegative integer overlap target required')
    units, exceptions = sentence_units(text, size)
    spans, transitions, start, previous_end = [], [], 0, 0
    while start < len(units):
        end = start + 1
        while end < len(units) and units[end]['end'] - units[start]['start'] <= size:
            end += 1
        if end <= previous_end:
            raise ValueError('chunk must contain a new unit')
        spans.append((units[start]['start'], units[end - 1]['end']))
        if end == len(units):
            break
        tail = end
        if target:
            while tail > start and units[end - 1]['end'] - units[tail]['start'] < target:
                tail -= 1
        # tail==end denotes no overlap; avoid indexing the next unit's start in the loop above.
        requested = units[end - 1]['end'] - units[tail]['start'] if tail < end else 0
        desired_tail = tail
        while tail < end and units[end]['end'] - units[tail]['start'] > size:
            tail += 1
        actual = units[end - 1]['end'] - units[tail]['start'] if tail < end else 0
        transitions.append(dict(previous_start=units[start]['start'], previous_end=units[end - 1]['end'],
            next_start=units[tail]['start'], requested_characters=requested, actual_characters=actual,
            capacity_reduced=tail != desired_tail,
            zero_reason=('disabled' if not target else 'capacity') if actual == 0 else None,
            overlaps_split_sentence=any(u['split_sentence'] for u in units[tail:end])))
        previous_end, start = end, tail
    return spans, exceptions, transitions


def build_chunks(documents, variant):
    if variant not in POLICIES:
        raise ValueError('policy is not approved for chunk-v4')
    if variant != 'SO':
        return build_v3(documents, variant)
    validate(documents)
    chunks, exceptions = [], []
    for doc in sorted(documents, key=lambda d: d['id']):
        if not doc['text'].strip():
            continue
        spans, fallback, _ = combined_ranges(doc['text'])
        exceptions.extend(dict(doc_id=doc['id'], start=a, end=b) for a, b in fallback)
        for start, end in spans:
            chunks.append({**doc, 'doc_id': doc['id'], 'id': digest([doc['id'], digest(doc), start, end])[:24],
                'document_hash': text_hash(doc['text']), 'text': doc['text'][start:end], 'start': start, 'end': end,
                'document_length': len(doc['text'])})
    return chunks, exceptions


def overlap_statistics(documents, variant):
    chunks, _ = build_chunks(documents, variant)
    transitions = []
    if variant == 'SO':
        for doc in sorted(documents, key=lambda d: d['id']):
            if doc['text'].strip():
                transitions.extend(dict(doc_id=doc['id'], **t) for t in combined_ranges(doc['text'])[2])
    else:
        for doc in sorted(documents, key=lambda d: d['id']):
            rows = [c for c in chunks if c['doc_id'] == doc['id']]
            for previous, current in zip(rows, rows[1:]):
                actual = max(0, previous['end'] - current['start'])
                transitions.append(dict(doc_id=doc['id'], previous_start=previous['start'], previous_end=previous['end'],
                    next_start=current['start'], requested_characters=POLICIES[variant]['overlap'],
                    actual_characters=actual, capacity_reduced=False,
                    zero_reason='disabled' if not actual else None, overlaps_split_sentence=False))
    values = [t['actual_characters'] for t in transitions]
    counts = dict(zero=sum(v == 0 for v in values), below_target=sum(0 < v < 45 for v in values),
                  at_least_target=sum(v >= 45 for v in values))
    return dict(transitions=transitions, summary=dict(count=len(values), minimum=min(values, default=0),
        median=median(values) if values else 0, maximum=max(values, default=0), counts=counts,
        fractions={k:v / len(values) if values else 0 for k,v in counts.items()},
        capacity_reduced=sum(t['capacity_reduced'] for t in transitions),
        zero_reasons={reason:sum(t['zero_reason'] == reason for t in transitions) for reason in ('disabled','capacity')}))
