import hashlib
import json
from pathlib import Path
import pytest
from ml.evaluation.food_scoring.candidates import normalize, success
from ml.evaluation.food_scoring.engine import evaluate_runs
from ml.evaluation.food_scoring.records import Definition, Slot
from ml.evaluation.food_scoring.sim_table import SimTableError, apply, parse
from ml.evaluation.food_scoring.validation import validate_definition
from ml.evaluation.tests.food_scoring_oracle import MemoryAudit, photo, request, run, truth

TABLE = Path(__file__).resolve().parents[1]/'sim_table'/'sim_table_v1.json'
CANONICAL = 'W03-canonical-id-20261028-r1-user-approved'
KIMCHI = 'local-name:v1:김치'


def real():
    data = TABLE.read_bytes()
    return parse(data, hashlib.sha256(data).hexdigest())


def model_definition(**kw):
    table = real()
    codes = tuple(dict.fromkeys(c for _, c in table.pairs)) + ('12011005',)  # 나박김치: not approved for 김치.
    values = dict(dictionary=codes, existing=('12011008', '12011005'), new=('B12046',))
    values.update(kw)
    return Definition(**values)


def encoded(doc):
    data = json.dumps(doc, ensure_ascii=False).encode('utf-8')
    return data, hashlib.sha256(data).hexdigest()


def small(**kw):
    doc = {'version': 'v', 'canonical_id_version': CANONICAL,
           'eval_only_ids': [{'id': KIMCHI, 'name': '김치'}],
           'pairs': [{'truth': KIMCHI, 'candidate': '12011008', 'basis': '포괄명'}]}
    doc.update(kw)
    return doc


def test_t18_bundle_sim_not_exact():
    d = apply(model_definition(), real(), canonical_id_version=CANONICAL)
    assert validate_definition(d) == ()
    assert success(KIMCHI, normalize(('12011008',), d), d) == (0, 1)
    assert success(KIMCHI, normalize(('12011005',), d), d) == (0, 0)
    assert success('12011008', normalize(('12011008',), d), d) == (1, 1)


def test_t18_engine_end_to_end():
    d = apply(model_definition(), real(), canonical_id_version=CANONICAL)
    approved = photo([truth('g1', KIMCHI)], id='P1', cluster='c1')
    unapproved = photo([truth('g2', KIMCHI)], id='P2', cluster='c2')
    requests = [request(approved, [Slot((0, 0, 1, 1), ('12011005', '12011008'))]),
                request(unapproved, [Slot((0, 0, 1, 1), ('12011005',))])]
    result = evaluate_runs(d, (run([approved, unapproved], requests),), MemoryAudit())
    metrics = result.summaries[0].metrics
    assert result.status == 'complete' and metrics['all_exact'] == 0 and metrics['all_sim'] * 2 == 1
    assert ('sim-table:W03-sim-v1:' + real().sha256) in d.versions


def test_real_table_content():
    table = real()
    by_truth = {}
    for t, c in table.pairs:
        by_truth.setdefault(t, set()).add(c)
    assert len(table.eval_only_ids) == 13 and len(table.pairs) == 40
    assert len(by_truth[KIMCHI]) == 13 and not {'12011005', '12011006'} & by_truth[KIMCHI]
    assert by_truth['local-name:v1:겉절이'] == {'12011007', '11012001'}
    assert '01016006' not in by_truth['local-name:v1:샐러드'] and '13011012' not in by_truth['local-name:v1:피클']
    assert 'local-name:v1:생채소' in table.eval_only_ids and 'local-name:v1:생채소' not in by_truth


def test_rules_slot_pins_table():
    repo = Path(__file__).resolve().parents[3]
    slot = json.loads((repo/'ml'/'guard'/'g2-rules.json').read_text(encoding='utf-8'))['sim_table']
    table = parse(TABLE.read_bytes(), slot['sha256'])
    assert repo/slot['path'] == TABLE
    assert (slot['version'], slot['canonical_id_version']) == (table.version, table.canonical_id_version)


def test_sha_and_schema_rejected():
    data, sha = encoded(small())
    assert parse(data, sha).pairs == ((KIMCHI, '12011008'),)
    with pytest.raises(SimTableError, match='sim_table_sha'):
        parse(data, '0'*64)
    pair = {'truth': KIMCHI, 'candidate': '12011008', 'basis': '포괄명'}
    # Empty pairs leave the ID/name rule as the only reason to reject.
    with pytest.raises(SimTableError, match='eval_only_ids'):
        parse(*encoded(small(eval_only_ids=[{'id': 'local-name:v1:깍두기', 'name': '김치'}], pairs=[])))
    bad = [small(extra=1), small(version=''),
           small(pairs=[pair, pair]),
           small(pairs=[{**pair, 'basis': '추정'}]),
           small(pairs=[{**pair, 'truth': '12011008', 'candidate': '12011009'}]),
           small(pairs=[{**pair, 'candidate': KIMCHI}])]
    for doc in bad:
        with pytest.raises(SimTableError):
            parse(*encoded(doc))


def test_apply_fails_closed():
    table = real()
    with pytest.raises(SimTableError, match='canonical_id_version'):
        apply(model_definition(), table, canonical_id_version='other')
    with pytest.raises(SimTableError, match='substitutions_already_set'):
        apply(model_definition(substitutions=(('12011008', '12011005'),)), table, canonical_id_version=CANONICAL)
    with pytest.raises(SimTableError, match='sim_candidate_outside_dictionary'):
        apply(model_definition(dictionary=('12011008', '12011005', 'B12046')), table, canonical_id_version=CANONICAL)
    d = model_definition()
    with pytest.raises(SimTableError, match='eval_only_id_supported'):
        apply(Definition(d.dictionary + (KIMCHI,), d.existing + (KIMCHI,), d.new), table, canonical_id_version=CANONICAL)
    # An evaluation-only ID already bound into the dictionary is not added twice.
    once = apply(Definition(d.dictionary + (KIMCHI,), d.existing, d.new), table, canonical_id_version=CANONICAL)
    assert once.dictionary.count(KIMCHI) == 1 and validate_definition(once) == ()
