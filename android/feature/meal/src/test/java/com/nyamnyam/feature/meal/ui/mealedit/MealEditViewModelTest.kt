package com.nyamnyam.feature.meal.ui.mealedit

import androidx.lifecycle.SavedStateHandle
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.meal.data.FakeMealDetailRepository
import com.nyamnyam.feature.meal.data.MealRepository
import com.nyamnyam.feature.meal.data.model.DailyMeals
import com.nyamnyam.feature.meal.data.model.EditableMealItem
import com.nyamnyam.feature.meal.data.model.Food
import com.nyamnyam.feature.meal.data.model.MealChangeItem
import com.nyamnyam.feature.meal.data.model.MealSummary
import com.nyamnyam.feature.meal.data.model.Nutrition
import com.nyamnyam.feature.meal.data.model.RecognitionCandidate
import com.nyamnyam.feature.meal.ui.mealentry.MealFoodChoice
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
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

@OptIn(ExperimentalCoroutinesApi::class)
class MealEditViewModelTest {
    private val kimbap = Food(11, "김밥", BigDecimal("140"), BigDecimal("20"), BigDecimal("5"), BigDecimal("4"))

    private fun viewModel(
        repository: FakeMealMutationRepository,
        clock: TestClock = TestClock(),
        detailRepository: FakeMealDetailRepository? = null,
        mealRepository: MealRepository? = null,
    ) = MealEditViewModel(
        SavedStateHandle(mapOf(MealEditNavigation.ARG_MEAL_ID to 42L)),
        repository,
        clock,
        detailRepository,
        mealRepository,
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
    fun searchAddsChosenGramsAndKeepsDuplicateAmount() =
        test {
            val viewModel = viewModel(FakeMealMutationRepository())
            advanceUntilIdle()
            viewModel.onFoodAdded(kimbap, 250)
            viewModel.onFoodAdded(kimbap, 120)
            val added =
                viewModel.uiState.value.items
                    .filter { it.foodId == kimbap.id }
            assertEquals(1, added.size)
            assertEquals("250", added.single().gramsInput)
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
            viewModel.onTimeChanged("12:00")
            viewModel.save()
            advanceUntilIdle()

            val request = repository.changes.single()
            assertEquals(
                listOf(
                    MealChangeItem(foodId = 7, grams = 300, candidateRegionNo = 1, candidateRank = 1),
                    MealChangeItem(foodId = 9, grams = 250, candidateRegionNo = 2, candidateRank = 1),
                    MealChangeItem(foodId = 11, grams = 100),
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
    fun validationBlocksSaveWithMessage() =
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
                assertEquals("먹은 양을 1g에서 5,000g 사이로 정해 주세요.", viewModel.uiState.value.saveError)
            }
            viewModel.onGramsChanged(keys[0], "150")
            viewModel.onTimeChanged("12:35")
            viewModel.save()
            assertEquals("식사 시각을 오늘의 현재 시각 이전으로 다시 정해 주세요.", viewModel.uiState.value.saveError)
            viewModel.onTimeChanged("12:3")
            viewModel.save()
            viewModel.onTimeChanged("12:34")
            keys.forEach(viewModel::onFoodRemoved)
            viewModel.save()
            advanceUntilIdle()

            assertTrue(repository.changes.isEmpty())
            assertEquals("음식을 한 개 이상 담아 주세요.", viewModel.uiState.value.saveError)
            assertTrue(
                viewModel.uiState.value.items
                    .isEmpty(),
            )
        }

    @Test
    fun timeSheetAcceptsOnlyTodayUntilNow() =
        test {
            val viewModel = viewModel(FakeMealMutationRepository())
            advanceUntilIdle()

            assertTrue(viewModel.isTimeValid("00:00"))
            assertTrue(viewModel.isTimeValid("12:34"))
            assertFalse(viewModel.isTimeValid("12:35"))
            assertFalse(viewModel.isTimeValid("12:3"))
            assertFalse(viewModel.isTimeValid("25:00"))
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
            assertNull(viewModel.uiState.value.saveError)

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
    fun savedItemsShowSavedNutritionThroughPer100g() =
        test {
            val viewModel = viewModel(FakeMealMutationRepository())
            advanceUntilIdle()

            val (bibimbap, side, soup) = viewModel.uiState.value.foods
            // 저장 당시 영양(560kcal/300g)을 100g당으로 되돌려도 같은 양이면 같은 값이다
            assertEquals(0, BigDecimal("560").compareTo(bibimbap.nutrition.kcal))
            assertEquals(0, BigDecimal("80.1").compareTo(bibimbap.nutrition.carbohydrateG))
            assertNull(side.catalogId)
            assertNull(side.gramsInput)
            assertEquals(0, BigDecimal("80").compareTo(soup.nutrition.kcal))

            // 양을 바꾸면 화면은 100g당 영양으로 계산한다. 저장하면 서버가 다시 계산한다
            viewModel.onGramsChanged(bibimbap.key, "150")
            assertEquals(
                0,
                BigDecimal("280").compareTo(
                    viewModel.uiState.value.foods
                        .first()
                        .nutrition.kcal,
                ),
            )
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
                    1,
                )
            val repository =
                FakeMealMutationRepository(
                    todayMeal().copy(items = listOf(coffee, EditableMealItem(null, "집 반찬", null, null, null, null))),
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
                viewModel.uiState.value.foods
                    .drop(1)
            assertEquals("커피(저장 당시)", readded.name)
            assertEquals("100", readded.gramsInput)
            assertNull(readded.candidateRank)
            assertEquals(0, BigDecimal("51").compareTo(readded.nutrition.kcal))
            // 처음 담는 음식만 현재 목록의 100g당 값으로 계산한다
            assertEquals(0, BigDecimal("140").compareTo(added.nutrition.kcal))

            viewModel.onGramsChanged(readded.key, "250")
            assertEquals(
                0,
                BigDecimal("128").compareTo(
                    viewModel.uiState.value.foods[1]
                        .nutrition.kcal,
                ),
            )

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
    fun replaceKeepsKeyRankAndGrams() =
        test {
            val repository = FakeMealMutationRepository()
            val viewModel = viewModel(repository)
            advanceUntilIdle()
            val (bibimbap, side, soup) = viewModel.uiState.value.items

            viewModel.onReplaceRequested(bibimbap.key)
            assertTrue(viewModel.uiState.value.isSearching)
            assertEquals(bibimbap.key, viewModel.uiState.value.replacingKey)
            viewModel.onFoodReplaced(kimbap)

            val replaced =
                viewModel.uiState.value.items
                    .first()
            assertEquals(bibimbap.key, replaced.key)
            assertEquals(11L, replaced.foodId)
            assertEquals("김밥", replaced.name)
            assertEquals("300", replaced.gramsInput)
            assertEquals(1, replaced.candidateRegionNo)
            assertEquals(1, replaced.candidateRank)
            assertFalse(viewModel.uiState.value.isSearching)
            assertNull(viewModel.uiState.value.replacingKey)

            // 목록에 없는 음식을 바꾸면 100g으로 시작한다. 원래 음식(된장국)으로 바꾸면 저장 당시 이름과 영양을 쓴다
            viewModel.onReplaceRequested(side.key)
            viewModel.onFoodReplaced(Food(9, "된장국(현재)", BigDecimal("99"), BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE))
            val restored = viewModel.uiState.value.items[1]
            assertEquals("된장국", restored.name)
            assertEquals("200", restored.gramsInput)
            assertEquals(
                0,
                BigDecimal("80").compareTo(
                    restored.toEntryFood().nutrition.kcal,
                ),
            )

            viewModel.onFoodRemoved(soup.key)
            viewModel.save()
            advanceUntilIdle()
            assertEquals(
                listOf(
                    MealChangeItem(foodId = 11, grams = 300, candidateRegionNo = 1, candidateRank = 1),
                    MealChangeItem(foodId = 9, grams = 200),
                ),
                repository.changes.single().items,
            )
        }

    @Test
    fun detailGivesPhotoAndCandidateBaseGrams() =
        test {
            val details =
                FakeMealDetailRepository().apply {
                    meal =
                        FakeMealDetailRepository.detail(
                            photo =
                                FakeMealDetailRepository.photo().copy(
                                    candidates =
                                        listOf(
                                            RecognitionCandidate(1, 1, "비빔밥", 300, null),
                                            RecognitionCandidate(2, 1, "된장국", 400, null),
                                        ),
                                ),
                        )
                    photos[FakeMealDetailRepository.photoUrl()] = byteArrayOf(1, 2, 3)
                }
            val viewModel = viewModel(FakeMealMutationRepository(), detailRepository = details)
            advanceUntilIdle()

            val state = viewModel.uiState.value
            val (bibimbap, side, soup) = state.foods
            assertEquals(300, bibimbap.baseGrams)
            assertNull(side.baseGrams)
            assertEquals(400, soup.baseGrams)
            assertArrayEquals(byteArrayOf(1, 2, 3), state.photo!!.bytes)
            assertEquals(listOf(42L), details.photoMealIds)
            // 기준 중량은 바뀜 판단에 들지 않는다
            assertFalse(state.isDirty)

            // 다른 음식으로 바꾼 항목은 그 후보의 1인분 기준을 쓰지 않는다
            viewModel.onReplaceRequested(bibimbap.key)
            viewModel.onFoodReplaced(kimbap)
            assertNull(
                viewModel.uiState.value.items
                    .first()
                    .baseGrams,
            )
        }

    @Test
    fun sheetShowsDetailCandidatesAndConfirmSavesChosenRank() =
        test {
            val per100g = Nutrition(BigDecimal("150"), BigDecimal("30"), BigDecimal("4"), BigDecimal("2"))
            val details =
                FakeMealDetailRepository().apply {
                    meal =
                        FakeMealDetailRepository.detail(
                            photo =
                                FakeMealDetailRepository.photo().copy(
                                    candidates =
                                        listOf(
                                            RecognitionCandidate(1, 1, "비빔밥", 300, null, foodId = 7, nutritionPer100g = per100g),
                                            RecognitionCandidate(1, 2, "돌솥비빔밥", 350, null, foodId = 12, nutritionPer100g = per100g),
                                            RecognitionCandidate(1, 3, "산채비빔밥", null, null),
                                        ),
                                ),
                        )
                    photos[FakeMealDetailRepository.photoUrl()] = byteArrayOf(1)
                }
            val repository = FakeMealMutationRepository()
            val viewModel = viewModel(repository, detailRepository = details)
            advanceUntilIdle()

            val state = viewModel.uiState.value
            val (bibimbap, side, soup) = state.foods
            val options = state.candidatesOf(bibimbap)
            assertEquals(listOf("비빔밥", "돌솥비빔밥", "산채비빔밥"), options.map { it.name })
            assertEquals(listOf(300, 350, null), options.map { it.grams })
            assertTrue("후보에서 오지 않은 항목은 `다른 음식 검색`만 보인다", state.candidatesOf(side).isEmpty())
            assertTrue("상세가 그 영역의 후보를 주지 않았으면 후보가 없다", state.candidatesOf(soup).isEmpty())

            viewModel.onFoodConfirmed(bibimbap.key, MealFoodChoice(rank = 2, grams = 250))
            val chosen = viewModel.uiState.value.items[0]
            assertEquals(12L, chosen.foodId)
            assertEquals("돌솥비빔밥", chosen.name)
            assertEquals(2, chosen.candidateRank)
            assertEquals("250", chosen.gramsInput)
            assertTrue(viewModel.uiState.value.isDirty)

            viewModel.save()
            advanceUntilIdle()
            assertEquals(
                MealChangeItem(foodId = 12, grams = 250, candidateRegionNo = 1, candidateRank = 2),
                repository.changes
                    .single()
                    .items
                    .first(),
            )
        }

    @Test
    fun confirmWithoutChangesKeepsDraftClean() =
        test {
            val viewModel = viewModel(FakeMealMutationRepository())
            advanceUntilIdle()
            val item = viewModel.uiState.value.items[0]

            viewModel.onFoodConfirmed(item.key, MealFoodChoice(rank = null, grams = item.gramsInput!!.toInt()))
            assertFalse(viewModel.uiState.value.isDirty)
            assertTrue(
                "상세를 읽지 않았으면 후보가 없다",
                viewModel.uiState.value
                    .let { it.candidatesOf(it.foods[0]) }
                    .isEmpty(),
            )
        }

    @Test
    fun photoFailureKeepsGridAndNoPhotoMeansNoHero() =
        test {
            val details =
                FakeMealDetailRepository().apply {
                    meal = FakeMealDetailRepository.detail(photo = FakeMealDetailRepository.photo())
                    photoFailure = ApiException(null, ApiException.NETWORK)
                }
            val withPhoto = viewModel(FakeMealMutationRepository(), detailRepository = details)
            advanceUntilIdle()
            assertNotNull(withPhoto.uiState.value.photo)
            assertNull(
                withPhoto.uiState.value.photo!!
                    .bytes,
            )

            details.meal = FakeMealDetailRepository.detail(photo = null)
            val withoutPhoto = viewModel(FakeMealMutationRepository(), detailRepository = details)
            advanceUntilIdle()
            assertNull(withoutPhoto.uiState.value.photo)

            details.mealFailure = ApiException(null, ApiException.NETWORK)
            val failed = viewModel(FakeMealMutationRepository(), detailRepository = details)
            advanceUntilIdle()
            assertEquals(MealEditStatus.EDITING, failed.uiState.value.status)
            assertNull(failed.uiState.value.photo)
        }

    @Test
    fun todayKcalExcludesThisMeal() =
        test {
            val day =
                DayRepository(
                    DailyMeals(
                        date = LocalDate.parse("2026-10-26"),
                        meals = listOf(summary(41, 500), summary(42, 640)),
                        total = nutrition(1140),
                        targetKcal = BigDecimal("1850"),
                    ),
                )
            val viewModel = viewModel(FakeMealMutationRepository(), mealRepository = day)
            advanceUntilIdle()
            assertEquals(0, BigDecimal("500").compareTo(viewModel.uiState.value.todayKcalWithoutMeal))
            assertEquals(BigDecimal("1850"), viewModel.uiState.value.targetKcal)

            // 목록에서 이 식사를 찾지 못하면 계산하지 않는다
            val missing = DayRepository(day.day.copy(meals = listOf(summary(41, 500)), total = nutrition(500)))
            val other = viewModel(FakeMealMutationRepository(), mealRepository = missing)
            advanceUntilIdle()
            assertNull(other.uiState.value.todayKcalWithoutMeal)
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
            assertFalse(viewModel.uiState.value.isDirty)
            assertTrue(viewModel.onBackRequested())

            // 이미 담긴 음식(된장국)은 다시 더하지 않아 양과 후보 순번이 그대로다
            viewModel.onFoodsAdded(listOf(Food(9, "된장국", BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE)))
            assertEquals(3, viewModel.uiState.value.items.size)
            assertFalse(viewModel.uiState.value.isDirty)

            viewModel.onTimeChanged("12:00")
            assertTrue(viewModel.uiState.value.isDirty)
            viewModel.onTimeChanged("12:30")
            assertFalse(viewModel.uiState.value.isDirty)

            val first =
                viewModel.uiState.value.items
                    .first()
            viewModel.onGramsChanged(first.key, "350")
            assertTrue(viewModel.uiState.value.isDirty)
            viewModel.onGramsChanged(first.key, "300")
            assertFalse(viewModel.uiState.value.isDirty)

            // 바뀐 초안이 있어도 묻지 않고 나간다. 검색 중의 뒤로는 검색만 닫는다
            viewModel.onFoodsAdded(listOf(kimbap))
            assertTrue(viewModel.uiState.value.isDirty)
            viewModel.onSearchOpened()
            assertFalse(viewModel.onBackRequested())
            assertFalse(viewModel.uiState.value.isSearching)
            assertTrue(viewModel.onBackRequested())
        }

    private fun nutrition(kcal: Int) = Nutrition(BigDecimal(kcal), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO)

    private fun summary(
        id: Long,
        kcal: Int,
    ) = MealSummary(id, "LUNCH", LocalTime.NOON, listOf("비빔밥"), nutrition(kcal))

    /** 하루 식사 응답을 정해 둔 대역. 목표 칼로리를 줄 수 있다 */
    private class DayRepository(
        val day: DailyMeals,
    ) : MealRepository {
        override suspend fun loadDay(date: LocalDate): DailyMeals = day
    }
}
