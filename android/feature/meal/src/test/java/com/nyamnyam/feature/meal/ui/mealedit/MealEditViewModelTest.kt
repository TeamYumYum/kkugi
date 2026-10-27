package com.nyamnyam.feature.meal.ui.mealedit

import androidx.lifecycle.SavedStateHandle
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.meal.data.model.EditableMealItem
import com.nyamnyam.feature.meal.data.model.Food
import com.nyamnyam.feature.meal.data.model.MealChangeItem
import com.nyamnyam.feature.meal.data.model.Nutrition
import com.nyamnyam.feature.meal.ui.mealentry.MealType
import kotlinx.coroutines.CompletableDeferred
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDateTime

@OptIn(ExperimentalCoroutinesApi::class)
class MealEditViewModelTest {
    private val kimbap = Food(11, "김밥", BigDecimal("140"), BigDecimal("20"), BigDecimal("5"), BigDecimal("4"))

    private fun viewModel(
        repository: FakeMealMutationRepository,
        clock: TestClock = TestClock(),
    ) = MealEditViewModel(SavedStateHandle(mapOf(MealEditNavigation.ARG_MEAL_ID to 42L)), repository, clock)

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
    fun pastDayMealIsReadOnly() =
        test {
            val repository = FakeMealMutationRepository(todayMeal(LocalDateTime.parse("2026-10-25T20:00:00")))
            val viewModel = viewModel(repository)
            advanceUntilIdle()

            assertEquals(MealEditStatus.LOCKED, viewModel.uiState.value.status)
            viewModel.onMealTypeChanged(MealType.SNACK)
            viewModel.save()
            advanceUntilIdle()
            assertEquals(MealType.LUNCH, viewModel.uiState.value.mealType)
            assertTrue(repository.changes.isEmpty())
        }

    @Test
    fun midnightPassageLocksBeforeSave() =
        test {
            val repository = FakeMealMutationRepository()
            val clock = TestClock()
            val viewModel = viewModel(repository, clock)
            advanceUntilIdle()
            viewModel.onMealTypeChanged(MealType.DINNER)
            clock.now = LocalDateTime.parse("2026-10-27T00:00:01")

            viewModel.save()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(MealEditStatus.LOCKED, state.status)
            assertEquals(MealType.DINNER, state.mealType)
            assertTrue(repository.changes.isEmpty())

            // 다시 보일 때도 같은 판단을 한다
            val resumed = viewModel(FakeMealMutationRepository(), clock.apply { now = TEST_NOW })
            advanceUntilIdle()
            clock.now = LocalDateTime.parse("2026-10-27T00:00:00")
            resumed.onResumed()
            assertEquals(MealEditStatus.LOCKED, resumed.uiState.value.status)
        }

    @Test
    fun saveRequestKeepsCandidateRankAfterReorder() =
        test {
            val repository = FakeMealMutationRepository()
            val viewModel = viewModel(repository)
            advanceUntilIdle()
            val keys =
                viewModel.uiState.value.items
                    .map { it.key }

            viewModel.onFoodRemoved(keys[1])
            viewModel.onGramsChanged(keys[2], "250")
            viewModel.onSearchOpened()
            viewModel.onFoodsAdded(listOf(kimbap, kimbap))
            viewModel.onDirectNameChanged("  할머니 손만두  ")
            viewModel.onTimeChanged("12:00")
            viewModel.save()
            advanceUntilIdle()

            val request = repository.changes.single()
            assertEquals(
                listOf(
                    MealChangeItem(foodId = 7, grams = 300, candidateRank = 1),
                    MealChangeItem(foodId = 9, grams = 250, candidateRank = 2),
                    MealChangeItem(foodId = 11, grams = 100),
                    MealChangeItem(foodName = "할머니 손만두"),
                ),
                request.items,
            )
            assertEquals("2026-10-26T12:00+09:00", request.eatenAt)
            assertEquals("LUNCH", request.mealType)
            assertFalse(viewModel.uiState.value.isSearching)
        }

    @Test
    fun unchangedTimeResendsOriginalEatenAt() =
        test {
            val repository = FakeMealMutationRepository()
            val viewModel = viewModel(repository)
            advanceUntilIdle()
            viewModel.onMealTypeChanged(MealType.SNACK)
            viewModel.save()
            advanceUntilIdle()

            assertEquals("2026-10-26T12:30:15+09:00", repository.changes.single().eatenAt)
            assertEquals("SNACK", repository.changes.single().mealType)
        }

