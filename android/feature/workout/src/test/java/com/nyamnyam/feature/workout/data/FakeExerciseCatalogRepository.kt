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
    var exercises: List<Exercise> = emptyList(),
) : ExerciseCatalogRepository {
    var refreshCount = 0
    var refreshedExercises: List<Exercise>? = null
    var beforeRefresh: suspend () -> Unit = {}
    var beforeSearch: suspend (String, BodyPart?) -> Unit = { _, _ -> }

    override suspend fun refreshCatalog() {
        refreshCount++
        beforeRefresh()
        refreshError?.let { throw it }
        refreshedExercises?.let { exercises = it }
    }

    override suspend fun hasCatalog(): Boolean = exercises.isNotEmpty()

    override suspend fun searchExercises(
        keyword: String,
        bodyPart: BodyPart?,
    ): List<Exercise> {
        val snapshot = exercises
        beforeSearch(keyword, bodyPart)
        return snapshot.filter {
            (bodyPart == null || it.bodyPart == bodyPart) &&
                (it.nameKo.contains(keyword.trim(), ignoreCase = true) || it.nameEn.contains(keyword.trim(), ignoreCase = true))
        }
    }
}
