from ml.tests.rag_support import archived_inputs
import json
import pytest
from ml.rag_improvement_v15.adapter import request_for as baseline
from ml.rag_improvement_v16.adapter import request_for
from ml.rag_improvement_v16 import experiment as r

def test_only_evidence_removed():
    for c, rep, q, ev, route in r.schedule('screen', archived_inputs(r)):
        a = baseline(q['question'], ev, c).payload
        b = request_for(q['question'], ev, c).payload
        old_input = json.loads(a.pop('input'))
        new_input = json.loads(b.pop('input'))
        assert a == b and new_input['evidence'] == []
        new_input['evidence'] = old_input['evidence']
        assert old_input == new_input

def test_probe_schedule():
    data = archived_inputs(r)
    jobs = r.schedule('screen', data)
    assert len(jobs) == 2 and all(x[1] == 1 and x[4] == 'model' for x in jobs)
    with pytest.raises(ValueError, match='probe_only'):
        r.schedule('repeat', data, 'B')
