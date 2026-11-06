from ml.tests.rag_support import archived_inputs
import asyncio
import json
from decimal import Decimal
import httpx
import pytest
from ai.app.services.openai_service import Client, encode
from ml.rag_generation.ledger import Ledger
from ml.tests.rag_support import response, settings
from ml.rag_improvement_v14.prompt import request_for as baseline
from ml.rag_improvement_v19.adapter import request_for
from ml.rag_improvement_v19 import experiment as r

def test_only_examples_change():
    for c, rep, q, ev, route in r.schedule('screen', archived_inputs(r)):
        old = baseline(q['question'], ev, c).payload
        new = request_for(q['question'], ev, c).payload
        assert len(encode(new)) <= 12000
        new_instructions = new.pop('instructions')
        old_instructions = old.pop('instructions')
        assert new_instructions.startswith(old_instructions) and new == old
        assert q['id'] not in new_instructions

def test_schedule():
    jobs = r.schedule('screen', archived_inputs(r))
    assert len(jobs) == 6 and all(x[4] == 'model' for x in jobs)
    assert sum(x[2]['category'] == 'insufficient' for x in jobs) == 5
    with pytest.raises(ValueError, match='probe_only'):
        r.schedule('repeat', archived_inputs(r), 'B')

def test_execution(tmp_path):
    seen = []
    def handle(req):
        body = json.loads(req.content)
        seen.append(body)
        if req.url.path.endswith('input_tokens'):
            return httpx.Response(200, json={'object': 'response.input_tokens', 'input_tokens': 100})
        return httpx.Response(200, json=response(dict(result=dict(status='insufficient_evidence', claims=[], clarification='실제 표시 정보를 알려 주세요.'))))
    ledger = Ledger(tmp_path/'ledger', budget=Decimal(3), max_calls=6, max_counts=6)
    result = asyncio.run(r.execute('screen', None, archived_inputs(r), Client(settings(), transport=httpx.MockTransport(handle)), ledger, lambda: None, tmp_path, live=False))
    assert not result['aborted'] and len(seen) == 12 and ledger.calls == ledger.counts == 6
    for i in range(0, len(seen), 2):
        assert all(seen[i+1][k] == v for k, v in seen[i].items())
