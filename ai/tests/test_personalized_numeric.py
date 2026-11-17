from decimal import Decimal

import pytest

from app.rag_chat.personalized_numeric import validate_meaning


@pytest.mark.parametrize("text,summary,result", [
    ("오늘 섭취한 열량은 2000kcal이고 목표는 1550kcal예요.",
     dict(targetKcal=2000, intakeKcal=1550, remainingKcal=450), set()),
    ("오늘 400kcal를 먹었고 운동 목표는 3회예요.",
     dict(targetKcal=2000, intakeKcal=1600, remainingKcal=400, workoutCount=3), set()),
    ("운동 목표는 3회예요.", dict(workoutCount=3), set()),
    ("운동을 스무 번 했어요.", dict(workoutCount=2), set()),
    ("오늘 운동 목표를 달성했어요.", dict(workoutCount=0), set()),
    ("주간 운동 목표를 달성했어요.", dict(workoutCount=2, workoutTarget=3), set()),
    ("이 제품을 120kcal 먹었고, 180kcal는 먹지 않았어요.", {}, {(Decimal(180), "kcal")}),
    ("실제 섭취량은 180kcal가 아니에요.", {}, {(Decimal(180), "kcal")}),
    ("오늘 먹은 열량은 1400kcal예요.", dict(intakeKcal=1400, periodDays=7), set()),
    ("지난주 먹은 열량은 1400kcal예요.",
     dict(intakeKcal=1400, startDate="2026-11-13", endDate="2026-11-13"), set()),
    ("평균 섭취 열량은 2000kcal예요.", dict(avgTargetKcal=2000, avgIntakeKcal=1550), set()),
])
def test_reject_numeric_contradictions(text, summary, result):
    with pytest.raises(ValueError):
        validate_meaning(text, summary, result)


@pytest.mark.parametrize("text,summary,result", [
    ("오늘 섭취한 열량은 1550kcal이고 목표는 2000kcal예요.",
     dict(targetKcal=2000, intakeKcal=1550, remainingKcal=450), set()),
    ("오늘은 목표까지 450 kcal 남았어요.", dict(targetKcal=2000, remainingKcal=450), set()),
    ("목표보다 50kcal 초과했어요.", dict(remainingKcal=-50), set()),
    ("지난주 평균 섭취 열량은 1550kcal예요.", dict(avgIntakeKcal=1550, periodDays=7), set()),
    ("운동은 3회, 목표는 5회예요.", dict(workoutCount=3, workoutTarget=5), set()),
    ("운동을 두 번 했어요.", dict(workoutCount=2), set()),
    ("오늘 운동 목표를 달성했어요.", dict(workoutCount=3, workoutTarget=3), set()),
    ("운동 목표를 달성했는지는 목표 정보가 없어 알 수 없어요.", dict(workoutCount=0), set()),
    ("샐러드 1팩과 두부를 드세요.", dict(intakeKcal=1000), set()),
    ("실제로 먹은 열량은 180kcal예요.", {}, {(Decimal(180), "kcal")}),
    ("실제 섭취량은 30g이에요.", {}, {(Decimal(30), "g")}),
    ("단백질은 48g, 탄수화물은 120g이에요.", dict(proteinG=48, carbG=120), set()),
])
def test_accept_consistent_generated_prose(text, summary, result):
    validate_meaning(text, summary, result)



@pytest.mark.parametrize("text", [
    "운동선수의 단백질 권장량은 체중 1kg당 1.2~2.0g이에요.",
    "운동선수의 단백질 권장량은 체중 1kg당 1.2-2.0g이에요.",
    "단백질은 체중 1kg당 1.6g이 기준이에요.",
    "단백질은 하루 1.2g/kg이 기준이에요.",
    "단백질은 끼니마다 20g씩 나눠 드세요.",
])
def test_per_unit_reference_is_not_an_account_value(text):
    # S15P31E101-769: a reference rate beside "단백질" is not today's recorded protein.
    validate_meaning(text, dict(proteinG=48.9), set())


@pytest.mark.parametrize("text", [
    "오늘 단백질은 50g이고, 기준은 체중 1kg당 1.2~2.0g이에요.",
    # A slash that lists nutrients is not a denominator; swapped values are still rejected.
    "오늘 탄수화물 48.9g/단백질 200g/지방 50g을 드셨어요.",
    "하루당 섭취한 단백질은 50g이에요.",
])
def test_account_value_beside_reference_is_still_checked(text):
    with pytest.raises(ValueError, match="account field value mismatch"):
        validate_meaning(text, dict(proteinG=48.9, carbG=200, fatG=50), set())


def test_count_word_inside_a_word_is_not_an_amount():
    validate_meaning("오늘 식사 기록이 없어서 섭취한 칼로리를 알 수 없어요.", dict(targetKcal=2000, mealCount=0), set())


def test_standalone_count_word_is_still_checked():
    with pytest.raises(ValueError):
        validate_meaning("오늘 한 끼 먹었어요.", dict(mealCount=2), set())
