package com.nyamnyam.feature.meal.data.model

import java.time.LocalDateTime

/**
 * 저장한 식사 하나의 상세(`MealDetailResponse`, REQ-MEAL-08). 서버 값을 그대로 옮기며 메모리에만 둔다(ADR-0023).
 *
 * @property mealType 식사 구분 이름(`BREAKFAST`, `LUNCH`, `DINNER`, `SNACK`)
 * @property eatenAt 식사한 한국 시각
 * @property items 저장한 순서대로의 음식 항목
 * @property total 서버가 반올림한 항목 값을 더한 합계(Q-MEAL-19)
 * @property photo 사진과 원본 인식. 사진 없이 기록한 식사면 null이다
 */
data class MealDetail(
    val id: Long,
    val mealType: String,
    val eatenAt: LocalDateTime,
    val items: List<MealDetailItem>,
    val total: Nutrition,
    val photo: MealPhoto?,
)

/**
 * 음식 항목 하나.
 *
 * @property grams 음식 목록의 양(그램). 목록에 없는 음식은 양이 없어 null이다
 * @property nutrition 서버가 반올림한 항목 영양. 목록에 없는 음식은 영양을 모르므로 0 대신 null이다
 * @property candidateRegionNo 이 항목이 온 인식 후보의 영역 번호. 후보에서 오지 않은 항목은 null이다
 * @property candidateRank 이 항목이 온 인식 후보의 영역 안 순번. 후보에서 오지 않은 항목은 null이다
 */
data class MealDetailItem(
    val name: String,
    val grams: Int?,
    val nutrition: Nutrition?,
    val candidateRegionNo: Int?,
    val candidateRank: Int?,
)

/**
 * 식사 사진과 모델의 원본 인식.
 *
 * @property recognitionId 사진 인식 ID. 상세를 다시 받았을 때 같은 사진인지 가른다
 * @property photoUrl 사진을 받는 주소(S3 GET presigned URL, 10분 유효). 인증 헤더 없이 받는다. S3로 옮기기 전의 옛 사진이면 null이다
 * @property corrected 회원이 인식된 음식을 고쳤는지(Q-MEAL-17). 인식에 실패했으면 null이다
 * @property candidates 모델이 인식한 원본 후보. 영역 번호, 순번 차례이며 인식에 실패했으면 비어 있다
 */
data class MealPhoto(
    val recognitionId: Long,
    val photoUrl: String?,
    val status: RecognitionStatus,
    val corrected: Boolean?,
    val candidates: List<RecognitionCandidate>,
)

enum class RecognitionStatus { RECOGNIZED, FAILED }

/**
 * 모델이 인식한 원본 후보 하나. 회원이 고치기 전의 값이다(REQ-MEAL-04).
 *
 * @property regionNo 후보가 속한 인식 영역의 번호(S15P31E101-660)
 * @property rank 영역 안의 순번
 * @property grams 추정한 양. 목록에 없는 음식이면 null이다
 * @property nutrition 추정한 양의 영양. 목록에 없는 음식이면 null이다
 * @property foodId 음식 목록의 음식 ID. 목록에 없는 음식이면 null이다. 식사 고치기의 음식 시트가 이 후보로 바꿀 때 쓴다
 * @property nutritionPer100g 100그램당 영양. 목록에 없는 음식이면 null이다
 */
data class RecognitionCandidate(
    val regionNo: Int,
    val rank: Int,
    val name: String,
    val grams: Int?,
    val nutrition: Nutrition?,
    val foodId: Long? = null,
    val nutritionPer100g: Nutrition? = null,
)
