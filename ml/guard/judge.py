"""회귀·개선 판정과 P1~P4 진단 판정표(S15P31E101-428 플랜 2.10, 427 플랜 2.4·2.7).

수치는 코드에 쓰지 않고 규칙 파일에서 읽는다. 비율 비교는 % 실수 대신 정수 개수와 분모로 한다.
임계값은 천분율 정수(1%p = 10)다. `a/A - b/B >= t/1000`을 `1000*(a*B - b*A) >= t*A*B`로 계산하므로
−0.5%p 같은 경계에서 반올림 오차가 없다.
"""

from __future__ import annotations

from dataclasses import dataclass

from guard import rules as rules_mod
from guard.exit_codes import INPUT_REJECTED, GuardError


@dataclass(frozen=True)
class Rate:
    correct: int
    total: int
    precision: str | None = None

    def __post_init__(self) -> None:
        if type(self.correct) is not int or type(self.total) is not int or self.total <= 0 or not 0 <= self.correct <= self.total:
            raise GuardError(INPUT_REJECTED, f"개수와 분모가 맞지 않는다: {self.correct}/{self.total}")


def diff_ge(a: Rate, b: Rate, permille: int) -> bool:
    """a − b ≥ permille/1000 (비율 차이, 정수 계산)."""
    return 1000 * (a.correct * b.total - b.correct * a.total) >= permille * a.total * b.total


def diff_gt(a: Rate, b: Rate, permille: int) -> bool:
    return 1000 * (a.correct * b.total - b.correct * a.total) > permille * a.total * b.total


def _require_precision(rules: dict, *rates: Rate) -> None:
    expected = rules_mod.require(rules, "judgement", "precision")
    wrong = [r for r in rates if r.precision != expected]
    if wrong:
        raise GuardError(INPUT_REJECTED, f"판정은 {expected}끼리 한다: {[r.precision for r in wrong]}")


def _require_baseline(rules: dict, name: str, *rates: Rate) -> None:
    """기준 모델 값의 정밀도가 규칙 `judgement.regression.baseline_precision`과 같은지 본다(U7). 비면 코드 2."""
    expected = rules_mod.require(rules, "judgement", "regression", "baseline_precision", name)
    wrong = [r.precision for r in rates if r.precision != expected]
    if wrong:
        raise GuardError(INPUT_REJECTED, f"{name} 기준 값은 {expected}여야 한다: {wrong}")


def regression(candidate: Rate, v3: Rate, production: Rate, per_class: dict[str, dict[str, Rate]], rules: dict) -> dict:
    """게이트 절반의 기존396 Top1 회귀 게이트. v3 조건과 Production 조건을 따로 판정한다(T15·T30).

    `per_class`는 {"candidate": {코드: Rate}, "v3": {...}, "production": {...}}다. 기준보다 5%p 넘게 떨어진 클래스를
    기준별로 낸다. 목록은 보고용이며 통과 조건이 아니다.
    """
    cfg = rules_mod.require(rules, "judgement", "regression")
    _require_precision(rules, candidate, *per_class.get("candidate", {}).values())
    _require_baseline(rules, "v3", v3, *per_class.get("v3", {}).values())
    _require_baseline(rules, "production", production, *per_class.get("production", {}).values())
    ge = {"v3": diff_ge(candidate, v3, 0), "production": diff_ge(candidate, production, 0)}
    drop = int(cfg["class_drop_permille"])
    drops = {}
    for base in cfg["class_drop_baselines"]:
        cand, ref = per_class.get("candidate", {}), per_class.get(base, {})
        drops[base] = sorted(c for c in cand.keys() & ref.keys() if diff_gt(ref[c], cand[c], drop))
    return {"pass": all(ge[b] for b in cfg["must_be_ge"]), "ge_v3": ge["v3"], "ge_production": ge["production"],
            "class_drops": drops}


def improvement(cand_detected: Rate, base_detected: Rate, cand_gt: Rate, base_gt: Rate, rules: dict) -> dict:
    """v2 val 개선 판정. 탐지 크롭 Top5가 B8 INT8보다 높고, 정답 크롭 Top5 하락이 한도 이내다(T29·T44)."""
    _require_precision(rules, cand_detected, base_detected, cand_gt, base_gt)
    cfg = rules_mod.require(rules, "judgement", "improvement")
    rises = diff_gt(cand_detected, base_detected, 0)
    within = diff_ge(cand_gt, base_gt, -int(cfg["guard_max_drop_permille"]))
    return {"pass": rises and within, "detected_crop_rises": rises, "gt_crop_within_limit": within}


def p1_recovered(b8_s1: Rate, v3_s1: Rate, rules: dict) -> bool:
    """기존79 S1이 v3 대비 −5%p 이내로 회복됐는가."""
    return diff_ge(b8_s1, v3_s1, int(rules_mod.require(rules, "diagnosis", "p1_recovery_permille")))


def p3_b8_ge_v3(b8_int8: Rate, v3: Rate, rules: dict) -> bool:
    _require_precision(rules, b8_int8)
    _require_baseline(rules, "v3", v3)
    return diff_ge(b8_int8, v3, 0)


def p2_preprocessing_effect(with_v3_rule: Rate, with_own_rule: Rate, rules: dict) -> bool:
    """크롭 규칙만 바꿨을 때 기존79 S1이 5%p 이상 달라지면 전처리 요인 있음."""
    t = int(rules_mod.require(rules, "diagnosis", "p2_change_permille"))
    return diff_ge(with_v3_rule, with_own_rule, t) or diff_ge(with_own_rule, with_v3_rule, t)


def lookup(p1: bool, p3: bool, rules: dict) -> dict:
    for row in rules_mod.require(rules, "diagnosis", "table"):
        if row["p1_recovered"] is p1 and row["p3_b8_ge_v3"] is p3:
            return row
    raise GuardError(INPUT_REJECTED, f"판정표에 없는 경우: P1={p1}, P3={p3}")


def diagnose(p1_full: tuple[Rate, Rate], p1_subsets: list[tuple[Rate, Rate]], p3: tuple[Rate, Rate], rules: dict) -> dict:
    """P1·P3로 판정표를 찾고, 군집 하나를 뺀 하위 자료 중 하나라도 판정이 다르면 불안정으로 표시한다(T27).

    `p1_*`는 (B8 S1, v3 S1), `p3`는 (B8 INT8, v3)다. 불안정이면 모든 대책을 후보로 남긴다.
    """
    clusters = int(rules_mod.require(rules, "diagnosis", "clusters"))
    if len(p1_subsets) != clusters:
        raise GuardError(INPUT_REJECTED, f"하위 자료는 군집 수 {clusters}개다: {len(p1_subsets)}")
    p3_result = p3_b8_ge_v3(*p3, rules)
    row = lookup(p1_recovered(*p1_full, rules), p3_result, rules)
    sub_verdicts = [lookup(p1_recovered(b8, v3, rules), p3_result, rules)["verdict"] for b8, v3 in p1_subsets]
    unstable = any(v != row["verdict"] for v in sub_verdicts)
    remedies = list(row["remedies"])
    if unstable:
        for r in rules["diagnosis"]["table"]:
            remedies += [x for x in r["remedies"] if x not in remedies]
    return {"verdict": row["verdict"], "unstable": unstable, "subset_verdicts": sub_verdicts, "remedies": remedies}


def sample_short(n: int, rules: dict) -> bool:
    """신규 클래스 val n이 기준 미만이면 표본 부족."""
    return n < int(rules_mod.require(rules, "judgement", "new_class_min_n"))
