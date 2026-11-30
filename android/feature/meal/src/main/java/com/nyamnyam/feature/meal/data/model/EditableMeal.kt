package com.nyamnyam.feature.meal.data.model

import java.math.BigDecimal
import java.time.LocalDateTime

/**
 * 수정 화면이 고치는 저장된 식사(`MealDetailResponse`, REQ-MEAL-09). 메모리에만 둔다(ADR-0023).
 *
 * @property eatenAt 식사한 한국 시각
 * @property mealType 식사 구분 이름(`BREAKFAST`, `LUNCH`, `DINNER`, `SNACK`)
 * @property items 저장한 순서대로의 음식
 * @property version 읽은 시점의 식사 행 버전. 수정·삭제 때 `If-Match`로 보내, 그사이 다른 기기가 바꿨으면 서버가 거절한다(meal.md 7장)
 */
data class EditableMeal(
    val id: Long,
    val eatenAt: LocalDateTime,
    val mealType: String,
    val items: List<EditableMealItem>,
    val totalKcal: BigDecimal,
    val version: Long,
)

/**
 * 저장된 음식 하나.
 *
 * @property foodId 음식 목록의 음식 ID. 목록에 없는 음식(직접 입력)이면 null이다
 * @property grams 목록 음식의 양. 직접 입력이면 null이다
 * @property nutrition 서버가 저장 당시 영양으로 계산해 반올림한 이 항목의 값. 100g당 값이 아니다(Q-MEAL-19). 직접 입력이면 null이다
 * @property candidateRegionNo 사진 인식 후보에서 온 항목의 영역 번호. [candidateRank]와 함께 수정 요청에 그대로 다시 보낸다
 * @property candidateRank 사진 인식 후보에서 온 항목의 영역 안 순번. 수정 요청에 그대로 다시 보내야 사진 연결이 유지된다
 */
data class EditableMealItem(
    val foodId: Long?,
    val foodName: String,
    val grams: Int?,
    val nutrition: Nutrition?,
    val candidateRegionNo: Int?,
    val candidateRank: Int?,
)

/**
 * 수정 요청 하나(`MealChangeRequest`). 항목 모양 규칙은 [MealChangeItem]에 있다.
 *
 * @property eatenAt 오프셋이 있는 ISO-8601 시각(+09:00)
 */
data class MealChangeInput(
    val eatenAt: String,
    val mealType: String,
    val items: List<MealChangeItem>,
)

/**
 * 목록 음식은 [foodId]와 [grams]만, 직접 입력은 [foodName]만 채운다.
 * [candidateRegionNo]와 [candidateRank]는 사진 후보에서 온 항목에만 있고 함께 보낸다.
 */
data class MealChangeItem(
    val foodId: Long? = null,
    val grams: Int? = null,
    val foodName: String? = null,
    val candidateRegionNo: Int? = null,
    val candidateRank: Int? = null,
)
