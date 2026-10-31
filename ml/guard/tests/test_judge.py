from __future__ import annotations

import pytest

from guard import judge
from guard.exit_codes import INPUT_REJECTED, GuardError
from guard.judge import Rate
from guard.tests.conftest import base_rules

I8, F32 = "INT8", "FP32"


def _rules():
    """v1 규칙 그대로다. 기준 정밀도는 v3·Production 모두 FP32다(7장 2026-10-31 v3 기준 정밀도 결정)."""
    return base_rules()


def _empty_v3():
    """빈 슬롯 거부를 보려고 v3 기준 정밀도만 비운 합성 규칙이다."""
    rules = base_rules()
    rules["judgement"]["regression"]["baseline_precision"]["v3"] = None
    return rules


def test_regression_below_v3():
    """T15: 기존396 Top1이 v3보다 0.1%p 낮으면, 다른 지표가 올라도 게이트 실패다.

    기준 값의 정밀도가 규칙과 다르거나 없으면 코드 2다(U7, R2 P8). v3 정밀도 슬롯이 비면 코드 2다.
    """
    rules = _rules()
    result = judge.regression(Rate(499, 1000, I8), Rate(500, 1000, F32), Rate(400, 1000, F32), {}, rules)
    assert result["pass"] is False and result["ge_v3"] is False and result["ge_production"] is True
    # 같은 후보의 개선 판정이 통과해도 회귀 게이트는 바뀌지 않는다.
    assert judge.improvement(Rate(900, 1000, I8), Rate(800, 1000, I8), Rate(900, 1000, I8), Rate(900, 1000, I8), rules)["pass"]

    for v3, production in ((Rate(499, 1000, I8), Rate(400, 1000, F32)), (Rate(499, 1000, F32), Rate(400, 1000)),
                           (Rate(499, 1000), Rate(400, 1000, F32))):
        with pytest.raises(GuardError) as e:
            judge.regression(Rate(500, 1000, I8), v3, production, {}, rules)
        assert e.value.code == INPUT_REJECTED
    with pytest.raises(GuardError) as e:
        judge.regression(Rate(500, 1000, I8), Rate(499, 1000, F32), Rate(400, 1000, F32), {}, _empty_v3())
    assert e.value.code == INPUT_REJECTED


def test_regression_production():
    """T30: v3 이상이지만 Production 미달이면 실패이고, 5%p 넘게 떨어진 클래스 2개를 낸다. 클래스별 기준 정밀도도 본다."""
    rules = _rules()

    def rates(precision, *pairs):
        return {code: Rate(c, t, precision) for code, (c, t) in zip("abcd", pairs)}

    base_pairs = ((9, 10), (19, 20), (20, 20), (10, 10))
    per_class = {
        "candidate": rates(I8, (8, 10), (17, 20), (19, 20), (10, 10)),
        "v3": rates(F32, *base_pairs),
        "production": rates(F32, *base_pairs),
    }
    result = judge.regression(Rate(510, 1000, I8), Rate(500, 1000, F32), Rate(520, 1000, F32), per_class, rules)
    assert result["pass"] is False and result["ge_v3"] is True and result["ge_production"] is False
    # a −10%p, b −10%p는 5%p 초과, c −5%p는 경계라 빠진다.
    assert result["class_drops"] == {"v3": ["a", "b"], "production": ["a", "b"]}

    per_class["v3"] = rates(I8, *base_pairs)
    with pytest.raises(GuardError) as e:
        judge.regression(Rate(510, 1000, I8), Rate(500, 1000, F32), Rate(520, 1000, F32), per_class, rules)
    assert e.value.code == INPUT_REJECTED


def test_improvement_boundary():
    """T29: 탐지 크롭 Top5가 오르고 정답 크롭이 −0.5%p면 통과, −0.6%p면 실패다."""
    rules = _rules()
    det = (Rate(801, 1000, I8), Rate(800, 1000, I8))
    assert judge.improvement(*det, Rate(895, 1000, I8), Rate(900, 1000, I8), rules)["pass"] is True
    assert judge.improvement(*det, Rate(894, 1000, I8), Rate(900, 1000, I8), rules)["pass"] is False
    assert judge.improvement(Rate(800, 1000, I8), Rate(800, 1000, I8), Rate(900, 1000, I8), Rate(900, 1000, I8), rules)["pass"] is False


def test_no_float_boundary_error():
    """T44: 분모 1,000에서 정확히 −0.5%p는 정수 비교로 통과한다."""
    rules = _rules()
    assert 0.495 - 0.5 < -0.005  # 실수 비교라면 경계에서 실패한다.
    det = (Rate(801, 1000, I8), Rate(800, 1000, I8))
    assert judge.improvement(*det, Rate(495, 1000, I8), Rate(500, 1000, I8), rules)["pass"] is True
    assert judge.improvement(*det, Rate(990, 2000, I8), Rate(500, 1000, I8), rules)["pass"] is True


def test_diagnosis_table():
    """T27: P1·P3 네 경우를 판정표대로 판정하고, 하위 자료 하나만 다르면 불안정이다. P3의 v3 값도 기준 정밀도를 본다."""
    rules = _rules()
    v3_s1 = Rate(50, 100)
    recovered, not_recovered = Rate(46, 100), Rate(40, 100)
    b8_ge, b8_lt, v3_p3 = Rate(500, 1000, I8), Rate(480, 1000, I8), Rate(490, 1000, F32)
    expected = {
        (True, True): "dictionary_expansion",
        (True, False): "dictionary_and_weights",
        (False, False): "weights",
        (False, True): "domain",
    }
    for (p1, p3), verdict in expected.items():
        full = (recovered if p1 else not_recovered, v3_s1)
        result = judge.diagnose(full, [full] * 9, (b8_ge if p3 else b8_lt, v3_p3), rules)
        assert result["verdict"] == verdict and result["unstable"] is False

    full = (recovered, v3_s1)
    subsets = [full] * 8 + [(not_recovered, v3_s1)]
    result = judge.diagnose(full, subsets, (b8_ge, v3_p3), rules)
    assert result["verdict"] == "dictionary_expansion" and result["unstable"] is True
    assert {"v3_distillation", "detected_crop_augmentation"} <= set(result["remedies"])
    # −5%p 경계는 회복으로 본다.
    assert judge.p1_recovered(Rate(45, 100), v3_s1, rules) is True
    assert judge.p1_recovered(Rate(44, 100), v3_s1, rules) is False
    with pytest.raises(GuardError) as e:
        judge.diagnose(full, [full] * 9, (b8_ge, Rate(490, 1000, I8)), rules)
    assert e.value.code == INPUT_REJECTED
    with pytest.raises(GuardError) as e:
        judge.diagnose(full, [full] * 9, (b8_ge, v3_p3), _empty_v3())
    assert e.value.code == INPUT_REJECTED
