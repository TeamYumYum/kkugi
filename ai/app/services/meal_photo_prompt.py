"""사진 식사 인식용 Claude Vision 프롬프트(v1 이식).

v2 Vision 베이스 모델은 미정이다(plan.md 9장). 외부 Vision API(Claude)로 가거나 자체 모델의
비교 기준선이 필요할 때 쓰도록, v1에서 실측으로 다듬은 프롬프트를 그대로 옮겨 둔다.
응답 형식(`detected_items`)은 v1 형식이며 Meal 응답 계약이 정해지면 맞춘다.

중복 금지 규칙은 v1에서 2026-09-12 실측으로 채택했다. 없을 때 모델이 요리 전체와
구성 재료를 동시에 내놓아("카츠동" + 돈카츠·계란·흰쌀밥·…) 합계 kcal이 정답의 1.97배가
됐다. 앱이 항목 kcal을 합산해 총 칼로리로 보여주므로 기록이 두 배로 남는 결함이다.
이 규칙으로 음식명 F1이 0.377에서 0.773으로, 과검출이 49건에서 7건으로 바뀌었다.
근거는 ml/evaluation/v1-photo-meal-findings.md.
"""

MEAL_TYPE_PLACEHOLDER = "{meal_type}"

# str.format을 쓰면 안 된다 — JSON 예시의 중괄호를 포맷 필드로 해석해 KeyError가 난다.
# build_photo_prompt()로 치환한다.
PHOTO_PROMPT_TEMPLATE = (
    "이 사진에 있는 음식을 모두 감지하고 영양소를 추정해주세요. "
    "식사 유형: {meal_type}\n\n"
    "한 가지 규칙을 반드시 지키세요. 요리 전체와 그 구성 재료를 동시에 "
    "나열하지 마세요. 덮밥·비빔밥·김밥처럼 이름이 있는 한 그릇 요리라면 "
    "요리 이름 하나로만 보고하고, 재료를 따로 쪼개지 마세요. 반대로 반찬이 "
    "칸칸이 담겨 각각이 독립된 음식이라면 각각을 보고하고 전체를 묶는 "
    "이름은 넣지 마세요. 둘을 같이 내면 칼로리가 두 번 계산됩니다.\n\n"
    "아래 JSON 형식으로만 응답하세요 (다른 텍스트 없이):\n"
    '{"detected_items": [{"name": "음식명(한국어)", "estimated_grams": 숫자, '
    '"kcal": 숫자, "protein_g": 숫자, "carb_g": 숫자, "fat_g": 숫자}], '
    '"ai_comment": "한 문장 한국어 코멘트"}\n\n'
    "음식이 감지되지 않으면 detected_items를 빈 배열로 반환하세요."
)

# v1 실측에서 쓴 출력 상한. 항목이 많은 도시락 사진도 잘리지 않았다.
PHOTO_MAX_TOKENS = 800


def build_photo_prompt(meal_type: str) -> str:
    """식사 구분(BREAKFAST·LUNCH·DINNER·SNACK 등)을 넣은 프롬프트를 만든다."""
    if not meal_type or not meal_type.strip():
        raise ValueError("meal_type이 비어 있습니다.")
    return PHOTO_PROMPT_TEMPLATE.replace(MEAL_TYPE_PLACEHOLDER, meal_type.strip())
