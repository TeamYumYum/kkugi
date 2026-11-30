package com.nyamnyam.feature.meal.ui.mealentry

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.meal.data.MealSaveInput
import com.nyamnyam.feature.meal.data.MealSaveRepository
import com.nyamnyam.feature.meal.data.SavedMeal
import com.nyamnyam.feature.meal.data.model.Food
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

@OptIn(ExperimentalCoroutinesApi::class)
class MealEntryViewModelTest {
    private val gimbap =
        MealEntryFood("catalog:1", 1, "김밥", MealNutrition(BigDecimal("140"), BigDecimal("20"), BigDecimal("5"), BigDecimal("4")))
    private val soup = Food(2, "국", BigDecimal("50"), BigDecimal("3"), BigDecimal("4"), BigDecimal("2"))
    private val ramen = Food(3, "라면", BigDecimal("450"), BigDecimal("60"), BigDecimal("10"), BigDecimal("16"))

    @Test
    fun cardEntryKeepsFlagAfterReplacingAndAddingFoods() =
        mainTest {
            val repository = FakeSaveRepository()
            val viewModel = MealEntryViewModel(repository)
            viewModel.setInitialFoods(listOf(PrefilledMealFood(1, "김밥", 250, gimbap.nutritionPer100g)))
            viewModel.onReplaceRequested(
                viewModel.uiState.value.foods
                    .single()
                    .key,
            )
            viewModel.onFoodReplaced(soup)
            viewModel.onFoodAdded(ramen)
            viewModel.save()
            advanceUntilIdle()
            assertTrue(repository.inputs.single().fromLastMealCard)
            assertEquals(
                listOf(2L, 3L),
                repository.inputs
                    .single()
                    .items
                    .map { it.foodId },
            )
        }

    @Test
    fun singleCardEntrySendsFlag() =
        mainTest {
            val repository = FakeSaveRepository()
            val viewModel = MealEntryViewModel(repository)
            viewModel.setInitialFood(gimbap, 250)
            viewModel.save()
            advanceUntilIdle()
            assertTrue(repository.inputs.single().fromLastMealCard)
        }

    @Test
    fun searchEntryDoesNotSendCardFlag() =
        mainTest {
            val repository = FakeSaveRepository()
            val viewModel = MealEntryViewModel(repository)
            viewModel.startWithSearch()
            viewModel.onFoodAdded(soup)
            viewModel.save()
            advanceUntilIdle()
            assertFalse(repository.inputs.single().fromLastMealCard)
        }

