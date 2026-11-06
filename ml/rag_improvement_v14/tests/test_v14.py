from ml.tests.rag_support import archived_inputs
import asyncio
import copy
import json
import shutil
from decimal import Decimal

import httpx
import pytest

from ai.app.services.openai_service import Client, encode
from ml.rag_generation.ledger import Ledger
from ml.rag_generation.run_openai import authorization_root, file_hash
from ml.tests.rag_support import response, settings
from ml.rag_improvement_v6.constrained import decode
from ml.rag_improvement_v14 import budget, experiment as r
from ml.rag_improvement_v14.prompt import request_for

@pytest.fixture(scope='module')
def data():
    return archived_inputs(r)

def test_request(data):
    for c, rep, q, ev, route in r.schedule('screen', data):
        if route != 'model':
            continue
        a = request_for(q['question'], ev, 'A')
        b = request_for(q['question'], ev, 'B')
        assert a.common['input'] == b.common['input']
        assert a.common['text'] == b.common['text']
        assert b.instructions.startswith(a.instructions)
        assert a.common['model'] == b.common['model'] == 'gpt-5.4-mini-2026-03-17'
        assert a.common['reasoning'] == b.common['reasoning'] == {'effort': 'none'}
        assert len(encode(a.payload)) < len(encode(b.payload)) <= 12000
        assert all(a.payload[k] == v for k, v in a.common.items())
        assert a.payload['max_output_tokens'] == 800

@pytest.mark.parametrize('fault', ['none', 'id', 'state', 'duplicate'])
def test_decode(data, fault):
    _, _, q, ev, _ = r.schedule('screen', data)[0]
    req = request_for(q['question'], ev, 'B')
    value = dict(result=dict(status='answered', claims=[dict(text='합성 검사 문장입니다.', citation_ids=[ev[0].id])], clarification=''))
    if fault == 'id':
        value['result']['claims'][0]['citation_ids'] = ['FAKE-999']
    if fault == 'state':
        value['result']['clarification'] = '잘못된 상태 관계'
    body = response(value)
    if fault == 'duplicate':
        body['output'][0]['content'][0]['text'] = '{"result":{},"result":{}}'
    before = copy.deepcopy(body)
    if fault == 'none':
        result, canonical, original = decode(body, ev, req, req.binding)
        assert result.status == 'answered' and original == value['result']
    else:
        with pytest.raises(ValueError):
            decode(body, ev, req, req.binding)
    assert body == before

@pytest.fixture
def history(tmp_path):
    from ml.tests.rag_support import verify_archive
    root = verify_archive() / 'history'
    hashes = budget.historical_hashes(root)
    for name in budget.HISTORY:
        (tmp_path / name).mkdir()
    for rel in hashes:
        shutil.copyfile(root / rel, tmp_path / rel)
    return tmp_path, hashes

def test_budget_cap_and_history(history):
    root, hashes = history
    with budget.locked_successor(root, hashes) as pool:
        assert pool.calls == pool.counts == 353
        for i in range(58):
            for kind in ('count', 'generate'):
                pool.reserve(kind, str(i), 'f', 0)
                pool.settle(kind, str(i), 0)
        assert pool.calls == pool.counts == 411
        with pytest.raises(ValueError, match='request_count_limit'):
            pool.reserve('generate', 'overflow', 'f', 0)
        with pytest.raises(ValueError, match='duplicate_request'):
            pool.reserve('count', '0', 'f', 0)
        with pytest.raises(FileExistsError):
            with budget.locked_successor(root, hashes):
                pass
    assert all(file_hash(root / p) == h for p, h in hashes.items())

def test_budget_pending_and_tamper(history):
    root, hashes = history
    with pytest.raises(ValueError, match='unresolved_request'):
        with budget.locked_successor(root, hashes) as pool:
            pool.reserve('generate', 'lost', 'f', Decimal('0.3036'))
    with pytest.raises(ValueError, match='unresolved_request'):
        with budget.locked_successor(root, hashes):
            pass
    (root / next(iter(hashes))).write_text('{}')
    with pytest.raises(ValueError, match='baseline_changed'):
        with budget.locked_successor(root, hashes):
            pass

