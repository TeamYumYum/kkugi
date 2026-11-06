"""Gold-only diagnostics, called after ranking; never used to select candidates."""
from collections import Counter

from ml.rag.scoring import covered_range


def _minimal(options):
    result = []
    for option in sorted(set(options), key=lambda s: (len(s), sorted(s))):
        if not any(prior <= option for prior in result):
            result.append(option)
    return result


def feasible(query, chunks, budget=5, cap=None):
    """Exact existence of <=budget chunks covering one complete alternative per group."""
    by_id = {c['id']: c for c in chunks}

    def allowed(ids):
        return len(ids) <= budget and (cap is None or max(
            Counter(by_id[i]['doc_id'] for i in ids).values(), default=0) <= cap)

    def combine(left, right):
        return _minimal(a | b for a in left for b in right if allowed(a | b))

    def covers(target):
        candidates = [c for c in chunks if all(c.get(k) == target[k] for k in
                      ('doc_id', 'document_hash', 'source_id', 'source_hash')) and
                      c['start'] < target['end'] and c['end'] > target['start']]
        paths = []

        def walk(front, used):
            if front >= target['end']:
                paths.append(used)
                return
            if len(used) == budget:
                return
            for c in candidates:
                if c['start'] <= front < c['end'] and allowed(used | {c['id']}):
                    walk(c['end'], used | {c['id']})
        walk(target['start'], frozenset())
        return _minimal(paths)

    options = [frozenset()]
    for group in query['evidence']:
        alternatives = []
        for bundle in group['alternatives']:
            current = [frozenset()]
            for target in bundle:
                current = combine(current, covers(target))
            alternatives.extend(current)
        options = combine(options, _minimal(alternatives))
        if not options:
            return False
    return bool(query['evidence']) and bool(options)


def annotate(query, chunks, baseline_chunks):
    targets = [t for g in query['evidence'] for b in g['alternatives'] for t in b if t['doc_id'].startswith('L')]
    query['fixed_boundary_group'] = any(not any(covered_range([c], t) for c in baseline_chunks) for t in targets)
    query['current_boundary_group'] = any(not any(covered_range([c], t) for c in chunks) for t in targets)
    # These labels can overlap when distinct complete evidence choices exist.
    choices = [frozenset()]
    for group in query['evidence']:
        choices = _minimal(a | frozenset(t['doc_id'] for t in bundle)
                           for a in choices for bundle in group['alternatives'])
    query['single_document_alternative'] = any(len(x) == 1 for x in choices) and len(query['evidence']) > 1
    # Do not prune supersets here: a multi-document alternative remains diagnostically meaningful.
    sizes = {frozenset()}
    for group in query['evidence']:
        sizes = {a | frozenset(t['doc_id'] for t in bundle) for a in sizes for bundle in group['alternatives']}
    query['multiple_document_alternative'] = any(len(x) > 1 for x in sizes)
    combinations = {frozenset()}
    for group in query['evidence']:
        combinations = {a | frozenset((t['doc_id'], t['start'], t['end']) for t in bundle)
                        for a in combinations for bundle in group['alternatives']}
    query['same_document_multiple_ranges'] = any(len({t[0] for t in alternative}) == 1 and len(alternative) > 1
                                                for alternative in combinations)
    return query
