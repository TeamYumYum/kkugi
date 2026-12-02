package com.nyamnyam.feature.meal.ui.mealedit

import com.nyamnyam.feature.meal.data.MealMutationRepository
import com.nyamnyam.feature.meal.data.model.EditableMeal
import com.nyamnyam.feature.meal.data.model.EditableMealItem
import com.nyamnyam.feature.meal.data.model.MealChangeInput
import com.nyamnyam.feature.meal.data.model.Nutrition
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/** 응답을 정해 두고 받은 요청을 기록하는 가짜 저장소. 응답 전 상태를 보려면 [change]·[delete]를 지연 함수로 바꾼다 */
class FakeMealMutationRepository(
    var meal: EditableMeal = todayMeal(),
) : MealMutationRepository {
    var loadFailure: Exception? = null
    var change: suspend (MealChangeInput) -> Unit = {}
    var delete: suspend () -> Unit = {}
    val changes = mutableListOf<MealChangeInput>()
    var deleteCalls = 0
    var loadCalls = 0

    /** 수정·삭제가 보낸 `If-Match` 버전과 `Idempotency-Key`. 보낸 순서대로다 */
    val sentVersions = mutableListOf<Long>()
    val sentKeys = mutableListOf<String>()

    override suspend fun load(mealId: Long): EditableMeal {
        loadCalls++
        loadFailure?.let { throw it }
        return meal
    }

    override suspend fun change(
        mealId: Long,
        expectedVersion: Long,
        input: MealChangeInput,
        idempotencyKey: String,
    ): Long {
        changes += input
        sentVersions += expectedVersion
        sentKeys += idempotencyKey
        change(input)
        return expectedVersion + 1
    }

    override suspend fun delete(
        mealId: Long,
        expectedVersion: Long,
        idempotencyKey: String,
    ) {
        deleteCalls++
        sentVersions += expectedVersion
        sentKeys += idempotencyKey
        delete()
    }
}

/** 테스트 기준 시각. 한국 시간 2026-10-26 12:34 */
val TEST_NOW: LocalDateTime = LocalDateTime.parse("2026-10-26T12:34:00")

fun todayMeal(
    eatenAt: LocalDateTime = LocalDateTime.parse("2026-10-26T12:30:15"),
    version: Long = 3,
) = EditableMeal(
    id = 42,
    eatenAt = eatenAt,
    mealType = "LUNCH",
    items =
        listOf(
            EditableMealItem(7, "비빔밥", 300, Nutrition(BigDecimal("560"), BigDecimal("80.1"), BigDecimal("18"), BigDecimal("15")), 1, 1),
            EditableMealItem(null, "집 반찬", null, null, null, null),
            EditableMealItem(9, "된장국", 200, Nutrition(BigDecimal("80"), BigDecimal("6"), BigDecimal("5"), BigDecimal("3")), 2, 1),
        ),
    totalKcal = BigDecimal("640"),
    version = version,
)

/** 시각을 옮길 수 있는 시계. 자정 경과를 흉내 낸다 */
class TestClock(
    var now: LocalDateTime = TEST_NOW,
) : Clock() {
    override fun getZone(): ZoneId = ZoneId.of("Asia/Seoul")

    override fun withZone(zone: ZoneId?): Clock = this

    override fun instant(): Instant = now.toInstant(ZoneOffset.ofHours(9))
}
