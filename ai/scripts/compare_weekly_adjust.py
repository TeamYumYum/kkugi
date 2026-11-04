"""가상 회원으로 주간 목표 조정 방식을 비교한다(S15P31E101-496 플랜 3장 대체 검증).

진짜 소모 칼로리를 아는 가상 회원을 시드 고정으로 만들고, 세 방식을 12주 동안 적용한다.
- B0 조정 없음: 첫 목표를 그대로 둔다
- B1 v1 규칙: `trend_service.calc_calorie_adjustment`(체중 기울기가 기준을 넘으면 ±100kcal)
- B3 새 방식: `adjust_service.weekly_adjust`(칼만 갱신 + 속도 + 안전 규칙)
가상 회원의 가정은 `docs/design/weekly-target-adjustment.md` 3장이다. 표준 라이브러리만 쓴다.

실행(저장소 루트): python ai/scripts/compare_weekly_adjust.py [--users 300] [--seed 496]
"""

from __future__ import annotations

import argparse
import random
import sys
from datetime import date, timedelta
from pathlib import Path
from statistics import mean

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from app.schemas.plan import WeeklyAdjustRequest  # noqa: E402
from app.services import adjust_service  # noqa: E402
from app.services.trend_service import calc_calorie_adjustment, calc_weight_trend  # noqa: E402

WEEKS = 12
D0 = date(2026, 1, 5)  # 월요일
FORMULA_ERROR_SD = 0.10  # 공식 TDEE의 개인 오차(비율)
DAILY_INTAKE_SD = 0.10  # 목표 대비 실제 섭취의 하루 흔들림(비율)
ADAPT_KCAL_PER_KG = 25.0  # 대사 적응: 1kg 감소당 소모 감소
MISS_RATE = 0.20  # 식사를 기록하지 않는 날의 비율


class User:
    def __init__(self, rng: random.Random):
        self.gender = rng.choice(["FEMALE", "MALE"])
        self.height = rng.uniform(155, 172) if self.gender == "FEMALE" else rng.uniform(165, 185)
        bmi = rng.uniform(20, 30)
        self.weight0 = bmi * (self.height / 100) ** 2
        self.goal = rng.choices(["LOSE", "MAINTAIN", "GAIN"], weights=[6, 3, 1])[0]
        self.true_tdee0 = max(1500.0, rng.gauss(2000 if self.gender == "FEMALE" else 2500, 250))
        self.under = rng.uniform(0.0, 0.30)  # 과소 기록 비율
        self.weigh_per_week = rng.randint(2, 7)
        self.weight_sd = rng.uniform(0.5, 1.0)
        self.formula_tdee = self.true_tdee0 * (1 + rng.gauss(0, FORMULA_ERROR_SD))

    def desired_kg_per_week(self, weight: float) -> float:
        return weight * adjust_service.WEEKLY_RATE_PERCENT[self.goal] / 100


def _first_target(u: User) -> float:
    rate = adjust_service.rate_kcal(u.goal, u.weight0)
    # 서버(TargetCalculator)처럼 소수 첫째 자리로 반올림해 저장한다
    return round(max(u.formula_tdee + rate, adjust_service.MIN_KCAL[u.gender]), 1)


