"""Approved chunk-v3 B/C experiment; no final-set or generation access."""
import argparse
import hashlib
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

from ml.rag.audit_v2 import audit
from ml.rag.chunk_diagnostics import annotate, feasible
from ml.rag.chunk_policy import POLICIES, VERSION, build_chunks, character_cost, select_candidates
from ml.rag.core import chunk, digest, keyword_scores, metrics, rank, text_hash


def read_build_metadata(folder, manifest):
    raw = (folder / 'build.json').read_bytes()
    if hashlib.sha256(raw).hexdigest() != manifest['build_file_sha256']:
        raise ValueError('cached build metadata checksum mismatch')
    return json.loads(raw)


def run(root, suite, output, alias, variant, condition, round_id, *, policies=POLICIES, version=VERSION,
        builder=build_chunks, statistics=None, baseline_results=None):
    if variant not in policies:
        raise ValueError('unapproved experiment policy')
    config = policies[variant]
    result_path = output / 'results' / variant / condition / f'{alias}-{round_id}.json'
    if result_path.exists():
        raise FileExistsError(f'preserving result: {result_path}')
    audit(suite)
    suite_manifest = json.loads((suite / 'suite-manifest.json').read_text(encoding='utf-8'))
    suite_hash = digest(suite_manifest)
    corpus = json.loads((suite / f'{condition}-corpus.json').read_text(encoding='utf-8'))
    queries = json.loads((suite / f'{condition}-queries.json').read_text(encoding='utf-8'))
    original_queries_hash = digest(queries)
    chunks, exceptions = builder(corpus['documents'], variant)
    baseline = chunk(corpus['documents'])
    code_hash = digest({str(p): p.read_text(encoding='utf-8') for p in Path('ml/rag').glob('*.py')})
    config_hash = digest(config)
    frozen = json.loads((output / 'experiment-manifest.json').read_text(encoding='utf-8'))
    if (frozen['experiment_version'] != version or frozen['code_tree_hash'] != code_hash
            or frozen['suite_hash'] != suite_hash or frozen['policies'][variant] != config):
        raise ValueError('frozen experiment mismatch')
    frozen_condition = frozen['conditions'][condition]
    if (frozen_condition['queries_hash'] != original_queries_hash or frozen_condition['dataset_hash'] != digest(corpus)
            or frozen_condition['policies'][variant]['chunks_hash'] != digest(chunks)):
        raise ValueError('frozen inputs mismatch')
    usable = [q for q in queries if q['evidence']]
    import psutil
    process, stopped, peak = psutil.Process(), threading.Event(), [0]

    def sample_memory():
        info = process.memory_info()
        peak[0] = max(peak[0], getattr(info, 'peak_wset', info.rss))
        if peak[0] > 8 * 1024**3:
            os._exit(78)

    def monitor():
        while not stopped.wait(.02):
            sample_memory()
    threading.Thread(target=monitor, daemon=True).start()
    try:
        spec = dict(model='keyword-bm25-ko-bigram', revision='1')
        loading = building = restoring = 0.0
        index_bytes, token_lengths, reused = 0, [], False
        index_hash, origin_building = digest(chunks), 0.0
        if alias != 'keyword':
            from ml.rag.models import Encoder, save_index
            from ai.app.services.rag_index import load_index
            start = time.perf_counter()
            encoder = Encoder(alias, root / 'models' / alias)
            loading = time.perf_counter() - start
            spec = encoder.spec
            index_policy = 'R0' if variant == 'D1' else variant
            folder = output / 'indexes' / index_policy / alias
            index_config = {**policies[index_policy], 'per_doc_cap': None}
            context = dict(experiment_version=version, dataset_version=suite_manifest['version'],
                           suite_hash=suite_hash, code_tree_hash=code_hash, **index_config)
            if (folder / 'manifest.json').exists():
                manifest = json.loads((folder / 'manifest.json').read_text(encoding='utf-8'))
                if manifest['context'] != context or manifest['chunk_hash'] != digest(chunks) or manifest['dataset_hash'] != digest(corpus):
                    raise ValueError('cached index context mismatch; preserve and use a new output directory')
                for key, value in spec.items():
                    if manifest.get(key) != value:
                        raise ValueError(f'cached model mismatch: {key}')
                start = time.perf_counter()
                _, restored_chunks, vectors = load_index(folder, {**spec, 'distance': 'cosine'})
                restoring = time.perf_counter() - start
                if chunks != restored_chunks:
                    raise ValueError('cached chunk mismatch')
                reused = True
            else:
                if folder.exists():
                    raise ValueError('incomplete index directory; preserve and use a new output directory')
                start = time.perf_counter()
                vectors, lengths = encoder.encode([c['text'] for c in chunks])
                building = time.perf_counter() - start
                manifest = save_index(folder, chunks, vectors, spec, digest(corpus), context)
                # Keep build metadata outside the immutable index manifest.
                (folder / 'build.json').write_text(json.dumps(dict(max_tokens=max(lengths),
                    document_embedding_seconds=building)), encoding='utf-8')
                manifest['build_file_sha256'] = hashlib.sha256((folder / 'build.json').read_bytes()).hexdigest()
                (folder / 'manifest.json').write_text(json.dumps(manifest,indent=2,sort_keys=True),encoding='utf-8')
                _, restored_chunks, restored_vectors = load_index(folder, manifest)
                if chunks != restored_chunks or not np.array_equal(vectors, restored_vectors):
                    raise ValueError('index round-trip mismatch')
            build_metadata = read_build_metadata(folder,manifest)
            origin_building = build_metadata['document_embedding_seconds']
            token_lengths.append(build_metadata['max_tokens'])
            index_hash = digest(manifest)
            index_bytes = sum(p.stat().st_size for p in folder.iterdir())
        positions = {c['id']: i for i, c in enumerate(chunks)}

        def search(q):
            start = time.perf_counter()
            if alias == 'keyword':
                values = keyword_scores(chunks, q['question'])
                embedded = start
            else:
                vector, lengths = encoder.encode([q['question']], query=True)
                token_lengths.extend(lengths)
                embedded = time.perf_counter()
                values = vectors @ vector[0]
            ordered = rank(chunks, values, len(chunks))
            selected, skipped = select_candidates(ordered, 5, config['per_doc_cap'])
            end = time.perf_counter()
            annotated = [{**c, 'score': float(values[positions[c['id']]])} for c in ordered]
            by_id = {c['id']: c for c in annotated}
            return [by_id[c['id']] for c in selected], dict(embedding_ms=(embedded-start)*1000,
                comparison_ms=(end-embedded)*1000, total_ms=(end-start)*1000), annotated, [c['id'] for c in skipped]

        for q in usable:
            search(q)
        rankings, candidates, skipped_by_query, samples = {}, {}, {}, []
        for repeat in range(5):
            order = usable.copy()
            random.Random(repeat).shuffle(order)
            for q in order:
                selected, timing, ordered, skipped = search(q)
                if q['id'] in rankings and ([c['id'] for c in rankings[q['id']]] != [c['id'] for c in selected] or
                        [c['id'] for c in candidates[q['id']]] != [c['id'] for c in ordered]):
                    raise ValueError('non-deterministic ranking')
                rankings[q['id']], candidates[q['id']], skipped_by_query[q['id']] = selected, ordered, skipped
                samples.append(dict(query=q['id'], repeat=repeat, **timing))
        result = metrics(queries, rankings)
        if baseline_results and variant in ('R0','S1','O1'):
            previous=json.loads((baseline_results/variant/condition/f'{alias}-1.json').read_text(encoding='utf-8'))
            if result['metrics'] != previous['metrics'] or any(
                    [c['id'] for c in rankings[qid]] != [c['id'] for c in prior]
                    for qid,prior in previous['ranked_chunks'].items()):
                raise ValueError('control quality/ranks differ from preserved v3')
            result['v3_reference_matches'] = True
        if variant == 'R0':
            reference = json.loads((root / 'results/dev-v2' / condition / f'{alias}-2.json').read_text(encoding='utf-8'))
            if result['metrics'] != reference['metrics'] or any(
                    [c['id'] for c in rankings[qid]] != [c['id'] for c in previous]
                    for qid, previous in reference['ranked_chunks'].items()):
                raise ValueError('R0 differs from preserved v2 results')
            result['v2_reference_matches'] = True
        if variant == 'D1':
            reference = json.loads((root / 'results/dev-v2' / condition / f'{alias}-2.json').read_text(encoding='utf-8'))
            if any([c['id'] for c in candidates[qid][:5]] != [c['id'] for c in previous]
                   for qid, previous in reference['ranked_chunks'].items()):
                raise ValueError('D1 unfiltered ranks differ from preserved R0')
            result['raw_reference_matches'] = True
        # All gold-dependent diagnostics run after the timed searches.
        result['diagnostics'], result['slices'] = {}, {}
        for q in usable:
            annotate(q, chunks, baseline)
            q['reachable_at_5'] = feasible(q, chunks, 5, config['per_doc_cap'])
            q['reachable_at_5_without_cap'] = feasible(q, chunks, 5)
            result['diagnostics'][q['id']] = dict(reachable_at_5=q['reachable_at_5'],
                reachable_at_5_without_cap=q['reachable_at_5_without_cap'],
                costs={str(k): character_cost(rankings[q['id']][:k]) for k in (1,3,5)},
                selected_ids=[c['id'] for c in rankings[q['id']]], skipped_ids=skipped_by_query[q['id']])
        fields = ('kind','family','long_dependency_by_gold','fixed_boundary_group','current_boundary_group',
                  'single_document_alternative','multiple_document_alternative','same_document_multiple_ranges','reachable_at_5')
        for field in fields:
            for value in sorted({str(q[field]) for q in usable if field in q}):
                subset = [q for q in usable if str(q.get(field)) == value]
                result['slices'][f'{field}:{value}'] = metrics(subset, rankings)
        result['query_metadata'] = [{key: q[key] for key in ('id', *fields) if key in q} for q in queries]
        if statistics:
            overlap_data = statistics(corpus['documents'],variant)
            if overlap_data != frozen_condition['policies'][variant]['overlap_statistics']:
                raise ValueError('frozen overlap statistics mismatch')
            result['overlap_statistics'] = overlap_data
        if [q['id'] for q in usable if q['fixed_boundary_group']] != frozen_condition['fixed_boundary_ids']:
            raise ValueError('fixed diagnostic group changed')
        keys = ('id','doc_id','start','end','score')
        result['ranked_chunks'] = {qid: [{k:c[k] for k in keys} for c in cs] for qid,cs in rankings.items()}
        result['candidate_rankings'] = {qid: [{k:c[k] for k in keys} for c in cs] for qid,cs in candidates.items()}
        result.update(dict(model=spec, alias=alias, round=round_id, condition=condition,
            split=suite_manifest.get('split', 'dev'), dataset_version=suite_manifest['version'], scorer_version=suite_manifest['scorer_version'],
            experiment_version=version, experiment_variant=variant, **config, config_hash=config_hash,
            dataset_hash=digest(corpus), queries_hash=original_queries_hash, chunks_hash=digest(chunks),
            suite_hash=suite_hash, scorer_hash=text_hash(Path('ml/rag/scoring.py').read_text(encoding='utf-8')),
            code_tree_hash=code_hash, index_hash=index_hash, index_reused=reused,
            experiment_manifest_hash=digest(frozen), approval_hash=frozen['approval_sha256'],
            candidate_count=len(chunks), chunk_count=len(chunks),
            chunk_lengths={name: float(fn([len(c['text']) for c in chunks])) for name,fn in
                           [('min',np.min),('median',np.median),('max',np.max)]},
            sentence_fallbacks=exceptions, samples=samples, loading_seconds=loading,
            document_embedding_seconds=building, index_original_build_seconds=origin_building,
            index_loading_seconds=restoring, index_bytes=index_bytes, max_input_tokens=max(token_lengths,default=0),
            python=platform.python_version(), platform=platform.platform(), threads=8, dtype='float32',
            git_head=subprocess.check_output(['git','rev-parse','HEAD'],text=True).strip(),
            versions={p:importlib.metadata.version(p) for p in ('torch','transformers','numpy','psutil')}))
        for name in ('embedding_ms','comparison_ms','total_ms'):
            values = [t[name] for t in samples]
            result[name] = dict(p50=float(np.percentile(values,50)),p95=float(np.percentile(values,95)),n=len(values))
        sample_memory()
        result['peak_process_bytes'] = peak[0]
        result_path.parent.mkdir(parents=True,exist_ok=True)
        with result_path.open('x',encoding='utf-8',newline='\n') as file:
            json.dump(result,file,ensure_ascii=False,indent=2)
        print(json.dumps(dict(variant=variant,condition=condition,alias=alias,round=round_id,
            metrics=result['metrics'],latency=result['total_ms'],chunks=len(chunks))),flush=True)
    finally:
        stopped.set()


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('model',choices=['keyword','e5','bge','kure'])
    parser.add_argument('variant',choices=POLICIES)
    parser.add_argument('condition',choices=['B','C'])
    parser.add_argument('--round',type=int,required=True)
    parser.add_argument('--root',type=Path,default=Path('plans/rag-artifacts'))
    parser.add_argument('--suite',type=Path,default=Path('plans/rag-artifacts-v2/data-reviewed'))
    parser.add_argument('--output',type=Path,default=Path('plans/rag-artifacts-v3'))
    args = parser.parse_args()
    run(args.root,args.suite,args.output,args.model,args.variant,args.condition,args.round)
