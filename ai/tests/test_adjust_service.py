"""주간 목표 칼로리 조정 계산(S15P31E101-496 플랜 3장 T1-T11). 순수 함수라 외부 호출이 없다."""

from __future__ import annotations

from datetime import date, timedelta

import pytest

from app.schemas.plan import WeeklyAdjustRequest
from app.services import adjust_service

D0 = date(2026, 10, 19)


def _request(
    *,
    tdee: float = 2000.0,
    variance: float = 90000.0,
    previous: float = 1668.0,
    gender: str = "FEMALE",
    height: float = 160.0,
    weight: float = 60.0,
    goal: str = "LOSE",
    intake: int = 2000,
    logged_days: int = 14,
    weights: list[float] | None = None,
) -> WeeklyAdjustRequest:
    intakes = [
        {"date": (D0 + timedelta(days=i)).isoformat(), "kcal": intake if i < logged_days else 0,
         "mealCount": 3 if i < logged_days else 0}
        for i in range(14)
    ]
    if weights is None:
        weights = [weight] * 7
    step = 13 / max(len(weights) - 1, 1)
    weight_rows = [{"date": (D0 + timedelta(days=round(i * step))).isoformat(), "kg": kg} for i, kg in enumerate(weights)]
    return WeeklyAdjustRequest.model_validate({
        "estimate": {"tdeeKcal": tdee, "variance": variance},
        "previousTargetKcal": previous,
        "profile": {"gender": gender, "heightCm": height, "weightKg": weight, "healthGoal": goal},
        "intakes": intakes,
        "weights": weight_rows,
    })


def test_식사_기록이_10일_미만이면_유지():
    result = adjust_service.weekly_adjust(_request(logged_days=9))
    assert result.outcome == "HELD"
    assert result.basis.holdReason == "NOT_ENOUGH_RECORDS"
    assert result.targetKcal == 1668.0
    assert (result.estimate.tdeeKcal, result.estimate.variance) == (2000.0, 90000.0)


def test_체중_기록이_4회_미만이면_유지():
    result = adjust_service.weekly_adjust(_request(weights=[60.0, 60.0, 60.0]))
    assert result.outcome == "HELD"
    assert result.basis.holdReason == "NOT_ENOUGH_RECORDS"


def test_식사_수_0인_날은_평균에서_빠진다():
    result = adjust_service.weekly_adjust(_request(logged_days=12, intake=2000))
    assert result.basis.avgIntakeKcal == 2000
    assert result.basis.loggedDays == 12


def test_체중이_그대로면_추정은_평균_섭취_쪽으로_움직인다():
    result = adjust_service.weekly_adjust(_request(tdee=2000.0, intake=2300))
    assert result.outcome == "ADJUSTED"
    assert 2000.0 < result.estimate.tdeeKcal < 2300.0
    assert result.estimate.variance < 90000.0 + adjust_service.PROCESS_SD**2


def test_체중_기록이_많을수록_더_많이_움직인다():
    few = adjust_service.weekly_adjust(_request(intake=2300, weights=[60.0] * 4))
    many = adjust_service.weekly_adjust(_request(intake=2300, weights=[60.0] * 14))
    assert many.estimate.tdeeKcal - 2000.0 > few.estimate.tdeeKcal - 2000.0


def test_여러_주_반복하면_실제_소모로_수렴한다():
    tdee, variance, previous = 2000.0, 90000.0, 1668.0
    for _ in range(8):
        result = adjust_service.weekly_adjust(
            _request(tdee=tdee, variance=variance, previous=previous, intake=2300)
        )
        tdee, variance, previous = result.estimate.tdeeKcal, result.estimate.variance, result.targetKcal
    assert abs(tdee - 2300.0) < 100.0


def test_주당_변화폭은_150kcal을_넘지_않는다():
    result = adjust_service.weekly_adjust(
        _request(tdee=2500.0, variance=1.0, previous=1600.0, intake=2500)
    )
    assert result.targetKcal == 1750.0
    assert result.basis.recommendedKcal == 1750.0


def test_성별_하한보다_낮아지지_않는다():
    result = adjust_service.weekly_adjust(
        _request(tdee=1300.0, variance=1.0, previous=1250.0, intake=1300)
    )
    assert result.targetKcal == 1200.0


def test_감량_중_BMI_18_5_미만이면_유지_속도():
    result = adjust_service.weekly_adjust(_request(weight=46.0, goal="LOSE", tdee=1800.0, variance=1.0,
                                                  previous=1800.0, intake=1800))
    assert result.basis.goalCheckNeeded is True
    assert result.targetKcal == pytest.approx(result.estimate.tdeeKcal, abs=0.1)


def test_증량_중_BMI_25_초과면_유지_속도():
    result = adjust_service.weekly_adjust(_request(height=170.0, weight=75.0, goal="GAIN", tdee=2400.0,
                                                  variance=1.0, previous=2400.0, intake=2400))
    assert result.basis.goalCheckNeeded is True
    assert result.targetKcal == pytest.approx(result.estimate.tdeeKcal, abs=0.1)


def test_속도_환산은_Java와_같다():
    # S15P31E101-497 TargetCalculatorTest와 같은 값이어야 한다(첫 목표와 주간 목표가 같은 식)
    assert adjust_service.rate_kcal("LOSE", 60.0) == -330.0
    assert adjust_service.rate_kcal("GAIN", 60.0) == 165.0
    assert adjust_service.rate_kcal("MAINTAIN", 60.0) == 0.0


def test_체중이_줄면_추정은_평균_섭취보다_높아진다():
    # 리뷰 U2: 기울기 × 7,700 항의 부호와 크기를 확인한다. 하루 0.04kg 감소 = 308kcal 부족
    weights = [60.0 - 0.04 * 2 * i for i in range(7)]  # 이틀 간격 7회
    result = adjust_service.weekly_adjust(_request(tdee=2000.0, intake=2000, weights=weights))
    assert result.basis.weightKgPerWeek == pytest.approx(-0.26, abs=0.02)
    assert result.estimate.tdeeKcal > 2000.0


def test_말이_안_되는_체중_기록이면_유지():
    # 리뷰 U1: 체중을 잘못 입력해 이번 기간의 소모가 범위를 벗어나면 추정을 흔들지 않는다
    weights = [60.0] * 6 + [80.0]
    result = adjust_service.weekly_adjust(_request(weights=weights))
    assert result.outcome == "HELD"
    assert result.basis.holdReason == "IMPLAUSIBLE_RECORDS"
    assert (result.estimate.tdeeKcal, result.estimate.variance) == (2000.0, 90000.0)


def test_유지여도_BMI_확인_여부는_알려준다():
    # 리뷰 U6
    result = adjust_service.weekly_adjust(_request(weight=46.0, goal="LOSE", logged_days=5))
    assert result.outcome == "HELD"
    assert result.basis.goalCheckNeeded is True


def test_BMI가_정확히_경계면_정지하지_않는다():
    # 200cm 74kg는 BMI 18.5, 140cm 49kg는 BMI 25.0이다. 미만·초과만 정지한다(Java TargetCalculatorTest와 같은 값)
    assert adjust_service._bmi_stops("LOSE", 74.0, 200.0) is False
    assert adjust_service._bmi_stops("GAIN", 49.0, 140.0) is False
    assert adjust_service._bmi_stops("GAIN", 49.1, 140.0) is True
