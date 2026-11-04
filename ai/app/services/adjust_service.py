"""주간 목표 칼로리 조정 계산(S15P31E101-496, REQ-COACH-14). 상태 없는 순수 함수다.

기록한 섭취와 체중 변화로 회원의 실제 소모 칼로리를 칼만 필터로 추정하고, 건강 목표 속도를 더해 새 목표를 만든다.
계산 순서와 초깃값의 근거는 `docs/design/weekly-target-adjustment.md` 2·3장에 있다.
상수는 초깃값이다. `ai/scripts/compare_weekly_adjust.py` 결과로 고칠 수 있다.
"""

from __future__ import annotations

import math
from statistics import mean

from app.schemas.plan import AdjustmentBasis, EstimateState, WeeklyAdjustRequest, WeeklyAdjustResponse
from app.services.trend_service import calc_weight_trend

KCAL_PER_KG = 7700.0
PROCESS_SD = 50.0  # Q: 실제 소모가 한 주 사이에 변하는 정도(kcal)
WEIGHT_NOISE_KG = 0.75  # 체중의 하루 변동(수분 등). 기울기 표준오차 계산에 쓴다
INTAKE_DAY_SD = 400.0  # 기록한 하루 섭취의 흔들림(kcal)
MIN_LOGGED_DAYS = 10
MIN_WEIGH_INS = 4
MAX_STEP_KCAL = 150.0
# 이웃한 체중 기록 차이가 이 값(kg) + 날짜 간격 × 하루 값보다 크면 잘못 입력한 기록으로 보고 조정하지 않는다.
# 정상 기록의 흔들림은 칼만 필터의 R이 반영하므로, 여기서는 입력 실수만 막을 만큼 넉넉하게 둔다(리뷰 U1)
WEIGHT_JUMP_KG = 5.0
WEIGHT_JUMP_KG_PER_DAY = 0.2
# 이번 기간이 말하는 소모가 이 범위 밖이면 계산할 수 없는 값이다. 추정이 0 이하로 가는 것을 막는다
SANE_KCAL = (0.0, 10000.0)

# 주당 체중 변화율(%). 하루 열량 = 체중 × 율 × 7,700 ÷ 7 (Q-COACH-01, 2026-11-03)
WEEKLY_RATE_PERCENT = {"LOSE": -0.5, "MAINTAIN": 0.0, "GAIN": 0.25}
MIN_KCAL = {"FEMALE": 1200.0, "MALE": 1500.0}
BMI_LOSE_STOP = 18.5
BMI_GAIN_STOP = 25.0


def rate_kcal(goal: str, weight_kg: float) -> float:
    """건강 목표 속도를 하루 열량으로 바꾼다. Java `TargetCalculator`와 같은 식이다."""
    return round(weight_kg * WEEKLY_RATE_PERCENT[goal] / 100 * KCAL_PER_KG / 7, 1)


def _bmi_stops(goal: str, weight_kg: float, height_cm: float) -> bool:
    # 소수 둘째 자리로 반올림해 비교한다. 140cm 49kg처럼 정확히 25.0인 BMI가 이진값 오차로 25.000000000000004가 되지 않게 한다.
    # Java TargetCalculator와 같은 규칙이다(S15P31E101-497 리뷰)
    bmi = round(weight_kg / (height_cm / 100) ** 2, 2)
    return (goal == "LOSE" and bmi < BMI_LOSE_STOP) or (goal == "GAIN" and bmi > BMI_GAIN_STOP)


def _slope_se_per_day(req: WeeklyAdjustRequest) -> float:
    """체중 기울기(kg/일)의 표준오차. 기록이 많고 날짜가 고르게 퍼질수록 작다."""
    d0 = min(w.date for w in req.weights)
    xs = [(w.date - d0).days for w in req.weights]
    x_mean = mean(xs)
    sxx = sum((x - x_mean) ** 2 for x in xs)
    return WEIGHT_NOISE_KG / math.sqrt(sxx)


def _has_weight_jump(req: WeeklyAdjustRequest) -> bool:
    rows = sorted(req.weights, key=lambda w: w.date)
    return any(
        abs(b.kg - a.kg) > WEIGHT_JUMP_KG + WEIGHT_JUMP_KG_PER_DAY * (b.date - a.date).days
        for a, b in zip(rows, rows[1:])
    )


def _held(req: WeeklyAdjustRequest, logged_days: int, avg: int | None, reason: str) -> WeeklyAdjustResponse:
    # 기록이 부족한 주의 값으로 추정을 흔들지 않는다. 추정과 목표를 그대로 돌려준다
    return WeeklyAdjustResponse(
        outcome="HELD",
        targetKcal=req.previousTargetKcal,
        estimate=req.estimate,
        basis=AdjustmentBasis(
            avgIntakeKcal=avg,
            loggedDays=logged_days,
            weighIns=len(req.weights),
            estimatedTdeeKcal=req.estimate.tdeeKcal,
            recommendedKcal=req.previousTargetKcal,
            holdReason=reason,
            goalCheckNeeded=_bmi_stops(req.profile.healthGoal, req.profile.weightKg, req.profile.heightCm),
        ),
    )


def weekly_adjust(req: WeeklyAdjustRequest) -> WeeklyAdjustResponse:
    logged = [d.kcal for d in req.intakes if d.mealCount > 0]
    avg = round(mean(logged)) if logged else None
    trend_per_week = calc_weight_trend([(w.date, w.kg) for w in req.weights])
    if len(logged) < MIN_LOGGED_DAYS or len(req.weights) < MIN_WEIGH_INS or trend_per_week is None:
        return _held(req, len(logged), avg, "NOT_ENOUGH_RECORDS")

    # 이번 기간이 말하는 소모: 먹은 양에서 체중 변화만큼을 뺀다
    slope_per_day = trend_per_week / 7
    observed = mean(logged) - slope_per_day * KCAL_PER_KG
    if _has_weight_jump(req) or not SANE_KCAL[0] < observed < SANE_KCAL[1]:
        return _held(req, len(logged), avg, "IMPLAUSIBLE_RECORDS")
    noise = (KCAL_PER_KG * _slope_se_per_day(req)) ** 2 + INTAKE_DAY_SD**2 / len(logged)

    # 칼만 갱신: 더 확신 있는 쪽을 더 믿는다
    predicted = req.estimate.variance + PROCESS_SD**2
    gain = predicted / (predicted + noise)
    tdee = req.estimate.tdeeKcal + gain * (observed - req.estimate.tdeeKcal)
    variance = (1 - gain) * predicted

    # 안전 규칙: BMI 정지 → 주당 변화폭 → 성별 하한
    profile = req.profile
    goal_check = _bmi_stops(profile.healthGoal, profile.weightKg, profile.heightCm)
    rate = 0.0 if goal_check else rate_kcal(profile.healthGoal, profile.weightKg)
    previous = req.previousTargetKcal
    target = min(max(tdee + rate, previous - MAX_STEP_KCAL), previous + MAX_STEP_KCAL)
    target = round(max(target, MIN_KCAL[profile.gender]), 1)

    return WeeklyAdjustResponse(
        outcome="ADJUSTED",
        targetKcal=target,
        estimate=EstimateState(tdeeKcal=round(tdee, 1), variance=round(variance, 1)),
        basis=AdjustmentBasis(
            avgIntakeKcal=avg,
            loggedDays=len(logged),
            weighIns=len(req.weights),
            weightKgPerWeek=trend_per_week,
            estimatedTdeeKcal=round(tdee, 1),
            recommendedKcal=target,
            goalCheckNeeded=goal_check,
        ),
    )
