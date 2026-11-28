package com.nyamnyam.feature.meal.ui.mealphoto

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.meal.data.MealPhotoRecognition
import com.nyamnyam.feature.meal.data.MealRepository
import com.nyamnyam.feature.meal.data.MealSaveInput
import com.nyamnyam.feature.meal.data.MealSaveItem
import com.nyamnyam.feature.meal.data.MealSaveRepository
import com.nyamnyam.feature.meal.data.RecognizedFood
import com.nyamnyam.feature.meal.data.RecognizedRegion
import com.nyamnyam.feature.meal.data.RegionBox
import com.nyamnyam.feature.meal.data.SavedMeal
import com.nyamnyam.feature.meal.data.model.Food
import com.nyamnyam.feature.meal.data.model.Nutrition
import com.nyamnyam.feature.meal.ui.mealedit.TestClock
import com.nyamnyam.feature.meal.ui.mealentry.MealFoodChoice
import com.nyamnyam.feature.meal.ui.mealentry.MealNutrition
import com.nyamnyam.feature.meal.ui.mealentry.MealType
import com.nyamnyam.feature.meal.ui.mealentry.TodayMealRepository
import com.nyamnyam.feature.meal.ui.mealentry.forGrams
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
import java.time.LocalDate
import java.time.LocalDateTime

@OptIn(ExperimentalCoroutinesApi::class)
class MealPhotoConfirmViewModelTest {
    private val noon = LocalDateTime.of(2026, 10, 27, 12, 30, 15)
    private val zero = Nutrition(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO)
    private val rice =
        RecognizedFood(
            rank = 1,
            foodId = 1203,
            name = "쌀밥",
            grams = 210,
            nutrition = Nutrition(BigDecimal("273"), BigDecimal("59.0"), BigDecimal("5.3"), BigDecimal("0.6")),
            nutritionPer100g = Nutrition(BigDecimal("130"), BigDecimal("28.1"), BigDecimal("2.5"), BigDecimal("0.3")),
        )
    private val stew = RecognizedFood(rank = 1, foodId = null, name = "돼지고기김치찌개", grams = 0, nutrition = zero, nutritionPer100g = zero)

    // 영역 둘(쌀밥, 돼지고기김치찌개)에 후보가 하나씩이다. 행은 영역마다 하나다
    private val recognized =
        MealPhotoRecognition(
            recognitionId = 42,
            recognized = true,
            regions = listOf(RecognizedRegion(1, listOf(rice)), RecognizedRegion(2, listOf(stew))),
        )
    private val failed = MealPhotoRecognition(recognitionId = 7, recognized = false, regions = emptyList())

    @Test
    fun photoEntryDoesNotSendCardFlag() =
        viewModelTest { viewModel, repository, _ ->
            viewModel.start(recognized)
            viewModel.save()
            advanceUntilIdle()
            assertFalse(repository.inputs.single().fromLastMealCard)
        }

    private val brownRice = Food(55, "현미밥", BigDecimal("150"), BigDecimal("32"), BigDecimal("3"), BigDecimal("1"))
    private val gimbap = Food(7, "김밥", BigDecimal("140"), BigDecimal("20"), BigDecimal("5"), BigDecimal("4"))

