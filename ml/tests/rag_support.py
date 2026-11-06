"""Read-only historical evidence and disposable mock execution support.

The private archive is mandatory, byte pinned, and never installed in the live
authorization registry. Historical path aliases are used only by this auditor.
Production verify() continues to reject relocated live bundles.
"""
import argparse
import hashlib
import json
import os
import tempfile
import io
import zipfile
from contextlib import ExitStack
from dataclasses import replace
from pathlib import Path
from unittest.mock import patch
from urllib.parse import urlsplit

import httpx

from ai.app.services.openai_service import MODEL
from ml.rag_generation import run_openai as old

ROOT = Path(__file__).resolve().parents[2]
FIXTURES = Path(__file__).parent / 'fixtures/rag'


def sha(path):
    return hashlib.sha256(Path(path).read_bytes()).hexdigest()


def archive_root():
    value = os.environ.get('RAG_TEST_ARCHIVE')
    if not value:
        raise ValueError('RAG_TEST_ARCHIVE is required; see ml/tests/README.md')
    return Path(value).resolve(strict=True)


def checked_file(root, relative):
    # Reject traversal and symlink escapes on both Windows and Linux.
    if '\\' in relative or ':' in relative:
        raise ValueError('unsafe_archive_path')
    path = (root / relative).resolve(strict=True)
    if not path.is_relative_to(root) or not path.is_file():
        raise ValueError('unsafe_archive_path')
    return path


def verify_archive(root=None):
    root = archive_root() if root is None else Path(root).resolve(strict=True)
    manifest = json.loads((FIXTURES / 'archive-manifest.json').read_bytes())
    for relative, expected in manifest['files'].items():
        if sha(checked_file(root, relative)) != expected:
            raise ValueError('historical_archive_changed: ' + relative)
    return root


def unpack_archive(raw, destination):
    manifest = json.loads((FIXTURES / 'archive-manifest.json').read_bytes())
    if hashlib.sha256(raw).hexdigest() != manifest['zip_sha256']:
        raise ValueError('historical_zip_changed')
    with zipfile.ZipFile(io.BytesIO(raw)) as bundle:
        if sorted(bundle.namelist()) != sorted(manifest['files']):
            raise ValueError('historical_zip_members_changed')
        contents = {name: bundle.read(name) for name in manifest['files']}
    if any(hashlib.sha256(raw).hexdigest() != manifest['files'][name] for name, raw in contents.items()):
        raise ValueError('historical_archive_changed')
    destination = Path(destination).resolve()
    # Validate every target before writing, and never use ZipFile.extract().
    for name, raw in contents.items():
        target = (destination / name).resolve()
        if not target.is_relative_to(destination) or (target.exists() and target.read_bytes() != raw):
            raise ValueError('refusing_to_overwrite_archive')
    for name, raw in contents.items():
        target = destination / name
        target.parent.mkdir(parents=True, exist_ok=True)
        if not target.exists():
            with target.open('xb') as stream:
                stream.write(raw)
    return verify_archive(destination)


def fetch_ci_archive(transport=None):
    """Download only this project's registered Secure File, before pytest guards."""
    target = Path(os.environ['RAG_TEST_ARCHIVE']).resolve()
    if target.exists():
        return verify_archive(target)
    file_id = os.environ.get('RAG_TEST_SECURE_FILE_ID', '')
    project = os.environ.get('CI_PROJECT_ID', '')
    api = os.environ.get('CI_API_V4_URL', '')
    server = os.environ.get('CI_SERVER_URL', '')
    token = os.environ.get('CI_JOB_TOKEN', '')
    endpoint, origin = urlsplit(api), urlsplit(server)
    if (not file_id.isdecimal() or not project.isdecimal() or not token
            or endpoint.scheme != 'https' or endpoint.netloc != origin.netloc
            or endpoint.path != '/api/v4' or endpoint.query or endpoint.fragment
            or endpoint.username or endpoint.password):
        raise ValueError('CI Secure File setup required; see ml/tests/README.md')
    url = f'{api}/projects/{project}/secure_files/{file_id}/download'
    # Redirects never receive the job token. Neither credentials nor response bodies are logged.
    with httpx.Client(transport=transport, follow_redirects=False, timeout=60) as client:
        result = client.get(url, headers={'JOB-TOKEN': token})
    if result.status_code != 200:
        raise ValueError(f'CI Secure File download failed: HTTP {result.status_code}')
    return unpack_archive(result.content, target)


def stage(root, destination):
    """Explicitly stage byte-identical inputs; refuse to overwrite other data."""
    root = verify_archive(root)
    destination = Path(destination).resolve(strict=True)
    copies = []
    for relative in json.loads((FIXTURES / 'archive-manifest.json').read_bytes())['files']:
        if not relative.startswith('inputs/plans/'):
            continue
        source = checked_file(root, relative)
        target = destination / relative.removeprefix('inputs/')
        if not target.resolve().is_relative_to(destination):
            raise ValueError('unsafe_stage_path')
        if target.exists() and target.read_bytes() != source.read_bytes():
            raise ValueError('refusing_to_overwrite: ' + str(target))
        copies.append((source, target))
    # Check all collisions before writing anything. Never copy registry/bindings.
    for source, target in copies:
        target.parent.mkdir(parents=True, exist_ok=True)
        if not target.exists():
            with target.open('xb') as stream:
                stream.write(source.read_bytes())


