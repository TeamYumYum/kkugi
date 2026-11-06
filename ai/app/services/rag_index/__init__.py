"""Read-only offline index validation. Call explicitly; never affects AI startup."""
import hashlib
import json
from pathlib import Path

import numpy as np


def load_index(folder, expected):
    folder = Path(folder)
    manifest = json.loads((folder / 'manifest.json').read_text(encoding='utf-8'))
    for key in ('model', 'revision', 'dimension', 'pooling', 'query_prefix', 'passage_prefix', 'distance'):
        if manifest.get(key) != expected.get(key) or key not in manifest:
            raise ValueError(f'index configuration mismatch: {key}')
    for name in ('chunks.json', 'vectors.npy'):
        if hashlib.sha256((folder / name).read_bytes()).hexdigest() != manifest['files'][name]:
            raise ValueError(f'index checksum mismatch: {name}')
    chunks = json.loads((folder / 'chunks.json').read_text(encoding='utf-8'))
    vectors = np.load(folder / 'vectors.npy', allow_pickle=False)
    if vectors.shape != (len(chunks), manifest['dimension']) or not np.isfinite(vectors).all():
        raise ValueError('invalid vectors')
    if len({c['id'] for c in chunks}) != len(chunks):
        raise ValueError('duplicate chunk ID')
    if len(chunks) and not np.allclose(np.linalg.norm(vectors, axis=1), 1, atol=1e-5):
        raise ValueError('vectors must be normalized')
    vectors.flags.writeable = False
    return manifest, chunks, vectors


def try_load_index(folder, expected):
    try:
        return load_index(folder, expected), None
    except (OSError, ValueError, KeyError, TypeError) as error:
        return None, type(error).__name__