def simulate(u: User, method: str, seed: int) -> dict:
    rng = random.Random(seed)
    weight = u.weight0
    target = _first_target(u)
    estimate = (u.formula_tdee, 300.0**2)
    days: list[tuple[date, int, int]] = []  # (날짜, 기록 kcal, 식사 수)
    weighs: list[tuple[date, float]] = []
    targets, est_err, speed_err, violations = [target], [], [], 0

    for week in range(WEEKS):
        start_weight = weight
        weigh_days = set(rng.sample(range(7), u.weigh_per_week))
        for d in range(7):
            day = D0 + timedelta(days=week * 7 + d)
            true_tdee = u.true_tdee0 - ADAPT_KCAL_PER_KG * max(0.0, u.weight0 - weight)
            # 회원은 기록 기준의 목표만큼 먹는다. 과소 기록 때문에 실제로는 더 먹는다
            actual = target / (1 - u.under) * (1 + rng.gauss(0, DAILY_INTAKE_SD))
            weight += (actual - true_tdee) / adjust_service.KCAL_PER_KG
            logged = rng.random() >= MISS_RATE
            days.append((day, round(actual * (1 - u.under)) if logged else 0, 3 if logged else 0))
            if d in weigh_days:
                weighs.append((day, round(weight + rng.gauss(0, u.weight_sd), 1)))

        speed_err.append(abs((weight - start_weight) - u.desired_kg_per_week(start_weight)))
        today = D0 + timedelta(days=(week + 1) * 7)
        window = [x for x in days if x[0] >= today - timedelta(days=14)]
        window_w = [x for x in weighs if x[0] >= today - timedelta(days=14)]
        previous = target

        if method == "B1":
            trend = calc_weight_trend(window_w)
            target, _ = calc_calorie_adjustment(target, u.goal, trend, u.gender)
        elif method == "B3":
            req = WeeklyAdjustRequest.model_validate({
                "estimate": {"tdeeKcal": estimate[0], "variance": estimate[1]},
                "previousTargetKcal": target,
                "profile": {"gender": u.gender, "heightCm": u.height,
                            "weightKg": window_w[-1][1] if window_w else u.weight0, "healthGoal": u.goal},
                "intakes": [{"date": d.isoformat(), "kcal": k, "mealCount": m} for d, k, m in window],
                "weights": [{"date": d.isoformat(), "kg": kg} for d, kg in window_w],
            })
            res = adjust_service.weekly_adjust(req)
            target, estimate = res.targetKcal, (res.estimate.tdeeKcal, res.estimate.variance)

        # 추정 오차는 "기록 기준"의 실제 소모와 비교한다. 과소 기록하는 회원의 목표도 기록 기준이기 때문이다
        true_logged = (u.true_tdee0 - ADAPT_KCAL_PER_KG * max(0.0, u.weight0 - weight)) * (1 - u.under)
        est_err.append(abs(estimate[0] - true_logged))
        targets.append(target)
        if target < adjust_service.MIN_KCAL[u.gender] or abs(target - previous) > adjust_service.MAX_STEP_KCAL + 1e-6:
            violations += 1

    return {
        "est_err_w4": est_err[3], "est_err_w8": est_err[7], "est_err_w12": est_err[11],
        "speed_err": mean(speed_err[4:]),
        "wobble": mean(abs(b - a) for a, b in zip(targets, targets[1:])),
        "violations": violations,
    }


def main() -> None:
    sys.stdout.reconfigure(encoding="utf-8")
    parser = argparse.ArgumentParser()
    parser.add_argument("--users", type=int, default=300)
    parser.add_argument("--seed", type=int, default=496)
    args = parser.parse_args()
    rng = random.Random(args.seed)
    users = [User(rng) for _ in range(args.users)]

    rows = []
    for method, label in (("B0", "B0 조정 없음"), ("B1", "B1 v1 규칙"), ("B3", "B3 새 방식")):
        results = [simulate(u, method, args.seed + i) for i, u in enumerate(users)]
        rows.append((label, {k: mean(r[k] for r in results) for k in results[0]}))

    print(f"가상 회원 {args.users}명, {WEEKS}주, 시드 {args.seed}\n")
    print("| 방식 | 추정 오차 4주(kcal) | 8주 | 12주 | 체중 속도 오차(kg/주, 5-12주) | 목표 주간 변화(kcal) | 안전 위반(회/명) |")
    print("| --- | --- | --- | --- | --- | --- | --- |")
    for label, m in rows:
        print(f"| {label} | {m['est_err_w4']:.0f} | {m['est_err_w8']:.0f} | {m['est_err_w12']:.0f} | "
              f"{m['speed_err']:.3f} | {m['wobble']:.0f} | {m['violations']:.2f} |")


if __name__ == "__main__":
    main()