def historical_path(value, root=None):
    root = archive_root() if root is None else root
    aliases = json.loads((root / 'index.json').read_bytes())['aliases']
    key = str(value).replace('\\', '/').casefold()
    if key not in aliases:
        raise ValueError('unknown_historical_path')
    return checked_file(root, aliases[key])


def audit_frozen(version):
    """Audit historical approval integrity without granting execution authority."""
    root = verify_archive()
    frozen = old.read(root / version / 'frozen.json')
    binding = old.read(root / version / 'binding.json')
    if version == 'v10':
        from ml.rag_improvement_v10 import experiment as runner
    elif version == 'v13':
        from ml.rag_improvement_v13_live import experiment as runner
    else:
        raise ValueError('unknown_archive_version')
    if (frozen != binding or frozen['version'] != runner.VERSION
            or frozen['authorization_id'] != runner.AUTHORIZATION_ID
            or frozen['code_sha256'] != runner.code_hash()):
        raise ValueError('frozen_execution_changed')
    for field in ('approval', 'readiness'):
        if sha(historical_path(frozen[field + '_path'], root)) != frozen[field + '_sha256']:
            raise ValueError('frozen_execution_changed')
    old.validate_readiness(old.read(historical_path(frozen['readiness_path'], root)), count_risk_authorized=True)
    if version == 'v10':
        if (frozen['approved_draft_sha256'] != runner.APPROVED_DRAFT
                or frozen['review_manifest_sha256'] != runner.REVIEW_MANIFEST):
            raise ValueError('frozen_execution_changed')
        inputs = runner.load_inputs(ROOT / 'plans/s4-improvement-v2-review', ROOT / 'plans/s4-generation-reviewed-v1')
    else:
        if any(sha(historical_path(p, root)) != h for p, h in frozen['input_hashes'].items()):
            raise ValueError('frozen_execution_changed')
        runner.validate_approval(old.read(historical_path(frozen['approval_path'], root)))
        inputs = runner.previous.load_inputs(ROOT / 'plans/s4-improvement-v2-review', ROOT / 'plans/s4-generation-reviewed-v1')
    if frozen['execution_plan'] != runner.execution_plan(inputs):
        raise ValueError('execution_plan_changed')
    return frozen, inputs


def archived_inputs(runner):
    """Call the actual version's inputs(), backed by a prepared mock bundle.

    Audit the historical evidence first, then exercise the unchanged production
    input wiring and native verify() using an isolated, path-bound authorization.
    """
    audit_frozen('v13')
    from ml.rag_improvement_v13_live import experiment as previous
    with tempfile.TemporaryDirectory(prefix='rag-inputs-', dir=ROOT / 'plans') as temporary, ExitStack() as stack:
        root = Path(temporary)
        stack.enter_context(patch.object(previous, 'registry', lambda: root / 'registry'))
        approval, ready, bundle = (root / p for p in ('approval.json', 'ready.json', 'bundle'))
        old.save(approval, previous.required_approval())
        old.save(ready, old.read(ROOT / 'plans/s4-improvement-v13-live-readiness.json'))
        previous.prepare(ROOT / 'plans/s4-improvement-v2-review', ROOT / 'plans/s4-generation-reviewed-v1', bundle, approval, ready)
        native_verify = previous.verify
        requested = []
        def verify_local(expected_bundle):
            if Path(expected_bundle) != ROOT / 'plans/s4-improvement-v13-live':
                raise ValueError('unexpected_input_bundle')
            requested.append(expected_bundle)
            return native_verify(bundle)
        stack.enter_context(patch.object(previous, 'verify', verify_local))
        result = runner.inputs()
        if len(requested) != 1:
            raise ValueError('input_approval_verification_missing')
        return result


def mock_v10_bundle(tmp_path, monkeypatch):
    from ml.rag_improvement_v10 import experiment as runner
    monkeypatch.setattr(runner, 'registry', lambda: tmp_path / 'registry')
    approval, ready, bundle = (tmp_path / p for p in ('approval.json', 'ready.json', 'bundle'))
    # These are isolated copies; the historical records remain untouched.
    old.save(approval, old.read(ROOT / 'plans/s4-improvement-v10-approval.json'))
    old.save(ready, old.read(ROOT / 'plans/s4-improvement-v10-readiness.json'))
    runner.prepare(ROOT / 'plans/s4-improvement-v2-review', ROOT / 'plans/s4-generation-reviewed-v1', bundle, approval, ready)
    runner.verify(bundle)
    return bundle


def response(body, tokens=100):
    return dict(model=MODEL, service_tier='default', status='completed', error=None, incomplete_details=None,
        usage=dict(input_tokens=tokens, output_tokens=20, total_tokens=tokens+20),
        output=[dict(type='message', role='assistant', status='completed', content=[dict(type='output_text',
            text=json.dumps(body, ensure_ascii=False), annotations=[])])])


def settings():
    return replace(old.settings_from_env(None), openai_api_key='synthetic-only', openai_model=MODEL)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('command', choices=['stage', 'verify', 'fetch'])
    parser.add_argument('--destination', type=Path, default=ROOT)
    args = parser.parse_args()
    root = fetch_ci_archive() if args.command == 'fetch' else verify_archive()
    if args.command == 'stage':
        stage(root, args.destination)
    print('Verified immutable RAG test archive; no execution authorization installed.')
