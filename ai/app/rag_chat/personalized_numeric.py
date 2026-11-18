"""Reject explicit numeric contradictions without changing generated prose.

This is a conservative consistency guard for recognizable account claims. It
is not a general natural-language entailment proof.
"""
import re
from datetime import date
from decimal import Decimal


_NUM = r"-?\d+(?:,\d{3})*(?:\.\d+)?"
_COUNTS = dict(zip("한 두 세 네 다섯 여섯 일곱 여덟 아홉 열 열한 열두 열세 열네 열다섯 열여섯 열일곱 열여덟 열아홉 스무".split(), range(1, 21)))
_COUNT_PATTERN = "|".join(sorted(_COUNTS, key=len, reverse=True))
# A count word only starts a word: "섭취한 칼로리" has no amount.
_AMOUNT = re.compile(rf"({_NUM}|(?<![가-힣])(?:{_COUNT_PATTERN}))\s*(kcal|칼로리|킬로칼로리|g|그램|%|퍼센트|회|번|끼|일)", re.I)
_UNITS = {"칼로리": "kcal", "킬로칼로리": "kcal", "그램": "g", "퍼센트": "%", "번": "회"}
_CLAUSE = re.compile(r"(?<!\d)[.!?,;\n]|[.!?,;](?!\d)")
_NEGATIVE = re.compile(r"아니|않|못|아닌|아닙|아녜|없")
# A per-unit reference ("체중 1kg당 1.2~2.0g", "1.2g/kg", "끼니마다 20g") is a rate, not a recorded amount.
# A hyphen range ("1.2-2.0g") leaves its "-" on the second value, so the separator is optional here.
_PER_BEFORE = re.compile(rf"(?:당|마다)\s*(?:{_NUM}\s*[~–-]?\s*)?$")
# Only a denominator unit; "48.9g/단백질 200g" lists amounts and must still be checked.
_PER_AFTER = re.compile(r"^\s*/\s*(?:kg|체중|일|하루|끼|회)", re.I)
_ROLES = {
    "kcal": [(r"목표", "targetKcal"), (r"섭취|먹은|먹었|드신", "intakeKcal"),
             (r"남은|남았|남아|여유|잔여|초과", "remainingKcal")],
    "g": [(r"탄수화물", "carbG"), (r"단백질", "proteinG"), (r"지방", "fatG")],
    "%": [(r"탄수화물", "carbRate"), (r"단백질", "proteinRate"), (r"지방", "fatRate")],
    "회": [(r"운동", "workoutCount"), (r"목표", "workoutTarget")],
    "끼": [(r"식사|끼니|기록|먹", "mealCount")],
    "일": [(r"기록한|기록한 날|기록 일수", "loggedDays"), (r"기간", "periodDays")],
}


def _role(left, right, unit):
    choices = _ROLES.get(unit, ())
    # The closest preceding subject identifies the value. A trailing predicate
    # resolves forms such as "400 kcal를 먹었어요" and "450 kcal 남았어요".
    found = [(m.end(), key) for pattern, key in choices for m in re.finditer(pattern, left)]
    key = max(found, default=(0, None))[1]
    if unit == "kcal" and re.search(r"남았|남아|남아요|초과", right):
        return "remainingKcal"
    if key is None:
        found = [(m.start(), key) for pattern, key in choices for m in re.finditer(pattern, right)]
        key = min(found, default=(0, None))[1]
    return key


def _period_days(summary):
    if summary.get("startDate") and summary.get("endDate"):
        return (date.fromisoformat(summary["endDate"]) - date.fromisoformat(summary["startDate"])).days + 1
    return summary.get("periodDays")


def _workout_goal(clause, summary):
    if "workoutCount" not in summary or not re.search(r"운동.*목표|목표.*운동", clause):
        return
    achievement = re.search(r"달성했|달성한|달성이에|채웠|완료했|도달했", clause)
    if not achievement or _NEGATIVE.search(clause[achievement.end():]):
        return
    if "workoutTarget" not in summary or summary["workoutCount"] < summary["workoutTarget"]:
        raise ValueError("unsupported workout goal achievement")


def validate_meaning(text, summary, result):
    """Raise on explicit field swaps, period swaps or negated proven results."""
    found_result = not result
    days = _period_days(summary)
    for clause in _CLAUSE.split(text):
        matches = list(_AMOUNT.finditer(clause))
        _workout_goal(clause, summary)
        for index, match in enumerate(matches):
            value = Decimal(_COUNTS[match[1]]) if match[1] in _COUNTS else Decimal(match[1].replace(",", ""))
            unit = _UNITS.get(match[2].lower(), match[2].lower())
            left = clause[matches[index - 1].end() if index else 0:match.start()]
            right = clause[match.end():matches[index + 1].start() if index + 1 < len(matches) else len(clause)]
            key = None if _PER_BEFORE.search(left) or _PER_AFTER.search(right) else _role(left, right, unit)
            if (value, unit) in result:
                if _NEGATIVE.search(right):
                    raise ValueError("negated calculation result")
                found_result = True
            elif result and key == "intakeKcal" and any(u == unit for _, u in result):
                raise ValueError("intake contradicts calculation result")
            if not summary or key is None:
                continue
            if key in {"targetKcal", "intakeKcal"} and "평균" in clause:
                key = {"targetKcal": "avgTargetKcal", "intakeKcal": "avgIntakeKcal"}[key]
            if key not in summary:
                raise ValueError("unavailable account field")
            expected = Decimal(str(summary[key]))
            if key == "remainingKcal" and expected < 0 and "초과" in clause:
                expected = abs(expected)
            if value != expected:
                raise ValueError("account field value mismatch")
            if days and days > 1 and re.search(r"오늘|금일", clause):
                raise ValueError("account period mismatch")
            if days == 1 and re.search(r"지난주|지난\s*주|최근\s*7일|최근\s*일주일", clause):
                raise ValueError("account period mismatch")
    if not found_result:
        raise ValueError("calculation result missing")

