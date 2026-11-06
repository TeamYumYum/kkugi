from ml.tests.rag_support import archived_inputs
import asyncio
import copy
import json
from decimal import Decimal
import httpx
import pytest
from ml.rag_generation.ledger import Ledger
from ml.tests.rag_support import response, settings
from ml.rag_improvement_v14.prompt import request_for as baseline
from ml.rag_improvement_v17 import adapter as a, experiment as r

def test_only_model_changes():
    for c, rep, q, ev, route in r.schedule('screen', archived_inputs(r)):
        if route != 'model':
            continue
        old = baseline(q['question'], ev, c).payload
        new = a.request_for(q['question'], ev, c).payload
        assert new['model'] == a.MODEL
        new['model'] = old['model']
        assert old == new

@pytest.mark.parametrize('fault', ['none', 'model', 'input', 'output', 'reasoning', 'bool'])
def test_accounting(fault):
    body = response({})
    body['model'] = a.MODEL
    if fault == 'model': body['model'] = 'other'
    if fault == 'input': body['usage'].update(input_tokens=6001, total_tokens=6021)
    if fault == 'output': body['usage'].update(output_tokens=801, total_tokens=901)
    if fault == 'reasoning': body['usage']['output_tokens_details'] = {'reasoning_tokens': 1}
    if fault == 'bool': body['usage']['output_tokens'] = True
    original = copy.deepcopy(body)
    if fault == 'none':
        assert Decimal(a.usage(body)['cost_upper_usd']) == Decimal('0.00055')
    else:
        with pytest.raises(ValueError): a.usage(body)
    assert body == original

def test_transport():
    with pytest.raises(ValueError, match='live_not_authorized'):
        a.Client(settings())

@pytest.mark.parametrize('fault', ['none', 'invalid'])
def test_execution(tmp_path, fault):
    seen = []
    def handle(req):
        body = json.loads(req.content)
        seen.append(body)
        assert body['model'] == a.MODEL and body['reasoning'] == {'effort': 'none'}
        if req.url.path.endswith('input_tokens'):
            return httpx.Response(200, json={'object': 'response.input_tokens', 'input_tokens': 100})
        value = response(dict(result=dict(status='insufficient_evidence', claims=[], clarification='자료가 부족합니다. 실제 표시값을 알려 주세요.')))
        value['model'] = a.MODEL if fault == 'none' else 'wrong_model'
        return httpx.Response(200, json=value)
    client = a.Client(settings(), transport=httpx.MockTransport(handle))
    ledger = Ledger(tmp_path/'ledger.jsonl', budget=Decimal(3), max_calls=26, max_counts=26)
    result = asyncio.run(r.execute('screen', None, archived_inputs(r), client, ledger, lambda: None, tmp_path, live=False))
    if fault == 'none':
        assert len(result['rows']) == 12 and not result['aborted'] and len(seen) == 20
        assert ledger.cost == Decimal('0.00550')
        for i in range(0, len(seen), 2):
            assert all(seen[i+1][k] == v for k, v in seen[i].items())
    else:
        assert result['aborted'] and len(seen) == 2 and ledger.pending
