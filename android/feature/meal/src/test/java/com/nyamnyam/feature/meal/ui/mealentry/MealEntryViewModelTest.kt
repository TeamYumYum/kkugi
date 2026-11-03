package com.nyamnyam.feature.meal.ui.mealentry

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.meal.data.MealSaveInput
import com.nyamnyam.feature.meal.data.MealSaveRepository
import com.nyamnyam.feature.meal.data.SavedMeal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class MealEntryViewModelTest {
    private val gimbap =
        MealEntryFood("catalog:1", 1, "김밥", MealNutrition(BigDecimal("140"), BigDecimal("20"), BigDecimal("5"), BigDecimal("4")))
    private val soup =
        MealEntryFood("catalog:2", 2, "국", MealNutrition(BigDecimal("50"), BigDecimal("3"), BigDecimal("4"), BigDecimal("2")))

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun startsWithPrefilledFood() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            try {
                val repository = FakeSaveRepository()
                val viewModel = MealEntryViewModel(repository)
                viewModel.setInitialFood(gimbap, 250)
                assertEquals(listOf(gimbap.copy(gramsInput = "250")), viewModel.uiState.value.foods)
                assertEquals(BigDecimal("350"), viewModel.uiState.value.totalNutrition.kcal)
                viewModel.onGramsChanged(gimbap.key, "300")
                viewModel.setInitialFood(gimbap, 250)
                assertEquals(
                    "300",
                    viewModel.uiState.value.foods
                        .single()
                        .gramsInput,
                )
                viewModel.onGramsChanged(gimbap.key, "250")
                viewModel.save()
                advanceUntilIdle()
                assertEquals(
                    1L,
                    repository.inputs
                        .single()
                        .items
                        .single()
                        .foodId,
                )
                assertEquals(
                    250,
                    repository.inputs
                        .single()
                        .items
                        .single()
                        .grams,
                )
                assertTrue(viewModel.uiState.value.savedMeal != null)
            } finally {
                Dispatchers.resetMain()
            }
        }

    @Test
    fun selectedFoodsAndDirectEntryKeepTheirKinds() {
        val viewModel = MealEntryViewModel(FakeSaveRepository())
        viewModel.setCatalogFoods(listOf(gimbap, soup))
        viewModel.onGramsChanged(gimbap.key, "150")
        viewModel.onDirectNameChanged("  집 반찬  ")
        viewModel.onDirectFoodAdded()

        val state = viewModel.uiState.value
        assertEquals(listOf("김밥", "국", "집 반찬"), state.foods.map { it.name })
        assertEquals("150", state.foods.first().gramsInput)
        assertNull(state.foods.last().gramsInput)
        assertEquals(MealNutrition.ZERO, state.foods.last().nutrition)
        assertEquals("", state.directNameInput)
        viewModel.onDirectNameChanged("가".repeat(51))
        assertEquals(50, viewModel.uiState.value.directNameInput.length)
        viewModel.onFoodRemoved(state.foods.last().key)
        assertEquals(2, viewModel.uiState.value.foods.size)
    }

    @Test
    fun returningFromSearchKeepsEditsAndAppliesSelectionChanges() {
        val viewModel = MealEntryViewModel(FakeSaveRepository())
        viewModel.setCatalogFoods(listOf(gimbap, soup))
        viewModel.onGramsChanged(gimbap.key, "250")
        viewModel.onMealTypeChanged(MealType.SNACK)
        val time = viewModel.uiState.value.timeInput
        viewModel.setCatalogFoods(listOf(gimbap))

        val state = viewModel.uiState.value
        assertEquals(listOf("김밥"), state.foods.map { it.name })
        assertEquals("250", state.foods.single().gramsInput)
        assertEquals(MealType.SNACK, state.mealType)
        assertEquals(time, state.timeInput)
    }

    @Test
    fun invalidGramsBlockReadyDraft() {
        val viewModel = MealEntryViewModel(FakeSaveRepository())
        viewModel.setCatalogFoods(listOf(gimbap))
        viewModel.onGramsChanged(gimbap.key, "5001")
        assertNull(viewModel.readyDraft())
        assertTrue(viewModel.uiState.value.showErrors)
        viewModel.onGramsChanged(gimbap.key, "1")
        assertFalse(viewModel.uiState.value.hasInvalidGrams)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun saveRetryAndCompletion() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            try {
                val repository = FakeSaveRepository(failFirst = true)
                val viewModel = MealEntryViewModel(repository)
                viewModel.onDirectNameChanged("집 반찬")
                viewModel.save()
                advanceUntilIdle()
                assertEquals(1, repository.inputs.size)
                assertNull(viewModel.uiState.value.savedMeal)
                assertTrue(viewModel.uiState.value.saveError != null)
                assertEquals(
                    "집 반찬",
                    viewModel.uiState.value.foods
                        .single()
                        .name,
                )

                viewModel.save()
                advanceUntilIdle()
                assertEquals(2, repository.inputs.size)
                assertEquals(repository.inputs[0].clientUuid, repository.inputs[1].clientUuid)
                assertEquals(repository.inputs[0].clientRevision, repository.inputs[1].clientRevision)
                assertEquals(
                    42L,
                    viewModel.uiState.value.savedMeal
                        ?.id,
                )
            } finally {
                Dispatchers.resetMain()
            }
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun changedDraftIncrementsRevision() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            try {
                val repository = FakeSaveRepository(failFirst = true)
                val viewModel = MealEntryViewModel(repository)
                viewModel.setCatalogFoods(listOf(gimbap))
                viewModel.save()
                advanceUntilIdle()
                viewModel.onGramsChanged(gimbap.key, "250")
                viewModel.save()
                advanceUntilIdle()

                assertEquals(2, repository.inputs.size)
                assertEquals(repository.inputs[0].clientUuid, repository.inputs[1].clientUuid)
                assertEquals(repository.inputs[0].clientRevision + 1, repository.inputs[1].clientRevision)
                assertEquals(
                    250,
                    repository.inputs[1]
                        .items
                        .single()
                        .grams,
                )
            } finally {
                Dispatchers.resetMain()
            }
        }

    private class FakeSaveRepository(
        private val failFirst: Boolean = false,
    ) : MealSaveRepository {
        val inputs = mutableListOf<MealSaveInput>()

        override suspend fun save(input: MealSaveInput): SavedMeal {
            inputs += input
            if (failFirst && inputs.size == 1) throw ApiException(null, ApiException.NETWORK)
            return SavedMeal(42, input.mealType, input.items.map { it.foodName ?: "김밥" }, BigDecimal("210"))
        }
    }
}
