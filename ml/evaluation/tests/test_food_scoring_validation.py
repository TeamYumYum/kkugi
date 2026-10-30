from dataclasses import replace
from ml.evaluation.food_scoring.validation import validate_photo, validate_run, validate_definition
from ml.evaluation.tests.food_scoring_oracle import definition, truth, photo, run
from ml.evaluation.food_scoring.records import Slot
from ml.evaluation.food_scoring.scoring import score
from ml.evaluation.food_scoring.requests import evaluate
from ml.evaluation.tests.food_scoring_oracle import request


def test_c36_truth_errors_hold_assessment():
    d=definition(); p=photo()
    assert not validate_run(run([p]),d)
    for broken in (replace(p,cluster=''),replace(p,objects=(truth(),truth())),replace(p,objects=(truth(id=''),)),replace(p,complete=False),replace(p,boundaries_reviewed=False),replace(p,objects=(truth(box=(0,0,True,1)),)),replace(p,objects=(replace(truth(),id=[]),))):
        assert validate_photo(broken,d)
    assert validate_definition(replace(d,existing=('Z',)))
    assert validate_run(replace(run([p]),manifest=()),d)


def test_c36_invalid_names_keep_truth():
    p=photo(); d=definition()
    for raw in (('A',)*6,('unknown','A'),('Z',),True,(False,)):
        s=score(p,evaluate(request(p,[Slot((0,0,1,1),raw)])),d)
        assert s.tp==1 and s.foods[0].sim==0 and s.name_errors==(0,)


def test_c36_invalid_box_counts_slot():
    p=photo([truth(),truth('g2',box=(2,0,3,1))]); d=definition()
    for bad in (None,(0,0,True,1),(0,0,0.5,1)):
        s=score(p,evaluate(request(p,[Slot(bad,('A',)),Slot((0,0,1,1),('A',))])),d)
        assert s.tp==1 and s.fp==1 and s.box_errors==(0,) and s.foods[0].prediction==1
        assert len(s.foods)==2 and sum(f.sim for f in s.foods)==1 and s.fn==1


def test_c36_unparseable_request():
    p=photo()
    # Whole payload is explicitly malformed, rather than a list of malformed raw slots.
    r=request(p); r=replace(r,events=(replace(r.events[0],payload=None),))
    s=score(p,evaluate(r),definition())
    assert s.precision_unknown and s.foods[0].sim==0