    private fun viewModelTest(
        clock: TestClock = TestClock(noon),
        repository: FakeSaveRepository = FakeSaveRepository(),
        mealRepository: MealRepository? = null,
        block: suspend TestScope.(MealPhotoConfirmViewModel, FakeSaveRepository, TestClock) -> Unit,
    ) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            block(MealPhotoConfirmViewModel(repository, clock, mealRepository), repository, clock)
        } finally {
            Dispatchers.resetMain()
        }
    }

    private val tofuStew = RecognizedFood(rank = 2, foodId = 88, name = "순두부찌개", grams = 400, nutrition = zero, nutritionPer100g = zero)
    private val soybeanStew = RecognizedFood(rank = 3, foodId = null, name = "된장찌개", grams = 0, nutrition = zero, nutritionPer100g = zero)
    private val alternatives =
        MealPhotoRecognition(
            recognitionId = 43,
            recognized = true,
            regions = listOf(RecognizedRegion(1, listOf(rice, tofuStew, soybeanStew))),
        )

    @Test
    fun searchAddsChosenGramsAndKeepsDuplicateAmount() =
        viewModelTest { viewModel, repository, _ ->
            viewModel.start(failed)
            viewModel.onFoodAdded(gimbap, 250)
            viewModel.onFoodAdded(gimbap, 120)
            assertEquals(
                250,
                viewModel.uiState.value.foods
                    .single()
                    .grams,
            )
            viewModel.save()
            advanceUntilIdle()
            assertEquals(listOf(MealSaveItem(foodId = 7, grams = 250)), repository.inputs.single().items)
        }

    // S15P31E101-660 T18
    @Test
    fun startBuildsOneRowPerRegionWithTopCandidate() =
        viewModelTest { viewModel, _, _ ->
            viewModel.start(alternatives)

            val state = viewModel.uiState.value
            assertEquals(1, state.foods.size)
            assertEquals("쌀밥", state.foods[0].name)
            assertEquals(1, state.foods[0].candidateRegionNo)
            assertEquals(1, state.foods[0].candidateRank)
        }

    // S15P31E101-660 T19
    @Test
    fun confirmingSecondCandidateReplacesRowAndSavesItsRank() =
        viewModelTest { viewModel, repository, _ ->
            viewModel.start(alternatives)
            val key =
                viewModel.uiState.value.foods[0]
                    .key
            val options = viewModel.uiState.value.let { it.candidatesOf(it.foods[0]) }
            assertEquals(listOf(1, 2, 3), options.map { it.rank })
            assertEquals(listOf(210, 400, null), options.map { it.grams })

            viewModel.onFoodConfirmed(key, MealFoodChoice(rank = 2, grams = 400))

            val chosen = viewModel.uiState.value.foods[0]
            assertEquals(key, chosen.key)
            assertEquals("순두부찌개", chosen.name)
            assertEquals(88L, chosen.catalogId)
            assertEquals("400", chosen.gramsInput)
            assertEquals(2, chosen.candidateRank)

            viewModel.save()
            advanceUntilIdle()
            assertEquals(
                listOf(MealSaveItem(foodId = 88, grams = 400, candidateRegionNo = 1, candidateRank = 2)),
                repository.inputs.single().items,
            )
        }

    // S15P31E101-660 T20
    @Test
    fun searchingAfterChoosingCandidateKeepsRegionAndRank() =
        viewModelTest { viewModel, repository, _ ->
            viewModel.start(alternatives)
            val key =
                viewModel.uiState.value.foods[0]
                    .key
            viewModel.onFoodConfirmed(key, MealFoodChoice(rank = 3, grams = null))
            assertNull(
                "영양 정보 없는 후보는 양이 없다",
                viewModel.uiState.value.foods[0]
                    .gramsInput,
            )

            viewModel.onReplaceRequested(key)
            assertTrue(viewModel.uiState.value.isSearching)
            assertEquals(key, viewModel.uiState.value.replacingKey)
            viewModel.onFoodReplaced(gimbap)

            viewModel.save()
            advanceUntilIdle()
            assertEquals(
                listOf(MealSaveItem(foodId = 7, grams = 100, candidateRegionNo = 1, candidateRank = 3)),
                repository.inputs.single().items,
            )
        }

    @Test
    fun replaceRequestOpensSearchForEveryRowAndBackClosesIt() =
        viewModelTest { viewModel, _, _ ->
            viewModel.start(alternatives)
            viewModel.onReplaceRequested(
                viewModel.uiState.value.foods[0]
                    .key,
            )
            assertTrue("대안이 있어도 시트의 `다른 음식 검색`은 검색을 연다", viewModel.uiState.value.isSearching)
            assertFalse("뒤로 가기는 검색만 닫는다", viewModel.onBackRequested())
            assertFalse(viewModel.uiState.value.isSearching)
        }

    @Test
    fun confirmWithoutChangesChangesOnlyThatRow() =
        viewModelTest { viewModel, _, _ ->
            viewModel.start(recognized)
            val (riceRow, stewRow) = viewModel.uiState.value.foods

            viewModel.onFoodConfirmed(riceRow.key, MealFoodChoice(rank = null, grams = 210))
            viewModel.onFoodConfirmed(stewRow.key, MealFoodChoice(rank = null, grams = null))
            viewModel.onFoodConfirmed(riceRow.key, MealFoodChoice(rank = null, grams = 150))

            val (riceAfter, stewAfter) = viewModel.uiState.value.foods
            assertEquals(riceRow.copy(gramsInput = "150"), riceAfter)
            assertEquals(stewRow, stewAfter)
        }

    @Test
    fun searchAddedFoodHasNoCandidates() =
        viewModelTest { viewModel, _, _ ->
            viewModel.start(recognized)
            viewModel.onFoodAdded(gimbap, 120)
            val added =
                viewModel.uiState.value.foods
                    .last()

            viewModel.onFoodConfirmed(added.key, MealFoodChoice(rank = null, grams = 120))
            assertEquals(
                added,
                viewModel.uiState.value.foods
                    .last(),
            )
            assertTrue(
                viewModel.uiState.value
                    .let { it.candidatesOf(it.foods.last()) }
                    .isEmpty(),
            )
        }

    // T3
    @Test
    fun startBuildsDraftFromCandidates() =
        viewModelTest { viewModel, _, _ ->
            viewModel.start(recognized)

            val state = viewModel.uiState.value
            assertEquals(42L, state.recognitionId)
            assertTrue(state.recognized)
            assertEquals("영역마다 1순위 행 하나", listOf(1, 2), state.foods.map { it.candidateRegionNo })
            assertEquals(listOf(1, 1), state.foods.map { it.candidateRank })
            val riceItem = state.foods[0]
            assertEquals(1203L, riceItem.catalogId)
            assertEquals("210", riceItem.gramsInput)
            assertEquals("후보의 양이 1인분 기준 중량이다", 210, riceItem.baseGrams)
            // 후보 양 그대로면 100g당 값으로 계산한 영양이 서버가 준 추정 영양과 같다(Q-MEAL-19)
            assertEquals(rice.nutrition.toMeal(), riceItem.nutrition)
            val stewItem = state.foods[1]
            assertNull(stewItem.catalogId)
            assertNull(stewItem.gramsInput)
            assertEquals(MealType.LUNCH, state.mealType)
            assertEquals(LocalDate.of(2026, 10, 27), state.mealDate)
            assertEquals("12:30", state.timeInput)
            assertFalse(state.isSearching)
        }

    // T4
    @Test
    fun startIgnoresSameRecognitionTwice() =
        viewModelTest { viewModel, _, _ ->
            viewModel.start(recognized)
            viewModel.onFoodRemoved(
                viewModel.uiState.value.foods[1]
                    .key,
            )
            viewModel.onMealTypeChanged(MealType.DINNER)

            viewModel.start(recognized)

            assertEquals(1, viewModel.uiState.value.foods.size)
            assertEquals(MealType.DINNER, viewModel.uiState.value.mealType)
        }

    // T5
    @Test
    fun gramsChangeRecalculatesNutrition() =
        viewModelTest { viewModel, _, _ ->
            viewModel.start(recognized)
            val key =
                viewModel.uiState.value.foods[0]
                    .key

            viewModel.onGramsChanged(key, "105")

            val item = viewModel.uiState.value.foods[0]
            assertEquals(MealNutrition(BigDecimal("137"), BigDecimal("29.5"), BigDecimal("2.6"), BigDecimal("0.3")), item.nutrition)
            viewModel.onGramsChanged(
                viewModel.uiState.value.foods[1]
                    .key,
                "300",
            )
            assertNull(
                "목록 밖 음식은 양을 받지 않는다",
                viewModel.uiState.value.foods[1]
                    .gramsInput,
            )
        }

    // T6
    @Test
    fun replaceKeepsCandidateRank() =
        viewModelTest { viewModel, _, _ ->
            viewModel.start(recognized)
            val (riceItem, stewItem) = viewModel.uiState.value.foods
            viewModel.onGramsChanged(riceItem.key, "250")

            viewModel.onReplaceRequested(riceItem.key)
            assertTrue(viewModel.uiState.value.isSearching)
            assertEquals(riceItem.key, viewModel.uiState.value.replacingKey)
            viewModel.onFoodReplaced(brownRice)

            val replaced = viewModel.uiState.value.foods[0]
            assertEquals(1, replaced.candidateRegionNo)
            assertEquals(1, replaced.candidateRank)
            assertEquals(55L, replaced.catalogId)
            assertEquals("현미밥", replaced.name)
            assertEquals("사진 속 양은 그대로 둔다", "250", replaced.gramsInput)
            assertNull("검색 결과에는 1인분 중량이 없다", replaced.baseGrams)
            assertEquals(
                MealNutrition(BigDecimal("150"), BigDecimal("32"), BigDecimal("3"), BigDecimal("1")).forGrams(250),
                replaced.nutrition,
            )
            assertFalse(viewModel.uiState.value.isSearching)

            // 목록 밖 후보를 목록 음식으로 바꾸면 양이 없으므로 100g으로 시작한다
            viewModel.onReplaceRequested(stewItem.key)
            viewModel.onFoodReplaced(gimbap)
            val stewReplaced = viewModel.uiState.value.foods[1]
            assertEquals(2, stewReplaced.candidateRegionNo)
            assertEquals(1, stewReplaced.candidateRank)
            assertEquals("100", stewReplaced.gramsInput)
        }

    @Test
    fun addedFoodCanBeReplacedWithoutRank() =
        viewModelTest { viewModel, repository, _ ->
            viewModel.start(recognized)
            viewModel.onSearchOpened()
            viewModel.onFoodAdded(gimbap)
            val added =
                viewModel.uiState.value.foods
                    .last()

            viewModel.onReplaceRequested(added.key)
            assertTrue(viewModel.uiState.value.isSearching)
            viewModel.onFoodReplaced(brownRice)
            viewModel.save()
            advanceUntilIdle()

            assertEquals(
                MealSaveItem(foodId = 55, grams = 100),
                repository.inputs
                    .single()
                    .items
                    .last(),
            )
        }

    // T7
    @Test
    fun savesPhotoMealWithRanks() =
        viewModelTest { viewModel, repository, _ ->
            viewModel.start(recognized)
            viewModel.onFoodRemoved(
                viewModel.uiState.value.foods[1]
                    .key,
            )
            viewModel.onSearchOpened()
            assertNull(viewModel.uiState.value.replacingKey)
            viewModel.onFoodAdded(gimbap)
            assertFalse("고르면 곧바로 M3로 돌아간다", viewModel.uiState.value.isSearching)
            // 이미 담긴 후보 음식(쌀밥 1203)을 다시 골라도 양과 순번을 지키려고 더하지 않는다
            viewModel.onSearchOpened()
            viewModel.onFoodAdded(Food(1203, "쌀밥", BigDecimal("130"), BigDecimal("28.1"), BigDecimal("2.5"), BigDecimal("0.3")))

            viewModel.save()
            advanceUntilIdle()

            val input = repository.inputs.single()
            assertEquals(42L, input.photoRecognitionId)
            assertEquals("2026-10-27T12:30+09:00", input.eatenAt)
            assertEquals("LUNCH", input.mealType)
            assertEquals(
                listOf(
                    MealSaveItem(foodId = 1203, grams = 210, candidateRegionNo = 1, candidateRank = 1),
                    MealSaveItem(foodId = 7, grams = 100),
                ),
                input.items,
            )
        }

    @Test
    fun unlistedCandidateIsSentByNameWithItsRank() =
        viewModelTest { viewModel, repository, _ ->
            viewModel.start(recognized)

            viewModel.save()
            advanceUntilIdle()

            assertEquals(
                listOf(
                    MealSaveItem(foodId = 1203, grams = 210, candidateRegionNo = 1, candidateRank = 1),
                    MealSaveItem(foodName = "돼지고기김치찌개", candidateRegionNo = 2, candidateRank = 1),
                ),
                repository.inputs.single().items,
            )
        }

    // T8
    @Test
    fun failedRecognitionSavesSearchedFoodsWithPhoto() =
        viewModelTest { viewModel, repository, _ ->
            viewModel.start(failed)
            assertFalse(viewModel.uiState.value.recognized)
            assertTrue(
                viewModel.uiState.value.foods
                    .isEmpty(),
            )

            viewModel.onSearchOpened()
            viewModel.onFoodAdded(gimbap)
            viewModel.save()
            advanceUntilIdle()

            val input = repository.inputs.single()
            assertEquals("실패한 인식도 같은 사진의 ID를 보낸다", 7L, input.photoRecognitionId)
            assertTrue(input.items.all { it.candidateRank == null })
            assertEquals(listOf(MealSaveItem(foodId = 7, grams = 100)), input.items)
        }

    // T9
    @Test
    fun duplicateSaveTapsSendOnce() =
        viewModelTest { viewModel, repository, _ ->
            val gate = CompletableDeferred<Unit>().also { repository.gate = it }
            viewModel.start(recognized)

            viewModel.save()
            viewModel.save()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.isSaving)
            viewModel.save()
            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(1, repository.inputs.size)
            assertNotNull(viewModel.uiState.value.savedMeal)
        }

    // T10
    @Test
    fun failureKeepsDraftAndRetryReusesRevision() =
        viewModelTest { viewModel, repository, _ ->
            repository.failures += ApiException(null, ApiException.NETWORK)
            repository.failures += ApiException(500, "INTERNAL_ERROR")
            viewModel.start(recognized)
            viewModel.onGramsChanged(
                viewModel.uiState.value.foods[0]
                    .key,
                "300",
            )

            viewModel.save()
            advanceUntilIdle()
            val afterFailure = viewModel.uiState.value
            assertEquals(PhotoMealSaveError.NETWORK, afterFailure.saveError)
            assertFalse(afterFailure.isSaving)
            assertEquals("초안을 잃지 않는다", "300", afterFailure.foods[0].gramsInput)
            assertEquals(2, afterFailure.foods.size)

            viewModel.save()
            advanceUntilIdle()
            assertEquals(PhotoMealSaveError.OTHER, viewModel.uiState.value.saveError)
            viewModel.onTimeChanged("12:00")
            viewModel.save()
            advanceUntilIdle()

            val (first, retry, edited) = repository.inputs
            assertEquals(first.clientUuid, retry.clientUuid)
            assertEquals("같은 초안은 같은 순번으로 다시 보낸다", first.clientRevision, retry.clientRevision)
            assertEquals(first.clientUuid, edited.clientUuid)
            assertEquals("고친 초안은 순번을 올린다", first.clientRevision + 1, edited.clientRevision)
            assertNull(viewModel.uiState.value.saveError)
            assertNotNull(viewModel.uiState.value.savedMeal)
        }

    @Test
    fun revisionConflictMakesNextSaveUseNewRevision() =
        viewModelTest { viewModel, repository, _ ->
            repository.failures += ApiException(409, "MEAL_CLIENT_REVISION_CONFLICT")
            viewModel.start(recognized)

            viewModel.save()
            advanceUntilIdle()
            viewModel.save()
            advanceUntilIdle()

            assertEquals(listOf(1, 2), repository.inputs.map { it.clientRevision })
        }

    // T11
    @Test
    fun invalidDraftIsNotSent() =
        viewModelTest { viewModel, repository, _ ->
            viewModel.start(failed)
            viewModel.save()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.showErrors)
            assertEquals("버튼이 아무 반응 없이 끝나지 않는다", PhotoMealSaveError.NO_ITEMS, viewModel.uiState.value.saveError)

            viewModel.start(recognized)
            viewModel.onGramsChanged(
                viewModel.uiState.value.foods[0]
                    .key,
                "0",
            )
            viewModel.save()
            advanceUntilIdle()
            assertEquals(PhotoMealSaveError.INVALID, viewModel.uiState.value.saveError)

            viewModel.onGramsChanged(
                viewModel.uiState.value.foods[0]
                    .key,
                "210",
            )
            viewModel.onTimeChanged("12:31")
            viewModel.save()
            advanceUntilIdle()
            assertEquals(PhotoMealSaveError.TIME, viewModel.uiState.value.saveError)

            viewModel.onTimeChanged("12:3")
            viewModel.save()
            advanceUntilIdle()

            assertTrue("빈 목록, 잘못된 양, 미래 시각, 형식 오류는 보내지 않는다", repository.inputs.isEmpty())
            assertTrue(viewModel.uiState.value.showErrors)
        }

    // T12
    @Test
    fun saveErrorsMapToMessages() =
        viewModelTest { viewModel, repository, _ ->
            val cases =
                listOf(
                    "MEAL_EATEN_AT_OUT_OF_RANGE" to PhotoMealSaveError.TIME,
                    "MEAL_PAST_DAY_LOCKED" to PhotoMealSaveError.TIME,
                    "MEAL_PHOTO_RECOGNITION_CONFLICT" to PhotoMealSaveError.ALREADY_SAVED,
                    "MEAL_ALREADY_DELETED" to PhotoMealSaveError.DELETED,
                    "MEAL_ITEM_REQUIRED" to PhotoMealSaveError.NO_ITEMS,
                    "INVALID_INPUT" to PhotoMealSaveError.INVALID,
                    "MEMBER_NOT_ONBOARDED" to PhotoMealSaveError.NOT_ONBOARDED,
                    "UNKNOWN" to PhotoMealSaveError.OTHER,
                )
            viewModel.start(recognized)
            cases.forEach { (code, expected) ->
                repository.failures += ApiException(400, code)
                viewModel.save()
                advanceUntilIdle()
                assertEquals(code, expected, viewModel.uiState.value.saveError)
            }
            repository.failures += IllegalStateException("parse")
            viewModel.save()
            advanceUntilIdle()
            assertEquals(PhotoMealSaveError.OTHER, viewModel.uiState.value.saveError)
            assertEquals(2, viewModel.uiState.value.foods.size)
        }

    // T13
    @Test
    fun editsAndBackAreBlockedWhileSaving() =
        viewModelTest { viewModel, repository, _ ->
            val gate = CompletableDeferred<Unit>().also { repository.gate = it }
            viewModel.start(recognized)
            viewModel.save()
            advanceUntilIdle()
            val before = viewModel.uiState.value

            viewModel.onFoodRemoved(before.foods[0].key)
            viewModel.onGramsChanged(before.foods[0].key, "1")
            viewModel.onMealTypeChanged(MealType.SNACK)
            viewModel.onSearchOpened()
            viewModel.onReplaceRequested(before.foods[0].key)

            assertEquals(before, viewModel.uiState.value)
            assertFalse("응답을 기다리는 동안 나가지 않는다", viewModel.onBackRequested())
            gate.complete(Unit)
            advanceUntilIdle()
        }

    // T14
    @Test
    fun backLeavesWithoutAsking() =
        viewModelTest { viewModel, _, _ ->
            assertTrue("확인을 시작하기 전에는 바로 나간다", viewModel.onBackRequested())
            viewModel.start(recognized)

            viewModel.onSearchOpened()
            assertFalse(viewModel.onBackRequested())
            assertFalse("검색은 닫기만 한다", viewModel.uiState.value.isSearching)

            assertTrue("HTML에 버리기 확인이 없어 바로 떠난다", viewModel.onBackRequested())
            assertEquals(2, viewModel.uiState.value.foods.size)
        }

    // T15
    @Test
    fun successShowsSavedMeal() =
        viewModelTest { viewModel, repository, _ ->
            viewModel.start(recognized)
            viewModel.save()
            advanceUntilIdle()

            val saved = viewModel.uiState.value.savedMeal
            assertEquals(repository.saved, saved)
            viewModel.save()
            viewModel.onFoodRemoved(
                viewModel.uiState.value.foods[0]
                    .key,
            )
            advanceUntilIdle()
            assertEquals(1, repository.inputs.size)
            assertEquals(2, viewModel.uiState.value.foods.size)
            assertTrue("저장한 뒤에는 완료 화면 없이 떠난다", viewModel.onBackRequested())
        }

    // T16
    @Test
    fun midnightMovesDateToToday() =
        viewModelTest(clock = TestClock(LocalDateTime.of(2026, 10, 27, 23, 50))) { viewModel, repository, clock ->
            viewModel.start(recognized)
            assertEquals("23:50", viewModel.uiState.value.timeInput)

            clock.now = LocalDateTime.of(2026, 10, 28, 0, 5)
            viewModel.save()
            advanceUntilIdle()

            assertEquals(LocalDate.of(2026, 10, 28), viewModel.uiState.value.mealDate)
            assertTrue("오늘의 23:50은 아직 오지 않았다", repository.inputs.isEmpty())
            viewModel.onTimeChanged("00:01")
            viewModel.save()
            advanceUntilIdle()
            assertEquals("2026-10-28T00:01+09:00", repository.inputs.single().eatenAt)
        }

    @Test
    fun startLoadsTodayGoal() =
        viewModelTest(mealRepository = TodayMealRepository()) { viewModel, _, _ ->
            viewModel.start(recognized)
            advanceUntilIdle()

            assertEquals(BigDecimal("1240"), viewModel.uiState.value.todayKcal)
            assertEquals(BigDecimal("1850"), viewModel.uiState.value.targetKcal)
        }

    @Test
    fun goalFailureKeepsConfirming() =
        viewModelTest(mealRepository = TodayMealRepository(failure = ApiException(null, ApiException.NETWORK))) { viewModel, _, _ ->
            viewModel.start(recognized)
            advanceUntilIdle()

            assertNull(viewModel.uiState.value.targetKcal)
            assertEquals(2, viewModel.uiState.value.foods.size)
        }

    @Test
    fun timeSheetAcceptsOnlyTodayUntilNow() =
        viewModelTest { viewModel, _, _ ->
            assertTrue(viewModel.isTimeValid("00:00"))
            assertTrue(viewModel.isTimeValid("12:30"))
            assertFalse(viewModel.isTimeValid("12:31"))
            assertFalse(viewModel.isTimeValid("1230"))
        }

    private val gimbapFood = RecognizedFood(rank = 1, foodId = 7, name = "김밥", grams = 200, nutrition = zero, nutritionPer100g = zero)

    private fun boxed(
        no: Int,
        food: RecognizedFood,
        alternative: RecognizedFood? = null,
    ) = RecognizedRegion(no, listOfNotNull(food, alternative), RegionBox(0.1f * no, 0.2f, 0.2f, 0.3f))

    private val threeBoxed =
        MealPhotoRecognition(
            recognitionId = 61,
            recognized = true,
            regions = listOf(boxed(1, rice), boxed(2, stew, tofuStew), boxed(3, gimbapFood)),
        )

    // S15P31E101-661 T33. 상자를 누르면 확인 화면이 그 키의 음식 시트를 연다. 상자의 키가 그 영역의 행과 후보로 이어지는지 본다
    @Test
    fun boxTapOpensCandidateSheetForRegion() =
        viewModelTest { viewModel, _, _ ->
            viewModel.start(threeBoxed)
            val second = viewModel.uiState.value.detections[1]

            val state = viewModel.uiState.value
            val food = state.foods.single { it.key == second.key }
            assertEquals(2, state.regionOf(food)?.regionNo)
            assertEquals(listOf("돼지고기김치찌개", "순두부찌개"), state.candidatesOf(food).map { it.name })
            assertEquals("고른 상자는 시트를 여는 화면이 정한다", listOf(false, false, false), state.detections.map { it.active })
        }

    // S15P31E101-661 T34
    @Test
    fun removingRowRemovesItsBox() =
        viewModelTest { viewModel, repository, _ ->
            viewModel.start(threeBoxed)
            val second = viewModel.uiState.value.foods[1]

            viewModel.onFoodRemoved(second.key)

            val state = viewModel.uiState.value
            assertEquals(2, state.foods.size)
            assertEquals(listOf("쌀밥", "김밥"), state.detections.map { it.label })
            assertEquals("번호는 남은 행 차례로 당겨진다", listOf(1, 2), state.detections.map { it.number })
            viewModel.save()
            advanceUntilIdle()
            assertEquals(
                listOf(1, 3),
                repository.inputs
                    .single()
                    .items
                    .map { it.candidateRegionNo },
            )
        }

    // S15P31E101-661 T34. 음식 시트에서 다른 후보로 바꾼 영역도 시트의 `빼기`로 빼면 행과 상자가 함께 빠진다
    @Test
    fun removeFromSheetRemovesRegion() =
        viewModelTest { viewModel, repository, _ ->
            viewModel.start(threeBoxed)
            val key =
                viewModel.uiState.value.foods[1]
                    .key
            viewModel.onFoodConfirmed(key, MealFoodChoice(rank = 2, grams = 400))
            assertEquals(
                "순두부찌개",
                viewModel.uiState.value.detections[1]
                    .label,
            )

            viewModel.onFoodRemoved(key)

            val state = viewModel.uiState.value
            assertEquals(2, state.foods.size)
            assertEquals(2, state.detections.size)
            viewModel.save()
            advanceUntilIdle()
            assertEquals(
                listOf(1, 3),
                repository.inputs
                    .single()
                    .items
                    .map { it.candidateRegionNo },
            )
        }

    // S15P31E101-661 T35a
    @Test
    fun addingFoodAlongsideBoxedRegionsSavesIt() =
        viewModelTest { viewModel, repository, _ ->
            viewModel.start(threeBoxed)

            viewModel.onSearchOpened()
            viewModel.onFoodAdded(brownRice)

            assertEquals("상자 셋은 그대로다", 3, viewModel.uiState.value.detections.size)
            viewModel.save()
            advanceUntilIdle()
            val added =
                repository.inputs
                    .single()
                    .items
                    .last()
            assertEquals(MealSaveItem(foodId = 55, grams = 100), added)
            assertNull(added.candidateRegionNo)
            assertNull(added.candidateRank)
        }

    @Test
    fun regionWithoutBoxHasNoDetection() =
        viewModelTest { viewModel, _, _ ->
            viewModel.start(recognized)

            assertTrue(
                viewModel.uiState.value.detections
                    .isEmpty(),
            )
        }

    // S15P31E101-718 T1. 서버가 저장한 뒤 응답이 끊기면, 실패를 보고 바로 떠나지 못하고 이미 저장됐을 수 있다는 물음을 받는다
    @Test
    fun replyLostSaveAsksBeforeLeaving() =
        viewModelTest(repository = ReplyLostSaveRepository(lostReplies = 1)) { viewModel, repository, _ ->
            viewModel.start(recognized)

            viewModel.save()
            advanceUntilIdle()

            assertEquals(PhotoMealSaveError.NETWORK, viewModel.uiState.value.saveError)
            assertEquals("서버에는 식사가 남아 있다", 1, (repository as ReplyLostSaveRepository).meals.size)
            assertFalse("바로 떠나지 않는다", viewModel.onBackRequested())
            assertTrue(viewModel.uiState.value.isLeaveConfirming)

            viewModel.onLeaveDismissed()
            assertFalse(viewModel.uiState.value.isLeaveConfirming)
        }

    // S15P31E101-718 T2. 물음의 `다시 저장`은 같은 UUID·revision으로 보내 이미 저장된 식사를 돌려받는다. 식사가 둘이 되지 않는다
    @Test
    fun retryFromLeaveDialogConfirmsSameMeal() =
        viewModelTest(repository = ReplyLostSaveRepository(lostReplies = 1)) { viewModel, repository, _ ->
            viewModel.start(recognized)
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
            assertEquals(1, (repository as ReplyLostSaveRepository).meals.size)
        }

    // S15P31E101-718 T3. 응답이 끊긴 뒤 서버가 다른 오류로 답해도 앞선 요청은 저장됐을 수 있으므로 여전히 묻는다
    @Test
    fun serverAnswerAfterReplyLostStillAsks() =
        viewModelTest { viewModel, repository, _ ->
            repository.failures += ApiException(null, ApiException.NETWORK)
            repository.failures += ApiException(500, "INTERNAL_ERROR")
            viewModel.start(recognized)
            viewModel.save()
            advanceUntilIdle()
            viewModel.save()
            advanceUntilIdle()

            assertEquals(PhotoMealSaveError.OTHER, viewModel.uiState.value.saveError)
            assertFalse(viewModel.onBackRequested())
            assertTrue(viewModel.uiState.value.isLeaveConfirming)
        }

    // S15P31E101-718 T4. 서버가 저장을 거절했다고 답했으면 저장된 것이 없으므로 묻지 않고 떠난다
    @Test
    fun serverRejectedSaveLeavesRightAway() =
        viewModelTest { viewModel, repository, _ ->
            repository.failures += ApiException(500, "INTERNAL_ERROR")
            viewModel.start(recognized)
            viewModel.save()
            advanceUntilIdle()

            assertTrue(viewModel.onBackRequested())
            assertFalse(viewModel.uiState.value.isLeaveConfirming)
        }

    private fun Nutrition.toMeal() = MealNutrition(kcal, carbohydrateG, proteinG, fatG)

    /**
     * 서버처럼 같은 UUID의 식사를 하나만 두고(멱등), 처음 [lostReplies]번은 저장한 뒤 응답이 끊긴다(읽기 타임아웃).
     * [ApiException.NETWORK]은 ApiCall이 연결 실패와 읽기 타임아웃을 함께 바꾼 코드다.
     */
    class ReplyLostSaveRepository(
        private var lostReplies: Int,
    ) : FakeSaveRepository() {
        val meals = mutableMapOf<String, SavedMeal>()

        override suspend fun save(input: MealSaveInput): SavedMeal {
            inputs += input
            val meal = meals.getOrPut(input.clientUuid) { saved }
            if (lostReplies > 0) {
                lostReplies--
                throw ApiException(null, ApiException.NETWORK)
            }
            return meal
        }
    }

    open class FakeSaveRepository : MealSaveRepository {
        val inputs = mutableListOf<MealSaveInput>()
        val failures = ArrayDeque<Exception>()
        var gate: CompletableDeferred<Unit>? = null
        val saved = SavedMeal(id = 101, mealType = "LUNCH", foodNames = listOf("쌀밥"), totalKcal = BigDecimal("273"))

        override suspend fun save(input: MealSaveInput): SavedMeal {
            inputs += input
            gate?.await()
            failures.removeFirstOrNull()?.let { throw it }
            return saved
        }
    }
}
