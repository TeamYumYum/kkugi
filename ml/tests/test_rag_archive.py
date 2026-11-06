"""Failure-path checks for the portable evidence boundary, without live services."""
import json
import shutil

import pytest

from ml.tests import rag_support as support


def test_missing_archive_is_required_not_skipped(monkeypatch):
    monkeypatch.delenv('RAG_TEST_ARCHIVE', raising=False)
    with pytest.raises(ValueError, match='RAG_TEST_ARCHIVE is required'):
        support.archive_root()


@pytest.mark.parametrize('fault', ['missing', 'changed', 'index'])
def test_original_archive_bytes_are_pinned(tmp_path, fault):
    source = support.verify_archive()
    target = tmp_path / 'archive'
    shutil.copytree(source, target)
    relative = 'index.json' if fault == 'index' else 'v10/frozen.json'
    path = target / relative
    if fault == 'missing':
        path.unlink()
        with pytest.raises(FileNotFoundError):
            support.verify_archive(target)
    else:
        path.write_bytes(b'{}')
        with pytest.raises(ValueError, match='historical_archive_changed'):
            support.verify_archive(target)


@pytest.mark.parametrize('relative', ['../outside.json', '/outside.json', 'C:/outside.json', '..\\outside.json'])
def test_archive_cannot_resolve_outside_root(tmp_path, relative):
    with pytest.raises((ValueError, FileNotFoundError)):
        support.checked_file(tmp_path, relative)


def test_stage_preserves_existing_data_and_never_installs_authority(tmp_path):
    source = support.verify_archive()
    destination = tmp_path / 'checkout'
    destination.mkdir()
    support.stage(source, destination)
    before = {p.relative_to(destination): p.read_bytes() for p in destination.rglob('*') if p.is_file()}
    support.stage(source, destination)
    assert before == {p.relative_to(destination): p.read_bytes() for p in destination.rglob('*') if p.is_file()}
    assert not (destination / 'history').exists()
    assert not (destination / 'plans/rag-generation-authorizations').exists()
    target = destination / 'plans/s4-improvement-v2-review/materials.json'
    target.write_bytes(b'pre-existing user data')
    with pytest.raises(ValueError, match='refusing_to_overwrite'):
        support.stage(source, destination)
    assert target.read_bytes() == b'pre-existing user data'


def test_scope_fixture_preserves_every_original_contrast():
    source = support.verify_archive()
    materials = json.loads((source / 'inputs/plans/s4-improvement-v2-review/materials.json').read_bytes())
    assert json.loads((support.FIXTURES / 'scope-contrasts.json').read_bytes()) == materials['scope_policy']['offline_contrast_cases']


def test_historical_v13_approval_and_execution_plan_are_intact():
    frozen, inputs = support.audit_frozen('v13')
    assert frozen['execution_plan']['calls'] == 60
    assert frozen['execution_plan']['rows'] == 36
    assert len(inputs[3]['chunks']) == 80


def test_archived_path_does_not_authorize_relocated_execution():
    from ml.rag_improvement_v13_live import experiment as runner
    # Read only the real archived binding, without touching an active registry.
    root = support.verify_archive()
    patch = pytest.MonkeyPatch()
    try:
        patch.setattr(runner, 'registry', lambda: root / 'v13')
        with pytest.raises(ValueError, match='frozen_execution_changed'):
            runner.verify(root / 'v13')
    finally:
        patch.undo()
