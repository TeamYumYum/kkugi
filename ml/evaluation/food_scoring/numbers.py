"""Exact finite decimal coordinates and rational output values."""
from decimal import Decimal, InvalidOperation
from fractions import Fraction


def number(value):
    if type(value) is int:
        return Fraction(value)
    if not isinstance(value, (str, Decimal)):
        raise ValueError("expected integer or finite decimal token")
    try:
        d = Decimal(value)
    except (InvalidOperation, ValueError):
        raise ValueError("invalid decimal") from None
    if not d.is_finite():
        raise ValueError("non-finite decimal")
    return Fraction(d)


def box(value, width, height):
    if not isinstance(value, (tuple, list)) or len(value) != 4:
        raise ValueError("four coordinates required")
    x1, y1, x2, y2 = map(number, value)
    if not (0 <= x1 < x2 <= number(width) and 0 <= y1 < y2 <= number(height)):
        raise ValueError("invalid box bounds")
    return x1, y1, x2, y2


def iou(a, b):
    intersection = max(0, min(a[2], b[2]) - max(a[0], b[0])) * max(
        0, min(a[3], b[3]) - max(a[1], b[1]))
    union = (a[2]-a[0])*(a[3]-a[1]) + (b[2]-b[0])*(b[3]-b[1]) - intersection
    return Fraction(intersection, union)


def ratio(n, d):
    return Fraction(n, d) if d else None


def rational_record(value):
    return None if value is None else (value.numerator, value.denominator)
