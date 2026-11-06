"""Check frozen suite identities and gold ranges without running retrieval."""
import argparse
import hashlib
import json
from pathlib import Path

from ml.rag.core import chunk, text_hash
from ml.rag.scoring import group_covered


def audit(suite):
    manifest = json.loads((suite / 'suite-manifest.json').read_text(encoding='utf-8'))
    for name, expected in manifest['files'].items():
        if text_hash((suite / name).read_text(encoding='utf-8')) != expected:
            raise ValueError(f'suite checksum mismatch: {name}')
    sources = json.loads((suite / 'source-manifest.json').read_text(encoding='utf-8'))
    result = {}
    for condition in manifest.get('conditions', 'ABC'):
        docs = json.loads((suite / f'{condition}-corpus.json').read_text(encoding='utf-8'))['documents']
        queries = json.loads((suite / f'{condition}-queries.json').read_text(encoding='utf-8'))
        lookup, chunks = {d['id']: d for d in docs}, chunk(docs)
        if len({q['id'] for q in queries}) != len(queries):
            raise ValueError('duplicate query')
        for query in queries:
            for group in query['evidence']:
                for bundle in group['alternatives']:
                    for target in bundle:
                        doc = lookup[target['doc_id']]
                        if target['document_hash'] != text_hash(doc['text']) or any(
                                target[k] != doc[k] for k in ('source_id', 'source_hash')):
                            raise ValueError('gold identity mismatch')
                        if not 0 <= target['start'] < target['end'] <= len(doc['text']):
                            raise ValueError('gold interval out of bounds')
                        for origin in target['source_refs']:
                            source = sources.get(origin['source_id'])
                            if not source:
                                raise ValueError('missing frozen source')
                            if (origin['source_hash'] != source['sha256'] or
                                           text_hash(source['text']) != source['sha256'] or
                                           not 0 <= origin['start'] < origin['end'] <= len(source['text'])):
                                raise ValueError('source reference mismatch')
                if not group_covered(chunks, group):
                    raise ValueError(f'unreachable gold: {query["id"]}')
        result[condition] = dict(documents=len(docs), chunks=len(chunks), queries=len(queries),
                                 answerable=sum(bool(q['evidence']) for q in queries))
    return result


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('suite', type=Path)
    parser.add_argument('--protected', type=Path)
    args = parser.parse_args()
    if args.protected:
        for name, expected in json.loads(args.protected.read_text(encoding='utf-8')).items():
            if hashlib.sha256(Path(name).read_bytes()).hexdigest() != expected:
                raise ValueError(f'protected file changed: {name}')
    print(json.dumps(audit(args.suite)))