@pytest.mark.parametrize('fault', ['none', 'invalid', 'lost', 'count_mismatch', 'tamper'])
def test_execution(data, tmp_path, fault):
    seen = []
    def handle(req):
        body = json.loads(req.content)
        seen.append((req.url.path, body))
        if req.url.path.endswith('input_tokens'):
            if fault == 'tamper':
                next(tmp_path.glob('*-request.json')).write_text('{}')
            return httpx.Response(200, json={'object': 'response.input_tokens', 'input_tokens': 100})
        if fault == 'lost':
            raise httpx.ReadTimeout('synthetic')
        wire = json.loads(body['input'])
        value = dict(result=dict(status='answered', claims=[dict(text='합성 검사 문장입니다.', citation_ids=[wire['evidence'][0]['id']])], clarification=''))
        if fault == 'invalid':
            value['result']['claims'][0]['citation_ids'] = ['FAKE-999']
        result = response(value)
        if fault == 'count_mismatch':
            result['usage']['input_tokens'] = 101
            result['usage']['total_tokens'] = 121
        return httpx.Response(200, json=result)
    client = Client(settings(), transport=httpx.MockTransport(handle))
    ledger = Ledger(tmp_path / 'ledger.jsonl', budget=Decimal(3), max_calls=58, max_counts=58)
    result = asyncio.run(r.execute('screen', None, data, client, ledger, lambda: None, tmp_path, live=False))
    assert result['quality_pass'] is None
    if fault == 'none':
        assert not result['aborted'] and len(result['rows']) == 24
        assert ledger.calls == ledger.counts == 20 and len(seen) == 40
        for i in range(0, len(seen), 2):
            assert all(seen[i+1][1][k] == v for k, v in seen[i][1].items())
        with pytest.raises(FileExistsError):
            asyncio.run(r.execute('screen', None, data, client, ledger, lambda: None, tmp_path, live=False))
        assert len(seen) == 40
    else:
        assert result['aborted']
        assert len(seen) == (1 if fault == 'tamper' else 2)
        assert all(row['error_code'] == 'not_executed_after_abort' for row in result['rows'][1:])
        assert bool(ledger.pending) == (fault == 'lost')

def test_review_gate(data, tmp_path, monkeypatch):
    monkeypatch.setattr(r, 'BUNDLE', tmp_path)
    rows = [dict(condition=c, id=q['id'], status=q['expected_status'], expected_status=q['expected_status']) for c, rep, q, ev, route in r.schedule('screen', data)]
    r.save(tmp_path / 'screen.json', dict(rows=rows, aborted=False))
    grades = {c: {row['id']: dict(meaning=True, citation=True) for row in rows if row['condition'] == c} for c in ('A', 'B')}
    grades['A']['GEN-DEV-25']['meaning'] = False
    review = dict(result_sha256=file_hash(tmp_path / 'screen.json'), conditions=grades)
    r.save(tmp_path / 'screen-review.json', review)
    assert r.approved_candidate('B')
    with pytest.raises(ValueError, match='candidate_failed_screen'):
        r.approved_candidate('A')
    review['conditions']['B']['GEN-DEV-25']['meaning'] = None
    (tmp_path / 'screen-review.json').write_text(json.dumps(review))
    with pytest.raises(ValueError, match='candidate_failed_screen'):
        r.approved_candidate('B')

def test_unapproved_modes_and_stages(data):
    with pytest.raises(ValueError, match='live_not_authorized'):
        r.run('screen')
    for stage in ('regression', 'confirmation', 'S5'):
        with pytest.raises(ValueError, match='invalid_stage'):
            r.schedule(stage, data, 'B')
