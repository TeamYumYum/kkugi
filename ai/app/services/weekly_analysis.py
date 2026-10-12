"""영양소 달성률과 주간 리포트 수치(REQ-COACH-09, REQ-COACH-11).

v1 `ai/app/services/diet_service.py`(달성률·균형 점수)와 `coaching_router.py`의
`build_facts`(주간 집계)를 순수 함수로 이식했다. 바뀐 점:
- v1 요청 스키마 대신 dataclass를 받는다. `/ai` 주간 리포트 계약은 미결이다.
- 운동은 세션 목록 대신 완료한 세션 수를 받는다(Workout 테이블을 읽지 않는다, ADR-0008).
- 우선 보충 영양소 이름을 한글 대신 `protein`·`carb`·`fat`으로 돌려준다. 문구는 프롬프트에서 만든다.
- v1 `decide_route`(영양·운동·목표 Agent 선택)는 옮기지 않았다. Multi-Agent 코칭(F704)은
  v2 범위 밖이다(plan.md 7장).

미결: 달성일 기준(v1 80~120%, REQ-COACH-11 가정 ±10%)과 칼로리 달성률에 소모 kcal을
더하는 v1 산식의 의도. 둘 다 v1 값 그대로 두고 상수·함수로 드러낸다.
요구사항은 수치를 Spring이 계산한다고 가정하므로(coaching.md 3장), 이 모듈은 두 구현이
맞춰야 할 기준이기도 하다.
"""

from dataclasses import dataclass
from datetime import date

from app.services.trend_service import calc_weight_trend

WEAK_RATE = 80.0
EXCESS_RATE = 120.0
ACHIEVEMENT_MIN_RATE = 80.0
ACHIEVEMENT_MAX_RATE = 120.0


@dataclass(frozen=True)
class Nutrients:
    """칼로리와 3대 영양소. 섭취량이면 0 이상, 목표값이 0 이하이면 달성률 100%로 본다."""

    kcal: float
    protein_g: float
    carb_g: float
    fat_g: float


@dataclass(frozen=True)
class NutrientAnalysis:
    rates: dict[str, float]
    """`calorie`·`protein`·`carb`·`fat` → 달성률 %(실제 / 목표 × 100)."""
    balance_score: float
    """0~100. 네 달성률이 100%에서 벗어난 평균 편차를 100에서 뺀다."""
    weak_nutrients: list[str]
    """달성률 80% 미만."""
    excess_nutrients: list[str]
    """달성률 120% 초과."""


@dataclass(frozen=True)
class DailyIntake:
    """하루 섭취 합계와 운동 소모 kcal."""

    day: date
    intake: Nutrients
    burned_kcal: float = 0.0


@dataclass(frozen=True)
class WeeklyFacts:
    """주간 리포트 프롬프트와 화면에 쓰는 결정론적 수치."""

    nutrition_days: int
    workout_count: int
    weight_record_count: int
    avg_calorie_rate: float
    avg_protein_rate: float | None
    avg_carb_rate: float | None
    avg_fat_rate: float | None
    achievement_days: int
    weight_trend: float | None
    """kg/주. `trend_service.calc_weight_trend`."""
    priority_nutrient: str | None
    """평균 달성률이 가장 낮은 영양소. 비교할 값이 없으면 None."""


def _rate(actual: float, target: float) -> float:
    if target <= 0:
        return 100.0
    return round(actual / target * 100, 2)


def analyze_nutrients(actual: Nutrients, target: Nutrients) -> NutrientAnalysis:
    """섭취량과 목표로 달성률, 균형 점수, 부족·과잉 영양소를 계산한다."""
    rates = {
        "calorie": _rate(actual.kcal, target.kcal),
        "protein": _rate(actual.protein_g, target.protein_g),
        "carb": _rate(actual.carb_g, target.carb_g),
        "fat": _rate(actual.fat_g, target.fat_g),
    }
    mean_deviation = sum(abs(r - 100) for r in rates.values()) / len(rates)
    return NutrientAnalysis(
        rates=rates,
        balance_score=round(max(0.0, 100.0 - mean_deviation), 2),
        weak_nutrients=[name for name, r in rates.items() if r < WEAK_RATE],
        excess_nutrients=[name for name, r in rates.items() if r > EXCESS_RATE],
    )


def daily_calorie_rate(day: DailyIntake, target_kcal: float) -> float:
    """v1 산식 그대로 (섭취 kcal + 소모 kcal) / 목표 × 100. 목표가 0 이하이면 100."""
    if target_kcal <= 0:
        return 100.0
    return round((day.intake.kcal + day.burned_kcal) / target_kcal * 100, 1)


def _has_nutrition(day: DailyIntake) -> bool:
    n = day.intake
    return any(value > 0 for value in (n.kcal, n.protein_g, n.carb_g, n.fat_g))


def _average_rate(values: list[float], target: float) -> float | None:
    if target <= 0 or not values:
        return None
    return round(sum(value / target * 100 for value in values) / len(values), 1)


def _priority_nutrient(rates: dict[str, float | None]) -> str | None:
    valid = {name: r for name, r in rates.items() if r is not None}
    if not valid:
        return None
    return min(valid, key=lambda name: valid[name])


def summarize_week(
    days: list[DailyIntake],
    target: Nutrients,
    workout_count: int,
    weight_records: list[tuple[date, float]],
) -> WeeklyFacts:
    """한 주의 섭취·운동·체중 기록을 리포트 수치로 집계한다.

    `days`는 기록이 없는 날을 0으로 채워 넣어도 된다. 그런 날은 `nutrition_days`에서
    빠지지만 칼로리 평균과 달성일 계산에는 들어간다(v1 동작).
    """
    if workout_count < 0:
        raise ValueError("workout_count는 0 이상이어야 합니다.")

    calorie_rates = [daily_calorie_rate(day, target.kcal) for day in days]
    avg_calorie_rate = (
        round(sum(calorie_rates) / len(calorie_rates), 1) if calorie_rates else 0.0
    )

    macro_rates = {
        "protein": _average_rate([d.intake.protein_g for d in days], target.protein_g),
        "carb": _average_rate([d.intake.carb_g for d in days], target.carb_g),
        "fat": _average_rate([d.intake.fat_g for d in days], target.fat_g),
    }

    return WeeklyFacts(
        nutrition_days=sum(_has_nutrition(day) for day in days),
        workout_count=workout_count,
        weight_record_count=len(weight_records),
        avg_calorie_rate=avg_calorie_rate,
        avg_protein_rate=macro_rates["protein"],
        avg_carb_rate=macro_rates["carb"],
        avg_fat_rate=macro_rates["fat"],
        achievement_days=sum(
            ACHIEVEMENT_MIN_RATE <= r <= ACHIEVEMENT_MAX_RATE for r in calorie_rates
        ),
        weight_trend=calc_weight_trend(weight_records),
        priority_nutrient=_priority_nutrient(macro_rates),
    )
