"""Deterministic chunks, keyword baseline and source-aware retrieval metrics."""
import hashlib
import json
import math
import re
from collections import Counter


def digest(value):
    return hashlib.sha256(json.dumps(value, ensure_ascii=False, sort_keys=True).encode()).hexdigest()


def text_hash(text):
    return hashlib.sha256(text.encode('utf-8')).hexdigest()


def validate(documents):
    ids = set()
    for doc in documents:
        for key in ('id', 'text', 'version', 'source_url', 'source_id', 'source_hash', 'source_start', 'source_end'):
            if key not in doc or doc[key] in (None, ''):
                raise ValueError(f'{doc.get("id")}: missing {key}')
        if doc['id'] in ids:
            raise ValueError(f'duplicate ID: {doc["id"]}')
        if doc['source_end'] <= doc['source_start'] or doc['source_start'] < 0:
            raise ValueError('invalid source range')
        ids.add(doc['id'])


def chunk(documents, size=180, overlap=0):
    validate(documents)
    if not 0 <= overlap < size:
        raise ValueError('require 0 <= overlap < size')
    result = []
    for doc in sorted(documents, key=lambda d: d['id']):
        for start in range(0, len(doc['text']), size - overlap):
            end = min(len(doc['text']), start + size)
            if doc['text'][start:end].strip():
                result.append({**doc, 'doc_id': doc['id'], 'id': digest([doc['id'], digest(doc), start, end])[:24],
                               'document_hash': text_hash(doc['text']),
                               'text': doc['text'][start:end], 'start': start, 'end': end,
                               'document_length': len(doc['text'])})
            if end == len(doc['text']):
                break
    return result


def tokens(text):
    words = re.findall(r'[\w]+', text.casefold())
    return words + [w[i:i + 2] for w in words if re.search('[가-힣]', w) for i in range(len(w) - 1)]


def keyword_scores(chunks, query):
    counts = [Counter(tokens(c['text'])) for c in chunks]
    lengths = [sum(c.values()) for c in counts]
    average = sum(lengths) / max(len(lengths), 1)
    result = []
    for counts_i, length in zip(counts, lengths):
        score = 0.0
        for term in set(tokens(query)):
            df = sum(term in c for c in counts)
            tf = counts_i[term]
            idf = math.log(1 + (len(chunks) - df + .5) / (df + .5))
            score += idf * tf * 2.5 / (tf + 1.5 * (.25 + .75 * length / max(average, 1)))
        result.append(score)
    return result


def rank(chunks, scores, k):
    if k < 1 or len(chunks) != len(scores) or not all(math.isfinite(float(x)) for x in scores):
        raise ValueError('invalid ranking input')
    return [chunks[i] for i in sorted(range(len(chunks)), key=lambda i: (-float(scores[i]), chunks[i]['doc_id'], chunks[i]['start']))[:k]]


def coverage(chunks, evidence):
    """A matching paragraph ID alone is insufficient: the approved supporting summary must be covered."""
    if 'alternatives' in evidence:
        from ml.rag.scoring import group_covered
        return group_covered(chunks, evidence)
    for doc_id in evidence['support_docs']:
        matches = [c for c in chunks if c['doc_id'] == doc_id and c['source_id'] == evidence['source_id']
                   and c['source_hash'] == evidence['source_hash']
                   and c['source_start'] <= evidence['start'] and c['source_end'] >= evidence['end']]
        if not matches:
            continue
        end = 0
        for c in sorted(matches, key=lambda c: c['start']):
            if c['start'] > end:
                break
            end = max(end, c['end'])
        if end >= matches[0]['document_length']:
            return True
    return False


def metrics(queries, rankings, ks=(1, 3, 5)):
    from ml.rag.scoring import unique_evidence
    if len({q['id'] for q in queries}) != len(queries):
        raise ValueError('duplicate query ID')
    queries = [{**q, 'evidence': unique_evidence(q['evidence'])} for q in queries]
    answerable = [q for q in queries if q['evidence']]
    rows = []
    for q in answerable:
        retrieved = rankings[q['id']]
        row = {'id': q['id'], 'retrieved': [c['doc_id'] for c in retrieved]}
        for k in ks:
            covered = [coverage(retrieved[:k], e) for e in q['evidence']]
            row.update({f'recall@{k}': sum(covered) / len(covered), f'hit@{k}': float(any(covered)),
                        f'all@{k}': float(all(covered)),
                        f'unique_documents@{k}': len({c['doc_id'] for c in retrieved[:k]}),
                        f'duplicate_chunks@{k}': len(retrieved[:k]) - len({c['doc_id'] for c in retrieved[:k]})})
        row['mrr@5'] = next((1 / n for n in range(1, min(5, len(retrieved)) + 1)
                            if any(coverage(retrieved[:n], e) for e in q['evidence'])), 0.0)
        row['missing@5'] = [e['span_id'] for e in q['evidence'] if not coverage(retrieved[:5], e)]
        rows.append(row)
    names = [f'{metric}@{k}' for k in ks for metric in ('recall', 'hit', 'all')] + ['mrr@5']
    aggregate = {name: sum(r[name] for r in rows) / len(rows) if rows else None for name in names}
    multi = [r for r in rows if len(next(q for q in answerable if q['id'] == r['id'])['evidence']) > 1]
    aggregate.update({f'multi_all@{k}': sum(r[f'all@{k}'] for r in multi) / len(multi) if multi else None for k in ks})
    for k in ks:
        for name in ('unique_documents', 'duplicate_chunks'):
            aggregate[f'{name}@{k}'] = sum(r[f'{name}@{k}'] for r in rows) / len(rows) if rows else None
    return {'metrics': aggregate, 'answerable': len(rows), 'excluded': len(queries) - len(rows),
            'multi_evidence_questions': len(multi), 'questions': rows}
