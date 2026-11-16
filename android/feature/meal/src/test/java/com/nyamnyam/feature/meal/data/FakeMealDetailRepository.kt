package com.nyamnyam.feature.meal.data

import com.nyamnyam.feature.meal.data.model.MealDetail
import com.nyamnyam.feature.meal.data.model.MealDetailItem
import com.nyamnyam.feature.meal.data.model.MealPhoto
import com.nyamnyam.feature.meal.data.model.Nutrition
import com.nyamnyam.feature.meal.data.model.RecognitionStatus
import java.math.BigDecimal
import java.time.LocalDateTime

/**
 * 식사 상세 ViewModel 단위 테스트에서 생성자로 넘기는 대역(Hilt 없이, ADR-06).
 * 돌려줄 식사나 던질 예외를 바꿔 가며 다시 불러오기를 확인한다. [nextMeals]에 넣은 식사는 [meal]보다 먼저 차례로 돌려준다.
 * 사진은 주소별로 바이트나 예외를 정한다.
 */
class FakeMealDetailRepository : MealDetailRepository {
    var meal: MealDetail? = null
    val nextMeals = ArrayDeque<MealDetail>()
    var mealFailure: Exception? = null

    /** 호출마다 차례로 꺼내 던질 예외. null 칸은 그 차례의 호출을 성공시킨다 */
    val nextMealFailures = ArrayDeque<Exception?>()
    val photos = mutableMapOf<String, ByteArray>()
    val photoFailures = mutableMapOf<String, Exception>()
    var photoFailure: Exception? = null
    val mealRequests = mutableListOf<Long>()
    val photoRequests = mutableListOf<String>()
    val photoMealIds = mutableListOf<Long>()

    override suspend fun loadPhoto(
        mealId: Long,
        photoUrl: String,
    ): ByteArray {
        photoMealIds += mealId
        return loadPhoto(photoUrl)
    }

    override suspend fun loadMeal(mealId: Long): MealDetail {
        mealRequests += mealId
        mealFailure?.let { throw it }
        nextMealFailures.removeFirstOrNull()?.let { throw it }
        return nextMeals.removeFirstOrNull() ?: checkNotNull(meal) { "테스트가 식사를 정하지 않았다" }
    }

    override suspend fun loadPhoto(photoUrl: String): ByteArray {
        photoRequests += photoUrl
        photoFailure?.let { throw it }
        photoFailures[photoUrl]?.let { throw it }
        return checkNotNull(photos[photoUrl]) { "테스트가 사진을 정하지 않았다" }
    }

    companion object {
        val NUTRITION = Nutrition(BigDecimal(560), BigDecimal(86), BigDecimal(22), BigDecimal("14.3"))

        fun detail(
            id: Long = 42,
            eatenAt: LocalDateTime = LocalDateTime.of(2026, 10, 26, 12, 31),
            items: List<MealDetailItem> = listOf(MealDetailItem("비빔밥", 300, NUTRITION, candidateRegionNo = null, candidateRank = null)),
            photo: MealPhoto? = null,
        ) = MealDetail(id = id, mealType = "LUNCH", eatenAt = eatenAt, items = items, total = NUTRITION, photo = photo)

        /** 사진 인식 [recognitionId]의 테스트용 사진 주소. 같은 사진의 새 주소는 [version]을 바꿔 만든다 */
        fun photoUrl(
            recognitionId: Long = 7,
            version: Int = 1,
        ): String = "https://photos.test/meal-photos/$recognitionId.jpeg?v=$version"

        fun photo(
            recognitionId: Long = 7,
            status: RecognitionStatus = RecognitionStatus.RECOGNIZED,
            photoUrl: String? = photoUrl(recognitionId),
        ) = MealPhoto(
            recognitionId = recognitionId,
            photoUrl = photoUrl,
            status = status,
            corrected = if (status == RecognitionStatus.RECOGNIZED) false else null,
            candidates = emptyList(),
        )
    }
}
