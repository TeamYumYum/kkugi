package com.nyamnyam.feature.meal.ui.mealentry

import androidx.lifecycle.SavedStateHandle
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.meal.data.MealSaveInput
import com.nyamnyam.feature.meal.data.MealSaveRepository
import com.nyamnyam.feature.meal.data.SavedMeal
import com.nyamnyam.feature.meal.data.model.Food
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
class MealEntryRestorationTest {
    private val food = MealEntryFood("catalog:1", 1, "김밥")
    private val repository = RecordingSaveRepository()

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun completedMealSurvivesProcessRecreationAndCannotBeSavedAgain() =
        runTest {
            val state = SavedStateHandle()
            val original = MealEntryViewModel(repository, state)
            original.setInitialFood(food, 250)
            original.save()
            advanceUntilIdle()
            val saved = requireNotNull(original.uiState.value.savedMeal)

            val restored = MealEntryViewModel(repository, recreated(state))
            restored.setInitialFood(food, 250)
            assertEquals(saved, restored.uiState.value.savedMeal)
            assertTrue(
                restored.uiState.value.foods
                    .isEmpty(),
            )
            restored.save()
            advanceUntilIdle()
            assertEquals(1, repository.inputs.size)
        }

    @Test
    fun prefilledMarkerSurvivesWithoutPersistingUnsavedFoodDraft() {
        val state = SavedStateHandle()
        val original = MealEntryViewModel(repository, state)
        original.setInitialFood(food, 250)
        original.onGramsChanged(food.key, "300")
        val restored = MealEntryViewModel(repository, recreated(state))
        restored.setInitialFood(food, 250)
        assertTrue(
            restored.uiState.value.foods
                .isEmpty(),
        )
        restored.save()
        assertTrue("담긴 음식이 없어 보내지 않는다", repository.inputs.isEmpty())
        assertNull(restored.uiState.value.savedMeal)
    }

    @Test
    fun retryAfterProcessRecreationKeepsClientUuidAndAdvancesRevision() =
        runTest {
            val state = SavedStateHandle()
            repository.fail = true
            val original = MealEntryViewModel(repository, state)
            original.setInitialFood(food, 250)
            original.save()
            advanceUntilIdle()
            assertNull(original.uiState.value.savedMeal)
            val before = repository.inputs.single()

            val restored = MealEntryViewModel(repository, recreated(state))
            restored.onSearchOpened()
            restored.onFoodAdded(Food(1, "김밥", BigDecimal("140"), BigDecimal("20"), BigDecimal("5"), BigDecimal("4")))
            val added =
                restored.uiState.value.foods
                    .single()
            restored.onGramsChanged(added.key, "250")
            repository.fail = false
            restored.save()
            advanceUntilIdle()
            val after = repository.inputs.last()
            assertEquals(2, repository.inputs.size)
            assertEquals(before.clientUuid, after.clientUuid)
            assertEquals(before.clientRevision + 1, after.clientRevision)
            assertEquals(
                42L,
                restored.uiState.value.savedMeal
                    ?.id,
            )
        }

    private fun recreated(state: SavedStateHandle): SavedStateHandle = SavedStateHandle(state.keys().associateWith { state.get<Any?>(it) })

    private class RecordingSaveRepository : MealSaveRepository {
        val inputs = mutableListOf<MealSaveInput>()
        var fail = false

        override suspend fun save(input: MealSaveInput): SavedMeal {
            inputs += input
            if (fail) throw ApiException(null, ApiException.NETWORK)
            return SavedMeal(42, input.mealType, listOf("김밥"), BigDecimal("350"))
        }
    }
}
