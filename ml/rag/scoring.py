"""Versioned evidence groups: OR alternatives of AND target ranges."""
SCORER_VERSION = 'grounding-v2'


def covered_range(chunks, required):
    start, stop = required['start'], required['end']
    if type(start) is not int or type(stop) is not int or not 0 <= start < stop:
        raise ValueError('invalid evidence interval')
    identity = ('doc_id', 'document_hash', 'source_id', 'source_hash')
    if any(not isinstance(required.get(key), str) or not required[key] for key in identity):
        raise ValueError('missing evidence provenance')
    intervals = []
    for candidate in chunks:
        if any(candidate.get(key) != required[key] for key in identity):
            continue
        left, right = candidate['start'], candidate['end']
        if not 0 <= left < right <= candidate['document_length'] or stop > candidate['document_length']:
            raise ValueError('invalid chunk/evidence bounds')
        intervals.append((left, right))
    end = start
    for left, right in sorted(intervals):
        if right <= end:
            continue
        if left > end:
            break
        end = right
        if end >= stop:
            return True
    return False


def group_covered(chunks, evidence):
    alternatives = evidence['alternatives']
    if not isinstance(alternatives, list) or not alternatives or any(not x for x in alternatives):
        raise ValueError('evidence needs nonempty alternatives')
    # Validate every alternative, even when an earlier alternative succeeds.
    results = [[covered_range(chunks, required) for required in alternative] for alternative in alternatives]
    return any(all(bundle) for bundle in results)


def unique_evidence(evidence):
    by_id = {}
    for group in evidence:
        identity = group.get('evidence_id') or group.get('span_id')
        if not identity:
            raise ValueError('missing evidence group ID')
        if identity in by_id and by_id[identity] != group:
            raise ValueError('conflicting duplicate evidence group')
        by_id[identity] = group
    return list(by_id.values())
