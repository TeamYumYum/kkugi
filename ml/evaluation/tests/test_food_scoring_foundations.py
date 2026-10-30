from dataclasses import FrozenInstanceError
from decimal import Decimal, localcontext
from fractions import Fraction

import pytest

from ml.evaluation.food_scoring.numbers import box, iou, number, ratio, rational_record
from ml.evaluation.food_scoring.records import Definition


def test_decimal_precision_does_not_round_coordinates():
    with localcontext() as context:
        context.prec = 2
        assert number('0.499999') == Fraction(499999, 1000000)
        assert number(Decimal('1.0000000000000000000001')) == Fraction(
            10000000000000000000001, 10000000000000000000000)
    assert rational_record(number('0.1')) == (1, 10)
    assert ratio(1, 0) is None


@pytest.mark.parametrize('value', [True, False, 0.1, None, 'NaN', 'Infinity', '-Infinity'])
def test_non_decimal_or_non_finite_coordinate_is_rejected(value):
    with pytest.raises(ValueError):
        number(value)


@pytest.mark.parametrize('value', [(-1, 0, 1, 1), (0, 0, 0, 1),
                                  (0, 0, 3, 1), (0, 0, True, 1)])
def test_invalid_box_does_not_enter_exact_geometry(value):
    with pytest.raises(ValueError):
        box(value, 2, 2)


def test_half_iou_is_exact_and_synthetic_definition_is_immutable():
    assert iou(box((0, 0, 2, 1), 2, 1), box((0, 0, 1, 1), 2, 1)) == Fraction(1, 2)
    definition = Definition(('A',), ('A',), ())
    assert definition.synthetic is True
    with pytest.raises(FrozenInstanceError):
        definition.synthetic = False
