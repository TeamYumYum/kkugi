"""Verify the runtime without importing historical rule-based experiments."""
import hashlib
import json
from pathlib import Path

from ..errors import ChatFailure

REQUIRED = {'pipeline.py', 'direct/__init__.py', 'direct/engine.py', 'direct/embedding.py',
            'direct/response.py', 'direct/source_proof.py', 'direct/label_proof.py', 'direct/verification.py', 'direct/integrity.py',
            'direct/observation_checks.py', 'direct/counter_checks.py', 'direct/interval_checks.py',
            '../services/claude_service.py', '../services/rag_output.py', '../server_config.py', 'errors.py', 'provider.py'}


def pipeline_version():
    directory = Path(__file__).resolve().parents[1]
    try:
        manifest = json.loads((directory/'manifest.json').read_bytes())
        if not isinstance(manifest, dict) or not REQUIRED.issubset(manifest):
            raise ValueError('incomplete manifest')
        for name in REQUIRED:
            source = (directory/name).read_text(encoding='utf8').encode()
            if hashlib.sha256(source).hexdigest() != manifest[name]:
                raise ValueError('runtime integrity')
        return 's5-' + hashlib.sha256(json.dumps(manifest, sort_keys=True).encode()).hexdigest()[:24]
    except (OSError, ValueError, TypeError, KeyError):
        raise ChatFailure('RAG_NOT_READY') from None
