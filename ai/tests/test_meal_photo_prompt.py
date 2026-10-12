import json

import pytest

from app.services.meal_photo_prompt import (
    PHOTO_PROMPT_TEMPLATE,
    build_photo_prompt,
)


def test_식사_구분을_치환한다():
    prompt = build_photo_prompt("LUNCH")

    assert "식사 유형: LUNCH" in prompt
    assert "{meal_type}" not in prompt


def test_JSON_예시의_중괄호를_보존한다():
    prompt = build_photo_prompt("DINNER")
    start = prompt.index('{"detected_items"')
    end = prompt.index("}\n\n음식이") + 1

    example = prompt[start:end].replace("숫자", "0")
    parsed = json.loads(example)

    assert set(parsed) == {"detected_items", "ai_comment"}
    assert set(parsed["detected_items"][0]) == {
        "name",
        "estimated_grams",
        "kcal",
        "protein_g",
        "carb_g",
        "fat_g",
    }


def test_중복_금지_규칙이_양방향으로_들어있다():
    # 이 규칙이 빠지면 요리와 재료가 함께 나와 kcal이 이중 계산된다(v1 실측).
    assert "요리 전체와 그 구성 재료를 동시에 나열하지 마세요" in PHOTO_PROMPT_TEMPLATE
    assert "요리 이름 하나로만 보고하고" in PHOTO_PROMPT_TEMPLATE
    assert "전체를 묶는 이름은 넣지 마세요" in PHOTO_PROMPT_TEMPLATE


def test_식사_구분_앞뒤_공백을_제거한다():
    assert "식사 유형: SNACK\n" in build_photo_prompt("  SNACK ")


@pytest.mark.parametrize("meal_type", ["", "   "])
def test_빈_식사_구분은_거부한다(meal_type):
    with pytest.raises(ValueError):
        build_photo_prompt(meal_type)
