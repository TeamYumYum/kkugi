from fractions import Fraction as F
from ml.evaluation.food_scoring.records import Slot, Event
from ml.evaluation.food_scoring.requests import evaluate
from ml.evaluation.food_scoring.scoring import score
from ml.evaluation.tests.food_scoring_oracle import definition, truth, photo, request


def scored(objects,slots=(),events=None):
    p=photo(objects)
    return score(p,evaluate(request(p,slots,events)),definition())


def test_c01_missed_food_denominator():
    objects=[truth('g'+str(i),box=(i*2,0,i*2+1,1)) for i in range(3)]
    s=scored(objects,[Slot(t.box,('A',)) for t in objects[:2]])
    assert len(s.foods)==3 and sum(f.sim for f in s.foods)==2 and s.fn==1


def test_c12_no_any_box_union():
    s=scored([truth()],[Slot((2,2,3,3),('A',))])
    assert s.foods[0].sim==0 and s.fp==1


def test_c15_empty_names_valid_box():
    s=scored([truth()],[Slot((0,0,1,1),())])
    assert s.tp==1 and s.foods[0].sim==0 and not s.name_errors


def test_c16_unnamed_food_in_detection():
    ts=[truth('g1'),truth('g2',box=(2,0,3,1)),truth('g3',name=None,box=(4,0,5,1),uncertain=True)]
    s=scored(ts,[Slot(t.box,('A',)) for t in ts])
    assert len(s.foods)==2 and sum(f.sim for f in s.foods)==2 and s.tp==3 and s.unnamed_tp==1


def test_c17_extra_false_positive():
    ts=[truth('g'+str(i),box=(2*i,0,2*i+1,1)) for i in range(3)]
    s=scored(ts,[Slot(t.box,('A',)) for t in ts]+[Slot((8,0,9,1),('A',))])
    assert s.tp==3 and s.fp==1 and all(f.sim for f in s.foods)


def test_c19_remaining_ignore():
    s=scored([truth(),truth('i',box=(2,0,3,1),sauce=True)], [Slot((0,0,1,1),('A',)),Slot((2,0,3,1),('A',))])
    assert s.tp==1 and s.fp==0 and len(s.ignored)==1


def test_c24_food_without_predictions():
    s=scored([truth()])
    assert s.fn==1 and s.foods[0].sim==0 and s.tp+s.fp==0


def test_location_names_are_not_interchangeable():
    s=scored([truth('g1','A'),truth('g2','B',(2,0,3,1))],[Slot((0,0,1,1),('B',)),Slot((2,0,3,1),('A',))])
    assert s.tp==2 and sum(f.sim for f in s.foods)==0


def test_timeout_keeps_three_foods():
    s=scored([truth('g'+str(i)) for i in range(3)],events=[Event(1,10,'timeout')])
    assert len(s.foods)==3 and not any(f.sim for f in s.foods)
