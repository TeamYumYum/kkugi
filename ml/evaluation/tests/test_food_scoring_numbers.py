from decimal import Decimal, localcontext
from fractions import Fraction as F
import pytest
from ml.evaluation.food_scoring.numbers import number, box, iou, rational_record


def test_c05_exact_half_iou():
    assert iou(box((0,0,2,1),2,1),box((0,0,1,1),2,1)) == F(1,2)
    from ml.evaluation.tests.test_food_scoring_scoring import scored
    from ml.evaluation.tests.food_scoring_oracle import truth
    from ml.evaluation.food_scoring.records import Slot
    s=scored([truth(box=(0,0,2,1))],[Slot((0,0,1,1),('A',))])
    assert s.tp==1 and s.foods[0].sim==1


def test_c06_below_half_not_rounded():
    assert iou(box((0,0,1000,1),1000,1),box((0,0,499,1),1000,1)) == F(499,1000)
    from ml.evaluation.tests.test_food_scoring_scoring import scored
    from ml.evaluation.tests.food_scoring_oracle import truth
    from ml.evaluation.food_scoring.records import Slot
    s=scored([truth(box=(0,0,1,1))],[Slot((0,0,'0.499',1),('A',))])
    assert s.tp==0 and s.fp==1 and s.foods[0].sim==0


def test_decimal_fraction_roundtrip():
    with localcontext() as ctx:
        ctx.prec = 2
        for value in ('0.1','0.5','0.499999','1.0000000000000000000001'):
            result = number(value)
            assert result == F(Decimal(value))
            assert rational_record(result) == (result.numerator,result.denominator)
    for bad in (True,False,0.1,'NaN','Infinity','bad',None):
        with pytest.raises(ValueError): number(bad)
    for bad in ((-1,0,1,1),(0,0,0,1),(0,0,3,1),(0,0,True,1)):
        with pytest.raises(ValueError): box(bad,2,2)
