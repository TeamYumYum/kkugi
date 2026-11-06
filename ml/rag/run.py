"""CPU development-set comparison. Never reads final.json."""
import argparse
import importlib.metadata
import json
import os
import platform
import random
import subprocess
import threading
import time
from pathlib import Path

import numpy as np

from ml.rag.core import chunk, digest, keyword_scores, metrics, rank, text_hash


def run(root, alias, round_id, suite=None, condition=None):
    if bool(suite) != bool(condition):
        raise ValueError('suite and condition must be provided together')
    version, scorer_version = 's1-v1', 'legacy-v1'
    suite_hash = None
    if suite:
        from ml.rag.audit_v2 import audit
        audit(suite)
        manifest = json.loads((suite / 'suite-manifest.json').read_text(encoding='utf-8'))
        for name, expected in manifest['files'].items():
            if text_hash((suite / name).read_text(encoding='utf-8')) != expected:
                raise ValueError(f'suite checksum mismatch: {name}')
        version, scorer_version, suite_hash = manifest['version'], manifest['scorer_version'], digest(manifest)
    output = root / 'results' / version / condition if suite else root / 'results'
    result_path = output / f'{alias}-{round_id}.json'
    if result_path.exists():
        raise FileExistsError(f'preserving previous result: {result_path}')
    import psutil
    process = psutil.Process()
    stopped = threading.Event()
    peak = [0]

    def monitor():
        while not stopped.wait(.02):
            info = process.memory_info()
            peak[0] = max(peak[0], getattr(info, 'peak_wset', info.rss))
            if peak[0] > 8 * 1024**3:
                os._exit(78)

    threading.Thread(target=monitor, daemon=True).start()
    corpus_path = suite / f'{condition}-corpus.json' if suite else root / 'data/corpus.json'
    queries_path = suite / f'{condition}-queries.json' if suite else root / 'data/dev.json'
    corpus = json.loads(corpus_path.read_text(encoding='utf-8'))
    queries = json.loads(queries_path.read_text(encoding='utf-8'))
    documents = corpus['documents']
    chunks = chunk(documents)
    positions = {c['id']: i for i, c in enumerate(chunks)}
    usable = [q for q in queries if q['evidence']]
    if suite:
        lengths = {d['id']: len(d['text']) for d in documents}
        for q in usable:
            targets = [t for g in q['evidence'] for b in g['alternatives'] for t in b if t['doc_id'].startswith('L')]
            q['gold_crosses_chunk_boundary'] = any(t['start'] // 180 != (t['end'] - 1) // 180 for t in targets)
            q['gold_long_positions'] = sorted({('front', 'middle', 'back')[min(2, int(t['start'] * 3 / lengths[t['doc_id']]))]
                                               for t in targets})
    scores, timings, token_lengths = {}, [], []
    loading = building = 0
    index_bytes = 0
    spec = {'model': 'keyword-bm25-ko-bigram', 'revision': '1'}
    if alias != 'keyword':
        from ml.rag.models import Encoder, save_index
        start = time.perf_counter()
        encoder = Encoder(alias, root / 'models' / alias)
        loading = time.perf_counter() - start
        spec = encoder.spec
        start = time.perf_counter()
        vectors, token_lengths = encoder.encode([c['text'] for c in chunks])
        building = time.perf_counter() - start
        folder = root / 'indexes' / version / condition / alias if suite else root / 'indexes' / alias
        manifest = save_index(folder, chunks, vectors, spec, digest(corpus),
                              dict(dataset_version=version, condition=condition, suite_hash=suite_hash) if suite else None)
        from ai.app.services.rag_index import load_index
        _, restored_chunks, restored_vectors = load_index(folder, manifest)
        if chunks != restored_chunks or not np.array_equal(vectors, restored_vectors):
            raise ValueError('index round-trip mismatch')
        index_bytes = sum(p.stat().st_size for p in folder.iterdir())

    def search(q):
        start = time.perf_counter()
        if alias == 'keyword':
            values = keyword_scores(chunks, q['question'])
            embedding_end = start
        else:
            query_vector, lengths = encoder.encode([q['question']], query=True)
            token_lengths.extend(lengths)
            embedding_end = time.perf_counter()
            values = vectors @ query_vector[0]
        ranked = rank(chunks, values, 5)
        end = time.perf_counter()
        ranked = [{**c, 'score': float(values[positions[c['id']]])} for c in ranked]
        return ranked, {'embedding_ms': (embedding_end - start) * 1000,
                        'comparison_ms': (end - embedding_end) * 1000, 'total_ms': (end - start) * 1000}

    for q in usable:
        search(q)  # One untimed warm-up per question.
    for repeat in range(5):
        order = usable.copy()
        random.Random(repeat).shuffle(order)
        for q in order:
            ranking, timing = search(q)
            if q['id'] in scores and [c['id'] for c in scores[q['id']]] != [c['id'] for c in ranking]:
                raise ValueError('non-deterministic retrieval')
            scores[q['id']] = ranking
            timings.append({'query': q['id'], 'repeat': repeat, **timing})
    result = metrics(queries, scores)
    if suite and condition == 'A':
        legacy_queries = json.loads((suite / 'A-legacy-queries.json').read_text(encoding='utf-8'))
        legacy_result = metrics(legacy_queries, scores)
        if result['metrics'] != legacy_result['metrics']:
            raise ValueError('A legacy/interval scorer disagreement')
        reference = json.loads((root / 'results' / f'{alias}-2.json').read_text(encoding='utf-8'))
        if any(result['metrics'][key] != value for key, value in reference['metrics'].items()):
            raise ValueError('A differs from the preserved v1 reference')
        result['legacy_metrics'] = legacy_result['metrics']
        result['legacy_reference_matches'] = True
    result['slices'] = {}
    for field in ('kind', 'family', 'long_dependency_by_gold', 'gold_crosses_chunk_boundary'):
        for value in sorted({str(q[field]) for q in usable if field in q}):
            subset = [q for q in usable if str(q.get(field)) == value]
            result['slices'][f'{field}:{value}'] = metrics(subset, scores)
    for position in ('front', 'middle', 'back'):
        subset = [q for q in usable if position in q.get('gold_long_positions', [])]
        if subset:
            result['slices'][f'gold_position:{position}'] = metrics(subset, scores)
    result['query_metadata'] = [{key: q[key] for key in ('id', 'kind', 'family', 'long_dependency_by_gold',
                                                       'gold_crosses_chunk_boundary', 'gold_long_positions') if key in q}
                                for q in queries]
    result['ranked_chunks'] = {qid: [{key: c[key] for key in ('id', 'doc_id', 'start', 'end', 'score')}
                                    for c in ranking] for qid, ranking in scores.items()}
    result.update({'model': spec, 'alias': alias, 'round': round_id, 'dataset_hash': digest(corpus),
                   'dataset_version': version, 'scorer_version': scorer_version, 'condition': condition or 'original',
                   'suite_hash': suite_hash, 'scorer_hash': text_hash(Path('ml/rag/scoring.py').read_text(encoding='utf-8')),
                   'code_tree_hash': digest({str(p): p.read_text(encoding='utf-8') for p in Path('ml/rag').glob('*.py')}),
                   'queries_hash': digest(queries), 'chunks_hash': digest(chunks), 'samples': timings,
                   'loading_seconds': loading, 'document_embedding_seconds': building, 'index_bytes': index_bytes,
                   'max_input_tokens': max(token_lengths, default=0), 'peak_process_bytes': peak[0],
                   'python': platform.python_version(), 'platform': platform.platform(), 'threads': 8, 'dtype': 'float32',
                   'git_head': subprocess.check_output(['git', 'rev-parse', 'HEAD'], text=True).strip(),
                   'versions': {p: importlib.metadata.version(p) for p in ('torch', 'transformers', 'numpy', 'psutil')}})
    for name in ('embedding_ms', 'comparison_ms', 'total_ms'):
        values = [t[name] for t in timings]
        result[name] = {'p50': float(np.percentile(values, 50)), 'p95': float(np.percentile(values, 95)), 'n': len(values)}
    stopped.set()
    output.mkdir(parents=True, exist_ok=True)
    result_path.write_text(json.dumps(result, ensure_ascii=False, indent=2), encoding='utf-8', newline='\n')
    print(json.dumps({'alias': alias, 'condition': condition, 'round': round_id, 'metrics': result['metrics'],
                      'latency': result['total_ms'], 'peak_gib': peak[0] / 1024**3}), flush=True)


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('root', type=Path)
    parser.add_argument('model', choices=['keyword', 'e5', 'bge', 'kure'])
    parser.add_argument('--round', type=int, default=1)
    parser.add_argument('--suite', type=Path)
    parser.add_argument('--condition', choices=['A', 'B', 'C'])
    args = parser.parse_args()
    run(args.root, args.model, args.round, args.suite, args.condition)
