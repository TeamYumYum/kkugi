"""NumPy-only index serialization, independent of model execution libraries."""
import hashlib
import importlib.metadata
import json
from pathlib import Path

import numpy as np

from ml.rag.core import digest


def package_version(package):
    try:
        return importlib.metadata.version(package)
    except importlib.metadata.PackageNotFoundError:
        return 'not-installed'


def save_index(folder, chunks, vectors, spec, dataset_hash, context=None):
    folder = Path(folder)
    folder.mkdir(parents=True, exist_ok=True)
    (folder / 'chunks.json').write_text(json.dumps(chunks, ensure_ascii=False, sort_keys=True), encoding='utf-8')
    np.save(folder / 'vectors.npy', vectors, allow_pickle=False)
    files = {name: hashlib.sha256((folder / name).read_bytes()).hexdigest() for name in ('chunks.json', 'vectors.npy')}
    manifest = {**spec, 'distance': 'cosine', 'format': 1, 'dataset_hash': dataset_hash,
                'versions': {p: package_version(p) for p in ('numpy', 'torch', 'transformers')},
                'chunk_hash': digest(chunks), 'chunk_size': 180, 'overlap': 0, 'files': files}
    if context:
        manifest['context'] = context
        manifest['chunk_size'] = context.get('chunk_size', 180)
        manifest['overlap'] = context.get('overlap', 0)
    (folder / 'manifest.json').write_text(json.dumps(manifest, indent=2, sort_keys=True), encoding='utf-8')
    return manifest
