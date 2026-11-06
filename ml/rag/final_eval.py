"""Frozen two-candidate held-out retrieval check; never tune from its results."""
import argparse
import copy
import hashlib
import json
import re
from pathlib import Path

from ml.rag.audit_v2 import audit
from ml.rag.combined_policy import POLICIES, build_chunks, overlap_statistics
from ml.rag.core import digest, text_hash
from ml.rag.freeze_chunk import code_hash, freeze, verify_protected
from ml.rag.prepare_v2 import make_resolver
from ml.rag.run_chunk import run

VERSION = 'final-v1'
PAIRS = [('kure', 'O1'), ('keyword', 'SO')]
FINAL_SHA = '9ea984f9132264fad36e4580875f0b923ddf2b1d9e1dbd218832dc32f79105b2'


def read(path):
    return json.loads(path.read_text(encoding='utf-8'))


def write(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open('x', encoding='utf-8', newline='\n') as file:
        json.dump(value, file, ensure_ascii=False, indent=2)


def catalog(suite):
    """Compile all short-document equivalents without reading held-out queries."""
    audit(suite)
    docs = read(suite / 'B-corpus.json')['documents']
    paragraphs = {}
    for doc in docs:
        if doc['id'].startswith('L'):
            start = 0
            for i, text in enumerate(doc['text'].split('\n\n'), 1):
                paragraphs[f"{doc['id']}.P{i:02}"] = dict(doc_id=doc['id'], start=start, text=text,
                    sentences=list(re.finditer(r'[^.!?]+[.!?](?:\s+|$)', text)))
                start += len(text) + 2
    resolve = make_resolver(docs, paragraphs, read(suite / 'source-manifest.json'))
    return {doc['id']: resolve(doc['id']) for doc in docs if doc['id'].startswith('D')}


def convert(queries, evidence_catalog):
    result = copy.deepcopy(queries)
    for q in result:
        for i, group in enumerate(q['evidence'], 1):
            group['alternatives'] = [bundle for did in group['support_docs'] for bundle in evidence_catalog[did]]
            group['evidence_id'] = f"{q['id']}:G{i}"
        q['family'] = 'legacy:' + q['id']
    return result


def seal(suite, legacy, output, approval):
    """Seal settings and full evidence catalog before the first held-out read."""
    if output.exists():
        raise FileExistsError('preserving sealed final experiment')
    if hashlib.sha256((legacy / 'final.json').read_bytes()).hexdigest() != FINAL_SHA:
        raise ValueError('held-out file changed')
    evidence_catalog = catalog(suite)
    if convert(read(legacy / 'dev.json'), evidence_catalog) != read(suite / 'B-queries.json'):
        raise ValueError('catalog differs from approved development conversion')
    protected = {}
    for folder in ('rag-artifacts', 'rag-artifacts-v2', 'rag-artifacts-v3', 'rag-artifacts-v4'):
        for path in (Path('plans') / folder).rglob('*'):
            if path.is_file() and 'models' not in path.parts:
                protected[str(path)] = hashlib.sha256(path.read_bytes()).hexdigest()
    write(output / 'protected.json', protected)
    protocol = dict(version=VERSION, split='final', pairs=PAIRS,
        policies={v: POLICIES[v] for _, v in PAIRS}, code_tree_hash=code_hash(),
        final_sha256=FINAL_SHA, catalog=evidence_catalog,
        development_suite_hash=digest(read(suite / 'suite-manifest.json')),
        corpus_hash=digest(read(suite / 'B-corpus.json')),
        approval_sha256=hashlib.sha256(approval.read_bytes()).hexdigest(),
        execution_order=[dict(alias=a, variant=v, round=r) for r, pairs in
                         ((1, PAIRS), (2, list(reversed(PAIRS)))) for a, v in pairs])
    write(output / 'protocol.json', protocol)
    print(json.dumps(dict(sealed=True, protected=len(protected), catalog_documents=len(evidence_catalog))))


def check(output):
    protocol = read(output / 'protocol.json')
    if protocol['code_tree_hash'] != code_hash() or protocol['pairs'] != [list(p) for p in PAIRS]:
        raise ValueError('sealed protocol/code mismatch')
    verify_protected(output / 'protected.json')
    return protocol


def prepare(suite, legacy, output, approval):
    protocol = check(output)
    if hashlib.sha256(approval.read_bytes()).hexdigest() != protocol['approval_sha256']:
        raise ValueError('approval changed after sealing')
    if digest(read(suite / 'suite-manifest.json')) != protocol['development_suite_hash']:
        raise ValueError('development suite changed')
    raw = (legacy / 'final.json').read_bytes()
    if hashlib.sha256(raw).hexdigest() != protocol['final_sha256']:
        raise ValueError('held-out checksum mismatch')
    original = json.loads(raw)  # First content read: only after protocol/review freeze.
    if len(original) != 10 or len({q['id'] for q in original}) != 10:
        raise ValueError('expected ten unique held-out questions')
    destination = output / 'suite'
    corpus = read(suite / 'B-corpus.json')
    if digest(corpus) != protocol['corpus_hash']:
        raise ValueError('corpus changed')
    write(destination / 'F-corpus.json', corpus)
    write(destination / 'F-queries.json', convert(original, protocol['catalog']))
    write(destination / 'source-manifest.json', read(suite / 'source-manifest.json'))
    manifest = dict(version=VERSION, split='final', scorer_version='grounding-v2', conditions=['F'],
        protocol_hash=digest(protocol), files={p.name: text_hash(p.read_text(encoding='utf-8'))
                                             for p in destination.glob('*.json')})
    write(destination / 'suite-manifest.json', manifest)
    freeze(destination, output, approval, output / 'protected.json', policies=protocol['policies'],
           version=VERSION, builder=build_chunks, statistics=overlap_statistics)
    # Generic freeze's default order describes four-model development comparisons.
    path = output / 'experiment-manifest.json'
    frozen = read(path)
    frozen['execution_order'] = protocol['execution_order']
    frozen['protocol_hash'] = digest(protocol)
    path.write_text(json.dumps(frozen, ensure_ascii=False, indent=2), encoding='utf-8')


def execute(root, output, step):
    protocol = check(output)
    if read(output / 'experiment-manifest.json')['protocol_hash'] != digest(protocol):
        raise ValueError('protocol binding mismatch')
    if step not in range(4):
        raise ValueError('unapproved execution step')
    for item in protocol['execution_order'][:step]:
        if not (output / 'results' / item['variant'] / 'F' / f"{item['alias']}-{item['round']}.json").exists():
            raise ValueError('execution order mismatch')
    item = protocol['execution_order'][step]
    run(root, output / 'suite', output, item['alias'], item['variant'], 'F', item['round'],
        policies=protocol['policies'], version=VERSION, builder=build_chunks, statistics=overlap_statistics)


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('action', choices=['seal', 'prepare', 'run'])
    parser.add_argument('--step', type=int)
    parser.add_argument('--root', type=Path, default=Path('plans/rag-artifacts'))
    parser.add_argument('--suite', type=Path, default=Path('plans/rag-artifacts-v2/data-reviewed'))
    parser.add_argument('--output', type=Path, default=Path('plans/rag-artifacts-final-v1'))
    parser.add_argument('--approval', type=Path, default=Path('plans/S15P31E101-445.md'))
    args = parser.parse_args()
    if args.action == 'seal':
        seal(args.suite, args.root / 'data', args.output, args.approval)
    elif args.action == 'prepare':
        prepare(args.suite, args.root / 'data', args.output, args.approval)
    else:
        execute(args.root, args.output, args.step)
