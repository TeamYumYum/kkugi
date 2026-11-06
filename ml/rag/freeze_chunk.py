"""Freeze approved inputs and diagnostic groups before the 64 measured runs."""
import argparse
import hashlib
import json
import shutil
from pathlib import Path

from ml.rag.audit_v2 import audit
from ml.rag.chunk_diagnostics import annotate, feasible
from ml.rag.chunk_policy import POLICIES, VERSION, build_chunks
from ml.rag.core import digest


def code_hash():
    return digest({str(p): p.read_text(encoding='utf-8') for p in Path('ml/rag').glob('*.py')})


def verify_protected(path):
    protected = json.loads(path.read_text(encoding='utf-8'))
    for name, expected in protected.items():
        if hashlib.sha256(Path(name).read_bytes()).hexdigest() != expected:
            raise ValueError(f'protected file changed: {name}')
    return protected


def freeze(suite, output, approval, protected, *, policies=POLICIES, version=VERSION,
           builder=build_chunks, statistics=None, baseline_results=None):
    audit(suite)
    verify_protected(protected)
    path = output / 'experiment-manifest.json'
    if path.exists():
        raise FileExistsError('preserving frozen experiment manifest')
    folders = [Path('plans/rag-venv'), *[p for p in Path('plans').glob('rag-artifacts*') if p.is_dir()]]
    if output.exists() and output not in folders:
        folders.append(output)
    used = sum(p.stat().st_size for f in folders for p in f.rglob('*') if p.is_file())
    # Conservative additional output reserve, not a new budget or a space cleanup.
    reserve = 256 * 1024**2
    if used + reserve > 16 * 1024**3 or shutil.disk_usage(output.parent).free < reserve:
        raise ValueError('insufficient approved disk budget')
    suite_manifest = json.loads((suite / 'suite-manifest.json').read_text(encoding='utf-8'))
    variants = list(policies)
    manifest = dict(experiment_version=version, policies=policies, code_tree_hash=code_hash(),
        suite_hash=digest(suite_manifest), scorer_hash=hashlib.sha256(Path('ml/rag/scoring.py').read_bytes()).hexdigest(),
        approval_sha256=hashlib.sha256(approval.read_bytes()).hexdigest(),
        protected_sha256=hashlib.sha256(protected.read_bytes()).hexdigest(),
        initial_experiment_bytes=used, additional_reserve_bytes=reserve,
        execution_order=dict(round_1=dict(variants=variants,models=['keyword','e5','bge','kure'],conditions=['B','C']),
                             round_2=dict(variants=list(reversed(variants)),models=['kure','bge','e5','keyword'],conditions=['C','B'])),
        conditions={})
    for condition in suite_manifest.get('conditions', ('B','C')):
        corpus = json.loads((suite / f'{condition}-corpus.json').read_text(encoding='utf-8'))
        queries = json.loads((suite / f'{condition}-queries.json').read_text(encoding='utf-8'))
        base = build_chunks(corpus['documents'],'R0')[0]
        for q in queries:
            if q['evidence']:
                annotate(q,base,base)
        item = dict(dataset_hash=digest(corpus), fixed_boundary_ids=[q['id'] for q in queries if q.get('fixed_boundary_group')],
                    queries_hash=digest(json.loads((suite / f'{condition}-queries.json').read_text(encoding='utf-8'))),
                    query_groups=[{k:q[k] for k in ('id','kind','family','long_dependency_by_gold',
                        'single_document_alternative','multiple_document_alternative','same_document_multiple_ranges') if k in q} for q in queries], policies={})
        for variant,config in policies.items():
            chunks,exceptions = builder(corpus['documents'],variant)
            item['policies'][variant] = dict(chunks_hash=digest(chunks), chunk_count=len(chunks), sentence_fallbacks=exceptions,
                unreachable_ids=[q['id'] for q in queries if q['evidence'] and not feasible(q,chunks,5,config['per_doc_cap'])])
            if statistics:
                item['policies'][variant]['overlap_statistics'] = statistics(corpus['documents'],variant)
            if baseline_results and variant in ('R0','S1','O1'):
                for alias in ('keyword','e5','bge','kure'):
                    previous=json.loads((baseline_results/variant/condition/f'{alias}-1.json').read_text(encoding='utf-8'))
                    if previous['chunks_hash'] != digest(chunks):
                        raise ValueError('control chunks differ from preserved v3')
        manifest['conditions'][condition] = item
    output.mkdir(parents=True,exist_ok=True)
    path.write_text(json.dumps(manifest,ensure_ascii=False,indent=2),encoding='utf-8',newline='\n')
    print(json.dumps(dict(version=version,disk_gib=used/1024**3,conditions=manifest['conditions']),ensure_ascii=False))


if __name__ == '__main__':
    parser=argparse.ArgumentParser()
    parser.add_argument('--suite',type=Path,default=Path('plans/rag-artifacts-v2/data-reviewed'))
    parser.add_argument('--output',type=Path,default=Path('plans/rag-artifacts-v3'))
    parser.add_argument('--approval',type=Path,default=Path('plans/S15P31E101-445-chunk-v3-draft.md'))
    parser.add_argument('--protected',type=Path,default=Path('plans/chunk-v3-protected.json'))
    args=parser.parse_args()
    freeze(args.suite,args.output,args.approval,args.protected)