    @Test
    fun validationBlocksSave() =
        test {
            val repository = FakeMealMutationRepository()
            val viewModel = viewModel(repository)
            advanceUntilIdle()
            val keys =
                viewModel.uiState.value.items
                    .map { it.key }

            for (grams in listOf("0", "5001", "150.5", "")) {
                viewModel.onGramsChanged(keys[0], grams)
                viewModel.save()
            }
            viewModel.onGramsChanged(keys[0], "150")
            viewModel.onTimeChanged("12:35")
            viewModel.save()
            viewModel.onTimeChanged("12:3")
            viewModel.save()
            viewModel.onTimeChanged("12:34")
            keys.forEach(viewModel::onFoodRemoved)
            viewModel.save()
            advanceUntilIdle()

            assertTrue(repository.changes.isEmpty())
            assertTrue(viewModel.uiState.value.showErrors)
            assertTrue(
                viewModel.uiState.value.items
                    .isEmpty(),
            )
        }

    @Test
    fun inflightSaveIgnoresSecondTapAndSucceedsOnlyAfterResponse() =
        test {
            val gate = CompletableDeferred<Unit>()
            val repository = FakeMealMutationRepository().apply { change = { gate.await() } }
            val viewModel = viewModel(repository)
            advanceUntilIdle()
            viewModel.onMealTypeChanged(MealType.DINNER)

            viewModel.save()
            viewModel.save()
            advanceUntilIdle()
            viewModel.save()
            viewModel.onMealTypeChanged(MealType.SNACK)

            assertEquals(1, repository.changes.size)
            assertTrue(viewModel.uiState.value.isSaving)
            assertFalse(viewModel.uiState.value.saved)
            assertEquals(MealType.DINNER, viewModel.uiState.value.mealType)
            assertFalse(viewModel.onBackRequested())

            gate.complete(Unit)
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.saved)
            assertFalse(viewModel.uiState.value.isSaving)
        }

    @Test
    fun saveFailureKeepsDraftAndMapsCodes() =
        test {
            val repository = FakeMealMutationRepository()
            val viewModel = viewModel(repository)
            advanceUntilIdle()
            viewModel.onMealTypeChanged(MealType.DINNER)

            repository.change = { throw ApiException(null, ApiException.NETWORK) }
            viewModel.save()
            advanceUntilIdle()
            assertTrue(
                viewModel.uiState.value.saveError!!
                    .contains("인터넷"),
            )
            assertEquals(MealType.DINNER, viewModel.uiState.value.mealType)
            assertEquals(MealEditStatus.EDITING, viewModel.uiState.value.status)
            // 실패 뒤 다시 보내지 않는다
            assertEquals(1, repository.changes.size)

            repository.change = { throw ApiException(409, "CONFLICT") }
            viewModel.save()
            advanceUntilIdle()
            assertTrue(
                viewModel.uiState.value.saveError!!
                    .contains("겹쳐"),
            )
            assertFalse(viewModel.uiState.value.saved)

            repository.change = { throw ApiException(409, "MEAL_PAST_DAY_LOCKED") }
            viewModel.save()
            advanceUntilIdle()
            assertEquals(MealEditStatus.LOCKED, viewModel.uiState.value.status)
            assertEquals(MealType.DINNER, viewModel.uiState.value.mealType)

            val deleted = FakeMealMutationRepository().apply { change = { throw ApiException(409, "MEAL_ALREADY_DELETED") } }
            val other = viewModel(deleted)
            advanceUntilIdle()
            other.onMealTypeChanged(MealType.SNACK)
            other.save()
            advanceUntilIdle()
            assertEquals(MealEditStatus.GONE, other.uiState.value.status)
            assertEquals(3, repository.changes.size)
        }

    @Test
    fun readdedOriginalFoodKeepsSavedSnapshotNotCurrentCatalog() =
        test {
            val coffee =
                EditableMealItem(
                    7,
                    "커피(저장 당시)",
                    100,
                    Nutrition(BigDecimal("51"), BigDecimal("10.1"), BigDecimal("0.4"), BigDecimal("1")),
                    1,
                )
            val repository =
                FakeMealMutationRepository(
                    todayMeal().copy(items = listOf(coffee, EditableMealItem(null, "집 반찬", null, null, null))),
                )
            val viewModel = viewModel(repository)
            advanceUntilIdle()
            // 현재 음식 목록은 같은 ID의 영양이 바뀌었다. 서버는 수정할 때 저장 당시 스냅숏(51kcal)을 쓴다
            val currentCatalog = Food(7, "커피(현재)", BigDecimal("99"), BigDecimal("20"), BigDecimal("1"), BigDecimal("2"))

            viewModel.onFoodRemoved(
                viewModel.uiState.value.items
                    .first()
                    .key,
            )
            viewModel.onFoodsAdded(listOf(currentCatalog, kimbap))

            val (readded, added) =
                viewModel.uiState.value.items
                    .drop(1)
            assertEquals("커피(저장 당시)", readded.name)
            assertEquals("100", readded.gramsInput)
            assertNull(readded.nutritionPer100g)
            assertNull(readded.candidateRank)
            assertEquals(BigDecimal("51"), readded.shownNutrition!!.kcal)
            assertFalse(readded.needsRecalculation)
            // 처음 담는 음식만 현재 목록의 100g당 값으로 미리 계산한다
            assertEquals(BigDecimal("140"), added.shownNutrition!!.kcal)

            viewModel.onGramsChanged(readded.key, "250")
            val changed = viewModel.uiState.value.items[1]
            assertTrue(changed.needsRecalculation)
            assertNull(changed.shownNutrition)

            viewModel.save()
            advanceUntilIdle()
            assertEquals(
                listOf(
                    MealChangeItem(foodName = "집 반찬"),
                    MealChangeItem(foodId = 7, grams = 250),
                    MealChangeItem(foodId = 11, grams = 100),
                ),
                repository.changes.single().items,
            )
        }

    @Test
    fun loadFailuresAndRetry() =
        test {
            val repository = FakeMealMutationRepository().apply { loadFailure = ApiException(404, "NOT_FOUND") }
            assertEquals(
                MealEditStatus.GONE,
                viewModel(repository)
                    .also { advanceUntilIdle() }
                    .uiState.value.status,
            )

            repository.loadFailure = ApiException(null, ApiException.NETWORK)
            val viewModel = viewModel(repository)
            advanceUntilIdle()
            assertEquals(MealEditStatus.LOAD_FAILED, viewModel.uiState.value.status)
            assertTrue(viewModel.uiState.value.loadFailedByNetwork)

            repository.loadFailure = null
            viewModel.onRetryLoad()
            advanceUntilIdle()
            assertEquals(MealEditStatus.EDITING, viewModel.uiState.value.status)
        }

    @Test
    fun dirtyStateAndAddedFoods() =
        test {
            val viewModel = viewModel(FakeMealMutationRepository())
            advanceUntilIdle()
            val state = viewModel.uiState.value
            assertFalse(state.isDirty)
            assertTrue(viewModel.onBackRequested())

            // 이미 담긴 음식(된장국)은 다시 더하지 않아 양과 후보 순번이 그대로다
            viewModel.onFoodsAdded(listOf(Food(9, "된장국", BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE)))
            assertEquals(3, viewModel.uiState.value.items.size)
            assertFalse(viewModel.uiState.value.isDirty)

            viewModel.onTimeChanged("12:00")
            assertTrue(viewModel.uiState.value.isDirty)
            viewModel.onTimeChanged("12:30")
            assertFalse(viewModel.uiState.value.isDirty)

            viewModel.onDirectNameChanged("가".repeat(51))
            assertEquals(50, viewModel.uiState.value.directNameInput.length)
            assertTrue(viewModel.uiState.value.isDirty)
            assertFalse(viewModel.onBackRequested())
            assertTrue(viewModel.uiState.value.showDiscardConfirm)
            viewModel.onDiscardDismissed()

            viewModel.onDirectNameChanged("   ")
            viewModel.onDirectFoodAdded()
            assertEquals(3, viewModel.uiState.value.items.size)

            val first =
                viewModel.uiState.value.items
                    .first()
            viewModel.onGramsChanged(first.key, "350")
            val changed =
                viewModel.uiState.value.items
                    .first()
            assertTrue(changed.needsRecalculation)
            assertNull(changed.shownNutrition)

            viewModel.onFoodsAdded(listOf(kimbap))
            val added =
                viewModel.uiState.value.items
                    .last()
            assertEquals("100", added.gramsInput)
            assertNotNull(added.shownNutrition)
            assertEquals(BigDecimal("140"), added.shownNutrition!!.kcal)
            assertNull(
                viewModel.uiState.value.items[1]
                    .shownNutrition,
            )
        }
}
