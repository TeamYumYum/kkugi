"""Exercise the actual CI supply path with MockTransport, never a live server."""
import hashlib
import io
import json
import zipfile

import httpx
import pytest

from ml.tests import rag_support as support


@pytest.fixture(scope='module')
def pinned_zip():
    root = support.verify_archive()
    manifest = json.loads((support.FIXTURES / 'archive-manifest.json').read_bytes())
    buffer = io.BytesIO()
    with zipfile.ZipFile(buffer, 'w', compression=zipfile.ZIP_DEFLATED, compresslevel=9) as bundle:
        for name in sorted(manifest['files']):
            info = zipfile.ZipInfo(name, date_time=(2026, 11, 6, 0, 0, 0))
            info.create_system = 0
            info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = 0o600 << 16
            bundle.writestr(info, (root / name).read_bytes())
    raw = buffer.getvalue()
    assert hashlib.sha256(raw).hexdigest() == manifest['zip_sha256']
    return raw


@pytest.fixture
def ci(monkeypatch, tmp_path):
    values = dict(RAG_TEST_ARCHIVE=str(tmp_path / 'archive'), RAG_TEST_SECURE_FILE_ID='17',
                  CI_PROJECT_ID='123', CI_API_V4_URL='https://gitlab.invalid/api/v4',
                  CI_SERVER_URL='https://gitlab.invalid', CI_JOB_TOKEN='synthetic-ci-token')
    for key, value in values.items():
        monkeypatch.setenv(key, value)
    return tmp_path / 'archive'


def test_ci_fetch_verifies_exact_zip_and_files(ci, pinned_zip):
    seen = []
    def handle(request):
        seen.append(request)
        assert str(request.url) == 'https://gitlab.invalid/api/v4/projects/123/secure_files/17/download'
        assert request.headers['JOB-TOKEN'] == 'synthetic-ci-token'
        assert request.content == b''
        return httpx.Response(200, content=pinned_zip)
    assert support.fetch_ci_archive(httpx.MockTransport(handle)) == ci
    assert len(seen) == 1
    assert support.verify_archive(ci) == ci


@pytest.mark.parametrize('fault', ['missing_id', 'other_host', 'http', 'credentials', 'query'])
def test_ci_cannot_send_token_to_unexpected_origin(ci, monkeypatch, fault):
    if fault == 'missing_id':
        monkeypatch.delenv('RAG_TEST_SECURE_FILE_ID')
    else:
        api = dict(other_host='https://other.invalid/api/v4', http='http://gitlab.invalid/api/v4',
                   credentials='https://user:pass@gitlab.invalid/api/v4', query='https://gitlab.invalid/api/v4?x=1')[fault]
        monkeypatch.setenv('CI_API_V4_URL', api)
    def deny(request):
        raise AssertionError('transport must not be reached')
    with pytest.raises(ValueError, match='CI Secure File setup required'):
        support.fetch_ci_archive(httpx.MockTransport(deny))


def test_ci_never_follows_redirect_or_accepts_wrong_bytes(ci, pinned_zip):
    seen = []
    def redirect(request):
        seen.append(request)
        return httpx.Response(302, headers={'Location': 'https://other.invalid/secret'})
    with pytest.raises(ValueError, match='HTTP 302'):
        support.fetch_ci_archive(httpx.MockTransport(redirect))
    assert len(seen) == 1 and not ci.exists()
    with pytest.raises(ValueError, match='historical_zip_changed'):
        support.fetch_ci_archive(httpx.MockTransport(lambda _: httpx.Response(200, content=pinned_zip + b'changed')))
    assert not ci.exists()


@pytest.mark.parametrize('fault', ['missing_verify', 'wrong_bundle', 'broken_inputs'])
def test_inputs_bridge_preserves_actual_production_wiring(fault):
    from types import SimpleNamespace
    from ml.rag_improvement_v13_live import experiment as previous
    def inputs():
        if fault == 'broken_inputs':
            raise AssertionError('broken production inputs')
        if fault == 'wrong_bundle':
            previous.verify(support.ROOT / 'plans/another-bundle')
        return None
    expected = AssertionError if fault == 'broken_inputs' else ValueError
    message = dict(missing_verify='input_approval_verification_missing', wrong_bundle='unexpected_input_bundle',
                   broken_inputs='broken production inputs')[fault]
    with pytest.raises(expected, match=message):
        support.archived_inputs(SimpleNamespace(inputs=inputs))
