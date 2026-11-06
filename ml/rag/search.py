"""Read-only local query CLI; index configuration must match the encoder."""
import argparse
import json
from pathlib import Path

from ai.app.services.rag_index import load_index
from ml.rag.core import rank
from ml.rag.models import Encoder

if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('root', type=Path)
    parser.add_argument('model', choices=['e5', 'bge', 'kure'])
    parser.add_argument('query')
    parser.add_argument('-k', type=int, default=5)
    args = parser.parse_args()
    encoder = Encoder(args.model, args.root / 'models' / args.model)
    _, chunks, vectors = load_index(args.root / 'indexes' / args.model, {**encoder.spec, 'distance': 'cosine'})
    query, _ = encoder.encode([args.query], query=True)
    selected = rank(chunks, vectors @ query[0], args.k)
    print(json.dumps([{key: c[key] for key in ('doc_id', 'text', 'source_url', 'source_start', 'source_end')}
                      for c in selected], ensure_ascii=False, indent=2))
