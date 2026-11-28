package com.nyamnyam.feature.meal.ui.mealedit

import androidx.lifecycle.SavedStateHandle
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.meal.data.MealVersionConflictException
import com.nyamnyam.feature.meal.ui.mealentry.MealType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 두 기기에서 같은 식사를 고치거나 지울 때의 조건부 쓰기(meal.md 7장, 챌린지 08).
 * 수정·삭제는 불러온 버전을 `If-Match`로 보내고, 의도마다 `Idempotency-Key`를 하나 만들어 응답을 잃은 재시도에 다시 쓴다.
 * 버전 충돌이면 덮어쓰지 않고 최신 식사를 보여 준다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MealMutationConcurrencyTest {
    private var issued = 0
    private val keys: () -> String = { "key-${++issued}" }

    private fun editViewModel(repository: FakeMealMutationRepository) =
        MealEditViewModel(
            SavedStateHandle(mapOf(MealEditNavigation.ARG_MEAL_ID to 42L)),
            repository,
            TestClock(),
            newIdempotencyKey = keys,
        )

    private fun test(block: suspend TestScope.() -> Unit) =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            try {
                block()
            } finally {
                Dispatchers.resetMain()
            }
        }

    @Test
    fun saveSendsLoadedVersionWithOneKeyPerIntent() =
        test {
            val repository = FakeMealMutationRepository(todayMeal(version = 3))
            val viewModel = editViewModel(repository)
            advanceUntilIdle()

            viewModel.onMealTypeChanged(MealType.DINNER)
            viewModel.save()
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.saved)
            assertEquals(listOf(3L), repository.sentVersions)
            assertEquals(listOf("key-1"), repository.sentKeys)
        }

    @Test
    fun retryOfSameIntentReusesKeyAndChangedDraftGetsNewKey() =
        test {
            val repository = FakeMealMutationRepository(todayMeal(version = 3))
            val viewModel = editViewModel(repository)
            advanceUntilIdle()
            viewModel.onMealTypeChanged(MealType.DINNER)

            // 응답을 잃었다. 서버에는 적용됐을 수 있으므로 같은 키로 다시 보내야 서버가 처음 응답을 돌려준다
            repository.change = { throw ApiException(null, ApiException.NETWORK) }
            viewModel.save()
            advanceUntilIdle()
            repository.change = { throw ApiException(503, ApiException.UNKNOWN) }
            viewModel.save()
            advanceUntilIdle()
            repository.change = { throw ApiException(409, "IDEMPOTENCY_KEY_IN_PROGRESS") }
            viewModel.save()
            advanceUntilIdle()
            assertTrue(
                viewModel.uiState.value.saveError!!
                    .contains("처리하고"),
            )

            // 내용을 바꾸면 다른 의도이므로 새 키다
            repository.change = {}
            viewModel.onMealTypeChanged(MealType.SNACK)
            viewModel.save()
            advanceUntilIdle()

            assertEquals(listOf("key-1", "key-1", "key-1", "key-2"), repository.sentKeys)
            assertEquals(listOf(3L, 3L, 3L, 3L), repository.sentVersions)
            assertTrue(viewModel.uiState.value.saved)
        }

    @Test
    fun versionConflictShowsLatestMealInsteadOfOverwriting() =
        test {
            val repository = FakeMealMutationRepository(todayMeal(version = 3))
            val viewModel = editViewModel(repository)
            advanceUntilIdle()
            val other = todayMeal(version = 4).copy(mealType = "BREAKFAST")
            repository.change = { throw MealVersionConflictException(other) }

            viewModel.onMealTypeChanged(MealType.DINNER)
            viewModel.save()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertFalse(state.saved)
            assertEquals(MealEditStatus.EDITING, state.status)
            assertEquals("다른 기기의 변경을 그대로 보여 준다", MealType.BREAKFAST, state.mealType)
            assertFalse("최신 식사가 새 기준이다", state.isDirty)
            assertTrue(state.saveError!!.contains("다른 기기"))
            assertEquals("스스로 다시 보내지 않는다", 1, repository.changes.size)

            // 회원이 최신 내용 위에서 다시 고치면 새 버전과 새 키로 보낸다
            repository.change = {}
            viewModel.onMealTypeChanged(MealType.DINNER)
            viewModel.save()
            advanceUntilIdle()
            assertEquals(listOf(3L, 4L), repository.sentVersions)
            assertEquals(2, repository.sentKeys.distinct().size)
            assertTrue(viewModel.uiState.value.saved)
        }

    @Test
    fun versionConflictWithoutLatestKeepsDraft() =
        test {
            val repository = FakeMealMutationRepository(todayMeal(version = 3))
            val viewModel = editViewModel(repository)
            advanceUntilIdle()
            repository.change = { throw MealVersionConflictException(null) }

            viewModel.onMealTypeChanged(MealType.DINNER)
            viewModel.save()
            advanceUntilIdle()

            assertEquals(MealType.DINNER, viewModel.uiState.value.mealType)
            assertTrue(
                viewModel.uiState.value.saveError!!
                    .contains("다른 기기"),
            )
            assertFalse(viewModel.uiState.value.saved)
        }

    @Test
    fun deleteSendsVersionAndReusesKeyOnRetry() =
        test {
            val repository =
                FakeMealMutationRepository(todayMeal(version = 7)).apply { delete = { throw ApiException(null, ApiException.NETWORK) } }
            val viewModel = MealDeleteViewModel(repository, TestClock(), keys)
            viewModel.start(42)
            advanceUntilIdle()

            viewModel.delete()
            advanceUntilIdle()
            repository.delete = {}
            viewModel.delete()
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.deleted)
            assertEquals(listOf(7L, 7L), repository.sentVersions)
            assertEquals(listOf("key-1", "key-1"), repository.sentKeys)
        }

    @Test
    fun deleteVersionConflictShowsChangedMealAndDoesNotDelete() =
        test {
            val repository = FakeMealMutationRepository(todayMeal(version = 7))
            val viewModel = MealDeleteViewModel(repository, TestClock(), keys)
            viewModel.start(42)
            advanceUntilIdle()
            val changed = todayMeal(version = 8).let { it.copy(items = it.items.take(1)) }
            repository.delete = { throw MealVersionConflictException(changed) }

            viewModel.delete()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertFalse(state.deleted)
            assertEquals(MealDeleteStatus.READY, state.status)
            assertEquals("다른 기기에서 바뀐 내용을 보여 준다", listOf("비빔밥"), state.foodNames)
            assertTrue(state.error!!.contains("다른 기기"))

            repository.delete = {}
            viewModel.delete()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.deleted)
            assertEquals(listOf(7L, 8L), repository.sentVersions)
            assertNotEquals(repository.sentKeys[0], repository.sentKeys[1])
        }

    @Test
    fun alreadyDeletedMealIsGoneForEditAndDelete() =
        test {
            val repository = FakeMealMutationRepository().apply { change = { throw ApiException(409, "MEAL_ALREADY_DELETED") } }
            val edit = editViewModel(repository)
            advanceUntilIdle()
            edit.onMealTypeChanged(MealType.DINNER)
            edit.save()
            advanceUntilIdle()
            assertEquals(MealEditStatus.GONE, edit.uiState.value.status)

            repository.delete = { throw ApiException(404, "NOT_FOUND") }
            val delete = MealDeleteViewModel(repository, TestClock(), keys)
            delete.start(42)
            advanceUntilIdle()
            delete.delete()
            advanceUntilIdle()
            assertEquals(MealDeleteStatus.GONE, delete.uiState.value.status)
        }
}
