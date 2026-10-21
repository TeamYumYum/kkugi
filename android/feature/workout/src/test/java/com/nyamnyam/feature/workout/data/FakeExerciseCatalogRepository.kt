package com.nyamnyam.feature.workout.data

import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.Exercise

/**
 * ViewModel 단위 테스트에서 생성자로 넘기는 대역(Hilt 없이, ADR-06).
 *
 * @param refreshError 있으면 [refreshCatalog]가 이 예외를 던진다
 */
class FakeExerciseCatalogRepository(
    var refreshError: Exception? = null,
) : ExerciseCatalogRepository {
    var refreshCount = 0

    override suspend fun refreshCatalog() {
        refreshCount++
        refreshError?.let { throw it }
    }

    override suspend fun hasCatalog(): Boolean = false

    override suspend fun searchExercises(
        keyword: String,
        bodyPart: BodyPart?,
    ): List<Exercise> = emptyList()
}
