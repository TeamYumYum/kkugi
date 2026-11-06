import hashlib
import json

import numpy as np

from ai.app.services.rag_index import load_index, try_load_index


def test_t4_mismatch_and_missing_artifacts_are_local_and_read_only(tmp_path):
    vectors = tmp_path / 'vectors.npy'
    np.save(vectors, np.array([[1., 0.]], dtype=np.float32))
    chunks = tmp_path / 'chunks.json'
    chunks.write_text('[{"id":"fixture"}]', encoding='utf-8')
    manifest = dict(model='fixture', revision='r1', dimension=2, pooling='cls', query_prefix='', passage_prefix='', distance='cosine')
    manifest['files'] = {p.name: hashlib.sha256(p.read_bytes()).hexdigest() for p in (vectors, chunks)}
    (tmp_path / 'manifest.json').write_text(json.dumps(manifest), encoding='utf-8')
    before = {p.name: p.read_bytes() for p in tmp_path.iterdir()}
    assert load_index(tmp_path, manifest)[2].shape == (1, 2)
    for changed in ({'revision': 'r2'}, {'dimension': 3}):
        result, error = try_load_index(tmp_path, {**manifest, **changed})
        assert result is None and error == 'ValueError'
    assert {p.name: p.read_bytes() for p in tmp_path.iterdir()} == before
    assert try_load_index(tmp_path / 'missing', manifest)[0] is None
    from fastapi.testclient import TestClient
    from app.main import app
    with TestClient(app) as client:
        assert client.get('/ai/health').status_code == 200
        assert client.post('/ai/chat').status_code == 501
