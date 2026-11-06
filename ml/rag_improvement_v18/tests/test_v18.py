from ml.tests.rag_support import archived_inputs
import asyncio
import copy
import json
from decimal import Decimal

import httpx
import pytest

from ai.app.services.openai_service import Client
from ml.rag_generation.ledger import Ledger
from ml.tests.rag_support import response as mini_response, settings

def response(value):
    body = mini_response(value)
    body["model"] = "gpt-5.4-2026-03-05"
    return body

from ml.rag_improvement_v17.adapter import request_for as baseline
from ml.rag_improvement_v18 import adapter, experiment as r

@pytest.fixture(scope='module')
def data():
    return archived_inputs(r)

def test_only_reasoning_changes(data):
    for c, rep, q, ev, route in r.schedule('screen', data):
        if route != 'model':
            continue
        a = baseline(q['question'], ev, 'B').payload
        b = adapter.request_for(q['question'], ev, 'B').payload
        assert b['reasoning'] == {'effort': 'low'}
        b['reasoning'] = a['reasoning']
        assert a == b and a['max_output_tokens'] == 800

@pytest.mark.parametrize('count', [0, 5, 20, -1, True, 21])
def test_reasoning_accounting(count):
    body = response({})
    body['usage']['output_tokens_details'] = {'reasoning_tokens': count}
    original = copy.deepcopy(body)
    if type(count) is int and 0 <= count <= 20:
        result = adapter.usage(body)
        assert result['reasoning_tokens'] == count
        assert result['visible_output_tokens'] == 20-count
        assert Decimal(result['cost_upper_usd']) == Decimal('0.00055')
    else:
        with pytest.raises(ValueError):
            adapter.usage(body)
    assert body == original

@pytest.mark.parametrize('fault', ['none', 'tool', 'incomplete', 'bad_reasoning'])
def test_reasoning_decode(data, fault):
    c, rep, q, ev, route = r.schedule('screen', data)[0]
    req = adapter.request_for(q['question'], ev, c)
    body = response(dict(result=dict(status='insufficient_evidence', claims=[], clarification='자료가 부족합니다. 실제 표시값을 알려 주세요.')))
    body['output'].insert(0, dict(type='reasoning', id='rs_test', summary=[]))
    if fault == 'tool':
        body['output'].append(dict(type='function_call', name='bad'))
    if fault == 'incomplete':
        body['status'] = 'incomplete'
    if fault == 'bad_reasoning':
        body['output'][0]['summary'] = None
    original = copy.deepcopy(body)
    if fault == 'none':
        result, canonical, inner = adapter.decode(body, ev, req, req.binding)
        assert result.status == 'insufficient_evidence'
    else:
        with pytest.raises(ValueError):
            adapter.decode(body, ev, req, req.binding)
    assert body == original

@pytest.mark.parametrize('fault', ['none', 'incomplete', 'lost', 'count_mismatch'])
def test_execution(data, tmp_path, fault):
    seen = []
    def handle(req):
        body = json.loads(req.content)
        seen.append(body)
        assert body['reasoning'] == {'effort': 'low'}
        if req.url.path.endswith('input_tokens'):
            return httpx.Response(200, json={'object': 'response.input_tokens', 'input_tokens': 100})
        if fault == 'lost':
            raise httpx.ReadTimeout('synthetic')
        value = response(dict(result=dict(status='insufficient_evidence', claims=[], clarification='자료가 부족합니다. 실제 표시값을 알려 주세요.')))
        value['usage']['output_tokens_details'] = {'reasoning_tokens': 10}
        value['output'].insert(0, dict(type='reasoning', id='rs_test', summary=[]))
        if fault == 'incomplete':
            value['status'] = 'incomplete'
        if fault == 'count_mismatch':
            value['usage']['input_tokens'] = 101
            value['usage']['total_tokens'] = 121
        return httpx.Response(200, json=value)
    client = Client(settings(), transport=httpx.MockTransport(handle))
    ledger = Ledger(tmp_path/'ledger.jsonl', budget=Decimal(3), max_calls=38, max_counts=38)
    result = asyncio.run(r.execute('screen', None, data, client, ledger, lambda: None, tmp_path, live=False))
    if fault == 'none':
        assert len(result['rows']) == 12 and not result['aborted']
        assert ledger.calls == ledger.counts == 10 and len(seen) == 20
        assert sum(x.get('reasoning_tokens', 0) for x in result['rows']) == 100
        with pytest.raises(FileExistsError):
            asyncio.run(r.execute('screen', None, data, client, ledger, lambda: None, tmp_path, live=False))
    else:
        assert result['aborted'] and len(seen) == 2
        assert bool(ledger.pending) == (fault == 'lost')

def test_review_gate(data, tmp_path, monkeypatch):
    monkeypatch.setattr(r, 'BUNDLE', tmp_path)
    rows = [dict(condition=c, id=q['id'], status=q['expected_status'], expected_status=q['expected_status']) for c, rep, q, ev, route in r.schedule('screen', data)]
    r.save(tmp_path/'screen.json', dict(rows=rows, aborted=False))
    grades = {row['id']: dict(meaning=True, citation=True) for row in rows}
    review = dict(result_sha256=r.file_hash(tmp_path/'screen.json'), conditions={'B': grades})
    r.save(tmp_path/'screen-review.json', review)
    assert r.approved_candidate('B')
    grades['GEN-FINAL-13']['meaning'] = None
    (tmp_path/'screen-review.json').write_text(json.dumps(review))
    with pytest.raises(ValueError, match='candidate_failed_screen'):
        r.approved_candidate('B')
