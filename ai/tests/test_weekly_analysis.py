from datetime import date, timedelta

import pytest

from app.services.weekly_analysis import (
    DailyIntake,
    Nutrients,
    analyze_nutrients,
    daily_calorie_rate,
    summarize_week,
)

TARGET = Nutrients(kcal=2000, protein_g=150, carb_g=250, fat_g=60)
D0 = date(2026, 10, 5)


def _week(*intakes: Nutrients, burned: float = 0.0) -> list[DailyIntake]:
    return [
        DailyIntake(D0 + timedelta(days=i), n, burned) for i, n in enumerate(intakes)
    ]


ZERO = Nutrients(0, 0, 0, 0)


# analyze_nutrients — v1 test_diet_service.py 기대값


def test_목표치_정확히_달성하면_균형점수_100():
    result = analyze_nutrients(TARGET, TARGET)
    assert result.rates == {
        "calorie": 100.0,
        "protein": 100.0,
        "carb": 100.0,
        "fat": 100.0,
    }
    assert result.balance_score == 100.0
    assert result.weak_nutrients == []
    assert result.excess_nutrients == []


def test_단백질_부족하면_weak에_포함():
    result = analyze_nutrients(Nutrients(2000, 100, 250, 60), TARGET)
    assert result.weak_nutrients == ["protein"]
    assert result.rates["protein"] == pytest.approx(66.67, abs=0.01)


def test_지방_과다하면_excess에_포함():
    result = analyze_nutrients(Nutrients(2000, 150, 250, 80), TARGET)
    assert result.excess_nutrients == ["fat"]
    assert result.rates["fat"] == pytest.approx(133.33, abs=0.01)


def test_경계값_80과_120은_부족·과잉이_아니다():
    result = analyze_nutrients(Nutrients(2000, 120, 300, 60), TARGET)
    assert result.rates["protein"] == 80.0
    assert result.rates["carb"] == 120.0
    assert result.weak_nutrients == []
    assert result.excess_nutrients == []


def test_목표가_0이면_달성률_100으로_처리():
    result = analyze_nutrients(
        Nutrients(2000, 150, 250, 0), Nutrients(2000, 150, 250, 0)
    )
    assert result.rates["fat"] == 100.0


def test_균형점수는_평균_편차를_뺀_값이고_0_아래로_내려가지_않는다():
    half_protein = analyze_nutrients(Nutrients(2000, 75, 250, 60), TARGET)
    assert half_protein.balance_score == 87.5  # 편차 (0+50+0+0)/4
    assert (
        analyze_nutrients(Nutrients(10000, 750, 1250, 300), TARGET).balance_score == 0.0
    )


# summarize_week — v1 test_coaching_router.py의 build_facts 부분


def test_값이_모두_0인_날은_영양_기록이_아니다():
    facts = summarize_week(
        _week(*[ZERO] * 7), TARGET, workout_count=0, weight_records=[]
    )
    assert facts.nutrition_days == 0
    assert facts.avg_calorie_rate == 0.0
    assert facts.achievement_days == 0
    assert facts.weight_trend is None


def test_주간_평균과_달성일과_우선_보충_영양소():
    days = _week(
        TARGET,  # 100%
        Nutrients(1500, 90, 250, 60),  # 75%
        Nutrients(2500, 150, 250, 60),  # 125%
        ZERO,  # 0%
    )
    facts = summarize_week(days, TARGET, workout_count=3, weight_records=[])
    assert facts.nutrition_days == 3
    assert facts.workout_count == 3
    assert facts.avg_calorie_rate == 75.0
    assert facts.achievement_days == 1
    assert facts.avg_protein_rate == 65.0
    assert facts.avg_carb_rate == 75.0
    assert facts.avg_fat_rate == 75.0
    assert facts.priority_nutrient == "protein"


def test_칼로리_달성률은_v1처럼_소모_kcal을_더한다():
    day = DailyIntake(D0, Nutrients(1500, 0, 0, 0), burned_kcal=300)
    assert daily_calorie_rate(day, 2000) == 90.0


def test_체중_추세는_trend_service로_계산한다():
    records = [(D0 + timedelta(days=i), 80.0 - 0.1 * i) for i in range(7)]
    facts = summarize_week([], TARGET, workout_count=0, weight_records=records)
    assert facts.weight_record_count == 7
    assert facts.weight_trend == pytest.approx(-0.7)


def test_목표값이_0이어도_나눗셈_오류가_없다():
    facts = summarize_week(
        _week(Nutrients(1800, 100, 200, 50)),
        Nutrients(0, 0, 0, 0),
        workout_count=0,
        weight_records=[],
    )
    assert facts.avg_calorie_rate == 100.0
    assert facts.avg_protein_rate is None
    assert facts.priority_nutrient is None


def test_운동_횟수가_음수면_거부():
    with pytest.raises(ValueError):
        summarize_week([], TARGET, workout_count=-1, weight_records=[])