    private fun mainTest(block: suspend TestScope.() -> Unit) =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            try {
                block()
            } finally {
                Dispatchers.resetMain()
            }
        }

    @Test
    fun startsWithPrefilledFood() =
        mainTest {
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
            val item =
                repository.inputs
                    .single()
                    .items
                    .single()
            assertEquals(1L, item.foodId)
            assertEquals(250, item.grams)
            assertNotNull(viewModel.uiState.value.savedMeal)
        }

    // E05 "이대로 기록": 추천 조합의 음식을 모두 담고, 양과 100g당 영양을 그대로 쓴다
    @Test
    fun startsWithAllPrefilledFoods() =
        mainTest {
            val repository = FakeSaveRepository()
            val viewModel = MealEntryViewModel(repository)
            val salmon =
                PrefilledMealFood(
                    7,
                    "연어 포케",
                    400,
                    MealNutrition(BigDecimal("140"), BigDecimal("15.5"), BigDecimal("7.5"), BigDecimal("4.5")),
                )
            val egg =
                PrefilledMealFood(9, "삶은 달걀", 100, MealNutrition(BigDecimal("155"), BigDecimal("1.1"), BigDecimal("13"), BigDecimal("11")))
            viewModel.setInitialFoods(listOf(salmon, egg))

            val foods = viewModel.uiState.value.foods
            assertEquals(listOf("연어 포케", "삶은 달걀"), foods.map { it.name })
            assertEquals(listOf(7L, 9L), foods.map { it.catalogId })
            assertEquals(listOf("400", "100"), foods.map { it.gramsInput })
            assertEquals(2, foods.map { it.key }.toSet().size)
            assertEquals(0, BigDecimal("715").compareTo(viewModel.uiState.value.totalNutrition.kcal))

            // 이미 담았으면 다시 담지 않는다(화면 재생성)
            viewModel.onGramsChanged(foods.first().key, "300")
            viewModel.setInitialFoods(listOf(egg))
            assertEquals(
                listOf("300", "100"),
                viewModel.uiState.value.foods
                    .map { it.gramsInput },
            )

            viewModel.save()
            advanceUntilIdle()
            assertEquals(
                listOf(7L to 300, 9L to 100),
                repository.inputs
                    .single()
                    .items
                    .map { it.foodId to it.grams },
            )
        }

    @Test
    fun singlePrefilledFoodListBehavesLikeSingleFood() {
        val viewModel = MealEntryViewModel(FakeSaveRepository())
        viewModel.setInitialFoods(listOf(PrefilledMealFood(1, "김밥", 250, gimbap.nutritionPer100g)))
        assertEquals(listOf(gimbap.copy(gramsInput = "250")), viewModel.uiState.value.foods)
    }

    @Test
    fun duplicatePrefilledFoodsMergeIntoOneRow() {
        val viewModel = MealEntryViewModel(FakeSaveRepository())
        val rice = PrefilledMealFood(5, "현미밥", 3000, MealNutrition(BigDecimal("150"), BigDecimal("32"), BigDecimal("3"), BigDecimal("1")))
        viewModel.setInitialFoods(listOf(rice, rice.copy(grams = 2500)))
        assertEquals(
            listOf("5000"),
            viewModel.uiState.value.foods
                .map { it.gramsInput },
        )
    }

    @Test
    fun searchStartOpensSearchWithNoFoods() {
        val viewModel = MealEntryViewModel(FakeSaveRepository())

        viewModel.startWithSearch()
        assertTrue(viewModel.uiState.value.isSearching)
        assertTrue(
            viewModel.uiState.value.foods
                .isEmpty(),
        )

        // 담고 확인 화면으로 간 뒤 다시 불려도(화면 회전) 검색을 다시 열지 않는다
        viewModel.onFoodAdded(soup)
        viewModel.startWithSearch()
        assertFalse(viewModel.uiState.value.isSearching)
        assertEquals(
            listOf("국"),
            viewModel.uiState.value.foods
                .map { it.name },
        )
    }

    @Test
    fun closingFirstSearchWithoutFoodsLeaves() {
        val viewModel = MealEntryViewModel(FakeSaveRepository())
        viewModel.startWithSearch()

        assertTrue("담은 음식이 없으면 검색을 닫을 때 떠난다", viewModel.leavesOnSearchClose())

        viewModel.onFoodAdded(soup)
        viewModel.onSearchOpened()
        assertFalse("담은 음식이 있으면 검색만 닫는다", viewModel.leavesOnSearchClose())

        // 추천 음식으로 시작한 화면은 검색을 닫아도 떠나지 않는다
        val prefilled = MealEntryViewModel(FakeSaveRepository())
        prefilled.setInitialFood(gimbap, 250)
        prefilled.onFoodRemoved(gimbap.key)
        prefilled.onSearchOpened()
        assertFalse(prefilled.leavesOnSearchClose())
    }

    @Test
    fun searchAddsChosenGramsAndKeepsDuplicateAmount() {
        val viewModel = MealEntryViewModel(FakeSaveRepository())
        viewModel.startWithSearch()
        viewModel.onFoodAdded(soup, 250)
        viewModel.onFoodAdded(soup, 120)
        assertEquals(1, viewModel.uiState.value.foods.size)
        assertEquals(
            250,
            viewModel.uiState.value.foods
                .single()
                .grams,
        )
    }

    @Test
    fun searchAddsAndReplacesFoods() {
        val viewModel = MealEntryViewModel(FakeSaveRepository())
        viewModel.setInitialFood(gimbap, 250)

        viewModel.onSearchOpened()
        assertTrue(viewModel.uiState.value.isSearching)
        viewModel.onFoodAdded(soup)
        assertFalse(viewModel.uiState.value.isSearching)
        viewModel.onSearchOpened()
        viewModel.onFoodAdded(soup)
        assertEquals(
            "이미 담긴 음식은 다시 더하지 않는다",
            listOf("김밥", "국"),
            viewModel.uiState.value.foods
                .map { it.name },
        )
        assertEquals(
            "100",
            viewModel.uiState.value.foods
                .last()
                .gramsInput,
        )

        viewModel.onReplaceRequested(gimbap.key)
        assertEquals(gimbap.key, viewModel.uiState.value.replacingKey)
        viewModel.onFoodReplaced(ramen)
        val replaced =
            viewModel.uiState.value.foods
                .first()
        assertEquals(3L, replaced.catalogId)
        assertEquals("라면", replaced.name)
        assertEquals("먹은 양은 지킨다", "250", replaced.gramsInput)
        assertNull(viewModel.uiState.value.replacingKey)

        viewModel.onFoodRemoved(replaced.key)
        assertEquals(
            listOf("국"),
            viewModel.uiState.value.foods
                .map { it.name },
        )
    }

    @Test
    fun backClosesSearchFirst() {
        val viewModel = MealEntryViewModel(FakeSaveRepository())
        viewModel.setInitialFood(gimbap, 250)
        viewModel.onSearchOpened()

        assertFalse(viewModel.onBackRequested())
        assertFalse(viewModel.uiState.value.isSearching)
        assertTrue("묻지 않고 바로 떠난다", viewModel.onBackRequested())
    }

    @Test
    fun invalidDraftShowsReasonWithoutSending() {
        val repository = FakeSaveRepository()
        val viewModel = MealEntryViewModel(repository)
        viewModel.save()
        assertEquals("음식을 한 개 이상 담아 주세요.", viewModel.uiState.value.saveError)

        viewModel.setInitialFood(gimbap, 250)
        viewModel.onGramsChanged(gimbap.key, "5001")
        viewModel.save()
        assertTrue(viewModel.uiState.value.showErrors)
        assertTrue(viewModel.uiState.value.hasInvalidGrams)
        assertEquals("먹은 양을 1g에서 5,000g 사이로 정해 주세요.", viewModel.uiState.value.saveError)
        viewModel.onGramsChanged(gimbap.key, "1")
        assertFalse(viewModel.uiState.value.hasInvalidGrams)
        assertTrue(repository.inputs.isEmpty())
    }

    @Test
    fun saveRetryAndCompletion() =
        mainTest {
            val repository = FakeSaveRepository(failFirst = true)
            val viewModel = MealEntryViewModel(repository)
            viewModel.setInitialFood(gimbap, 250)
            viewModel.save()
            advanceUntilIdle()
            assertEquals(1, repository.inputs.size)
            assertNull(viewModel.uiState.value.savedMeal)
            assertEquals("인터넷 연결을 확인한 뒤 다시 시도해 주세요.", viewModel.uiState.value.saveError)
            assertEquals(
                "김밥",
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
        }

    @Test
    fun changedDraftIncrementsRevision() =
        mainTest {
            val repository = FakeSaveRepository(failFirst = true)
            val viewModel = MealEntryViewModel(repository)
            viewModel.setInitialFood(gimbap, 200)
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
        }

    @Test
    fun loadsTodayKcalAndTarget() =
        mainTest {
            val viewModel = MealEntryViewModel(FakeSaveRepository(), mealRepository = TodayMealRepository())
            advanceUntilIdle()

            assertEquals(BigDecimal("1240"), viewModel.uiState.value.todayKcal)
            assertEquals(BigDecimal("1850"), viewModel.uiState.value.targetKcal)
        }

    @Test
    fun goalFailureLeavesGoalEmpty() =
        mainTest {
            val failing = TodayMealRepository(failure = ApiException(null, ApiException.NETWORK))
            val viewModel = MealEntryViewModel(FakeSaveRepository(), mealRepository = failing)
            advanceUntilIdle()

            assertNull(viewModel.uiState.value.todayKcal)
            assertNull(viewModel.uiState.value.targetKcal)
        }

    // S15P31E101-729 T1. 서버가 저장한 뒤 응답이 끊기면, 실패를 보고 바로 떠나지 못하고 이미 저장됐을 수 있다는 물음을 받는다
    @Test
    fun replyLostSaveAsksBeforeLeaving() =
        mainTest {
            val repository = ReplyLostSaveRepository(lostReplies = 1)
            val viewModel = MealEntryViewModel(repository)
            viewModel.setInitialFood(gimbap, 250)

            viewModel.save()
            advanceUntilIdle()

            assertEquals("인터넷 연결을 확인한 뒤 다시 시도해 주세요.", viewModel.uiState.value.saveError)
            assertEquals("서버에는 식사가 남아 있다", 1, repository.meals.size)
            assertFalse("바로 떠나지 않는다", viewModel.onBackRequested())
            assertTrue(viewModel.uiState.value.isLeaveConfirming)

            viewModel.onLeaveDismissed()
            assertFalse(viewModel.uiState.value.isLeaveConfirming)
        }

    // S15P31E101-729 T2. 물음의 `다시 저장`은 같은 UUID·revision으로 보내 이미 저장된 식사를 돌려받는다. 식사가 둘이 되지 않는다
    @Test
    fun retryFromLeaveDialogConfirmsSameMeal() =
        mainTest {
            val repository = ReplyLostSaveRepository(lostReplies = 1)
            val viewModel = MealEntryViewModel(repository)
            viewModel.setInitialFood(gimbap, 250)
            viewModel.save()
            advanceUntilIdle()
            viewModel.onBackRequested()

            viewModel.onLeaveRetried()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertFalse(state.isLeaveConfirming)
            assertNotNull(state.savedMeal)
            val (first, retry) = repository.inputs
            assertEquals(first.clientUuid to first.clientRevision, retry.clientUuid to retry.clientRevision)
            assertEquals(1, repository.meals.size)
        }

    // S15P31E101-729 T3. 응답이 끊긴 뒤 서버가 다른 오류로 답해도 앞선 요청은 저장됐을 수 있으므로 여전히 묻는다
    @Test
    fun serverAnswerAfterReplyLostStillAsks() =
        mainTest {
            val repository = ReplyLostSaveRepository(lostReplies = 1, rejections = 1)
            val viewModel = MealEntryViewModel(repository)
            viewModel.setInitialFood(gimbap, 250)
            viewModel.save()
            advanceUntilIdle()
            viewModel.save()
            advanceUntilIdle()

            assertEquals("식사를 저장하지 못했어요. 입력을 확인하고 다시 시도해 주세요.", viewModel.uiState.value.saveError)
            assertFalse(viewModel.onBackRequested())
            assertTrue(viewModel.uiState.value.isLeaveConfirming)
        }

    // S15P31E101-729 T4. 서버가 저장을 거절했다고 답했으면 저장된 것이 없으므로 묻지 않고 떠난다
    @Test
    fun serverRejectedSaveLeavesRightAway() =
        mainTest {
            val repository = ReplyLostSaveRepository(lostReplies = 0, rejections = 1)
            val viewModel = MealEntryViewModel(repository)
            viewModel.setInitialFood(gimbap, 250)
            viewModel.save()
            advanceUntilIdle()

            assertTrue(viewModel.onBackRequested())
            assertFalse(viewModel.uiState.value.isLeaveConfirming)
            assertTrue(repository.meals.isEmpty())
        }

    // S15P31E101-729 T6. 검색으로 시작해 저장 응답이 끊긴 뒤 음식을 모두 지우고 검색을 닫아도, 묻지 않고 떠나지 않는다
    @Test
    fun searchCloseAfterReplyLostDoesNotLeave() =
        mainTest {
            val viewModel = MealEntryViewModel(ReplyLostSaveRepository(lostReplies = 1))
            viewModel.startWithSearch()
            viewModel.onFoodAdded(soup)
            viewModel.save()
            advanceUntilIdle()
            viewModel.onFoodRemoved(
                viewModel.uiState.value.foods
                    .single()
                    .key,
            )
            viewModel.onSearchOpened()

            assertFalse(viewModel.leavesOnSearchClose())
            viewModel.onSearchClosed()
            assertFalse(viewModel.onBackRequested())
            assertTrue(viewModel.uiState.value.isLeaveConfirming)
        }

    // 챌린지 08. 다른 기기에서 지운 식사는 같은 clientUuid로 다시 저장해도 살아나지 않는다
    @Test
    fun saveOfMealDeletedElsewhereAsksForNewRecord() =
        mainTest {
            val viewModel = MealEntryViewModel(FakeSaveRepository(failure = ApiException(409, "MEAL_ALREADY_DELETED")))
            viewModel.setInitialFood(gimbap, 250)

            viewModel.save()
            advanceUntilIdle()

            assertTrue(
                viewModel.uiState.value.saveError!!
                    .contains("다른 기기에서 지운"),
            )
            assertNull(viewModel.uiState.value.savedMeal)
        }

    private class FakeSaveRepository(
        private val failFirst: Boolean = false,
        private val failure: ApiException? = null,
    ) : MealSaveRepository {
        val inputs = mutableListOf<MealSaveInput>()

        override suspend fun save(input: MealSaveInput): SavedMeal {
            inputs += input
            failure?.let { throw it }
            if (failFirst && inputs.size == 1) throw ApiException(null, ApiException.NETWORK)
            return SavedMeal(42, input.mealType, input.items.map { it.foodName ?: "김밥" }, BigDecimal("210"))
        }
    }
}
