package com.nyamnyam.feature.workout.ui.exercisesearch

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.workout.data.FakeExerciseCatalogRepository
import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.Equipment
import com.nyamnyam.feature.workout.data.model.Exercise
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.WeightType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ExerciseSearchViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val bench = exercise(42, "바벨 벤치프레스", "Barbell Bench Press", BodyPart.CHEST)
    private val squat = exercise(43, "스쿼트", "Squat", BodyPart.LOWER_BODY)
    private val shoulder = exercise(44, "숄더 프레스", "Shoulder Press", BodyPart.SHOULDER)

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    /** 플랜 S15P31E101-490 T14. 추천 화면이 넘긴 처음 부위로 열고, 고정이면 부위를 바꾸지 않는다. 인자가 없으면 전체다 */
    @Test
    fun startBodyPartAndLock() =
        runTest {
            val cardio = exercise(9001, "러닝머신", "Treadmill", BodyPart.CARDIO)
            val repository = FakeExerciseCatalogRepository(exercises = listOf(bench, squat, cardio))

            val lower =
                ExerciseSearchViewModel(
                    repository,
                    androidx.lifecycle.SavedStateHandle(mapOf(ExerciseSearchNavigation.ARG_BODY_PART to "LOWER_BODY")),
                )
            advanceUntilIdle()
            assertEquals(BodyPart.LOWER_BODY, lower.uiState.value.bodyPart)
            assertFalse(lower.uiState.value.bodyPartLocked)
            assertEquals(
                listOf(43L),
                lower.uiState.value.exercises
                    .map { it.id },
            )
            lower.onBodyPartSelected(null)
            advanceUntilIdle()
            assertNull(lower.uiState.value.bodyPart)

            val locked =
                ExerciseSearchViewModel(
                    repository,
                    androidx.lifecycle.SavedStateHandle(
                        mapOf(ExerciseSearchNavigation.ARG_BODY_PART to "CARDIO", ExerciseSearchNavigation.ARG_LOCK_BODY_PART to true),
                    ),
                )
            advanceUntilIdle()
            locked.onBodyPartSelected(BodyPart.CHEST)
            advanceUntilIdle()
            assertTrue(locked.uiState.value.bodyPartLocked)
            assertEquals(BodyPart.CARDIO, locked.uiState.value.bodyPart)
            assertEquals(
                listOf(9001L),
                locked.uiState.value.exercises
                    .map { it.id },
            )

            val plain = ExerciseSearchViewModel(repository)
            advanceUntilIdle()
            assertNull(plain.uiState.value.bodyPart)
            assertFalse(plain.uiState.value.bodyPartLocked)
            assertEquals(3, plain.uiState.value.exercises.size)
        }

    @Test
    fun entryShowsCachedExercisesBeforeRefreshCompletes() =
        runTest {
            val repository = FakeExerciseCatalogRepository(exercises = listOf(bench, squat))
            val viewModel = ExerciseSearchViewModel(repository)
            advanceUntilIdle()
            assertEquals(
                listOf(42L, 43L),
                viewModel.uiState.value.exercises
                    .map { it.id },
            )
            assertEquals(0, repository.refreshCount)
            val refresh = CompletableDeferred<Unit>()
            repository.beforeRefresh = { refresh.await() }
            viewModel.onRefresh()
            runCurrent()
            assertTrue(viewModel.uiState.value.isRefreshing)
            viewModel.onKeywordChanged("벤치")
            runCurrent()
            assertEquals(
                listOf(42L),
                viewModel.uiState.value.exercises
                    .map { it.id },
            )
            viewModel.onExerciseSelected(42)
            assertEquals(42L, viewModel.uiState.value.pendingSelectedExerciseId)
            refresh.complete(Unit)
            advanceUntilIdle()
        }

    @Test
    fun searchesKoreanName() =
        runTest {
            val viewModel = ExerciseSearchViewModel(catalog())
            advanceUntilIdle()
            viewModel.onKeywordChanged("벤치")
            advanceUntilIdle()
            assertEquals(
                listOf(42L),
                viewModel.uiState.value.exercises
                    .map { it.id },
            )
        }

    @Test
    fun searchesEnglishName() =
        runTest {
            val viewModel = ExerciseSearchViewModel(catalog())
            advanceUntilIdle()
            viewModel.onKeywordChanged(" BENCH ")
            advanceUntilIdle()
            assertEquals(
                listOf(42L),
                viewModel.uiState.value.exercises
                    .map { it.id },
            )
        }

    @Test
    fun combinesKeywordAndBodyPart() =
        runTest {
            val viewModel = ExerciseSearchViewModel(catalog())
            advanceUntilIdle()
            viewModel.onKeywordChanged("프레스")
            viewModel.onBodyPartSelected(BodyPart.CHEST)
            advanceUntilIdle()
            assertEquals(
                listOf(42L),
                viewModel.uiState.value.exercises
                    .map { it.id },
            )
        }

    @Test
    fun clearsFiltersAndKeepsRepositoryOrder() =
        runTest {
            val viewModel = ExerciseSearchViewModel(catalog())
            advanceUntilIdle()
            viewModel.onKeywordChanged("벤치")
            viewModel.onBodyPartSelected(BodyPart.CHEST)
            advanceUntilIdle()
            viewModel.onKeywordChanged("")
            viewModel.onBodyPartSelected(null)
            advanceUntilIdle()
            assertEquals(
                listOf(42L, 44L, 43L),
                viewModel.uiState.value.exercises
                    .map { it.id },
            )
        }

    @Test
    fun noCatalogFailureShowsFirstConnectionGuide() =
        runTest {
            val repository = FakeExerciseCatalogRepository(refreshError = networkFailure())
            val viewModel = ExerciseSearchViewModel(repository)
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.hasCatalog)
            assertFalse(viewModel.uiState.value.isLoading)
            assertEquals(CatalogNotice.FIRST_CONNECTION, viewModel.uiState.value.notice)
            assertEquals(1, repository.refreshCount)
        }

    @Test
    fun firstDownloadSuccessShowsExercises() =
        runTest {
            val refresh = CompletableDeferred<Unit>()
            val repository =
                FakeExerciseCatalogRepository().apply {
                    refreshedExercises = listOf(bench)
                    beforeRefresh = { refresh.await() }
                }
            val viewModel = ExerciseSearchViewModel(repository)
            runCurrent()
            assertTrue(viewModel.uiState.value.isLoading)
            assertEquals(1, repository.refreshCount)
            refresh.complete(Unit)
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.hasCatalog)
            assertFalse(viewModel.uiState.value.isLoading)
            assertEquals(
                listOf(42L),
                viewModel.uiState.value.exercises
                    .map { it.id },
            )
            assertNull(viewModel.uiState.value.notice)
            assertEquals(1, repository.refreshCount)
        }

    @Test
    fun emptySearchIsDifferentFromMissingCatalog() =
        runTest {
            val viewModel = ExerciseSearchViewModel(catalog())
            advanceUntilIdle()
            viewModel.onKeywordChanged("없는 종목")
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.hasCatalog)
            assertTrue(
                viewModel.uiState.value.exercises
                    .isEmpty(),
            )
            assertNull(viewModel.uiState.value.notice)
        }

    @Test
    fun refreshNetworkFailureKeepsSearchAndSelection() =
        runTest {
            val repository = catalog().apply { refreshError = networkFailure() }
            val viewModel = ExerciseSearchViewModel(repository)
            advanceUntilIdle()
            viewModel.onKeywordChanged("벤치")
            advanceUntilIdle()
            viewModel.onRefresh()
            advanceUntilIdle()
            assertEquals("벤치", viewModel.uiState.value.keyword)
            assertEquals(
                listOf(42L),
                viewModel.uiState.value.exercises
                    .map { it.id },
            )
            assertEquals(CatalogNotice.CONNECTION, viewModel.uiState.value.notice)
            viewModel.onExerciseSelected(42)
            assertEquals(42L, viewModel.uiState.value.pendingSelectedExerciseId)
        }

    @Test
    fun refreshOtherFailureKeepsResultsWithoutOfflineClaim() =
        runTest {
            for (failure in listOf(ApiException(500, "SERVER_ERROR", "private detail"), IllegalStateException("disk detail"))) {
                val viewModel = ExerciseSearchViewModel(catalog().apply { refreshError = failure })
                advanceUntilIdle()
                viewModel.onRefresh()
                advanceUntilIdle()
                assertEquals(
                    listOf(42L, 44L, 43L),
                    viewModel.uiState.value.exercises
                        .map { it.id },
                )
                assertEquals(CatalogNotice.REFRESH_FAILED, viewModel.uiState.value.notice)
                assertFalse(viewModel.uiState.value.isRefreshing)
            }
        }

    @Test
    fun successfulRetryUsesLatestFiltersAndClearsError() =
        runTest {
            val repository = catalog().apply { refreshError = networkFailure() }
            val viewModel = ExerciseSearchViewModel(repository)
            advanceUntilIdle()
            viewModel.onRefresh()
            advanceUntilIdle()
            val refresh = CompletableDeferred<Unit>()
            repository.refreshError = null
            repository.beforeRefresh = { refresh.await() }
            viewModel.onRefresh()
            runCurrent()
            viewModel.onKeywordChanged("프레스")
            viewModel.onBodyPartSelected(BodyPart.SHOULDER)
            runCurrent()
            refresh.complete(Unit)
            advanceUntilIdle()
            assertEquals(
                listOf(44L),
                viewModel.uiState.value.exercises
                    .map { it.id },
            )
            assertNull(viewModel.uiState.value.notice)
            assertFalse(viewModel.uiState.value.isRefreshing)
        }

    @Test
    fun selectionRemainsPendingUntilConsumed() =
        runTest {
            val viewModel = ExerciseSearchViewModel(catalog())
            advanceUntilIdle()
            viewModel.onExerciseSelected(42)
            advanceUntilIdle()
            assertEquals(42L, viewModel.uiState.value.pendingSelectedExerciseId)
            viewModel.onSelectionConsumed()
            assertNull(viewModel.uiState.value.pendingSelectedExerciseId)
        }

    @Test
    fun ignoresInvalidAndDuplicateSelections() =
        runTest {
            val viewModel = ExerciseSearchViewModel(catalog())
            advanceUntilIdle()
            viewModel.onExerciseSelected(999)
            assertNull(viewModel.uiState.value.pendingSelectedExerciseId)
            viewModel.onExerciseSelected(42)
            viewModel.onExerciseSelected(43)
            assertEquals(42L, viewModel.uiState.value.pendingSelectedExerciseId)
            val next = ExerciseSearchViewModel(catalog())
            advanceUntilIdle()
            next.onExerciseSelected(42)
            assertEquals(42L, next.uiState.value.pendingSelectedExerciseId)
        }

    @Test
    fun olderSearchCannotOverwriteLatestQuery() =
        runTest {
            val oldSearch = CompletableDeferred<Unit>()
            val repository =
                catalog().apply {
                    beforeSearch = { keyword, _ ->
                        if (keyword == "벤치") withContext(NonCancellable) { oldSearch.await() }
                    }
                }
            val viewModel = ExerciseSearchViewModel(repository)
            advanceUntilIdle()
            viewModel.onKeywordChanged("벤치")
            runCurrent()
            viewModel.onKeywordChanged("스쿼트")
            runCurrent()
            assertEquals(
                listOf(43L),
                viewModel.uiState.value.exercises
                    .map { it.id },
            )
            oldSearch.complete(Unit)
            advanceUntilIdle()
            assertEquals("스쿼트", viewModel.uiState.value.keyword)
            assertEquals(
                listOf(43L),
                viewModel.uiState.value.exercises
                    .map { it.id },
            )
        }

    @Test
    fun ignoresOverlappingRefreshAndPropagatesCancellation() =
        runTest {
            val refresh = CompletableDeferred<Unit>()
            val repository = catalog().apply { beforeRefresh = { refresh.await() } }
            val viewModel = ExerciseSearchViewModel(repository)
            advanceUntilIdle()
            assertEquals(0, repository.refreshCount)
            viewModel.onRefresh()
            viewModel.onRefresh()
            runCurrent()
            assertEquals(1, repository.refreshCount)
            refresh.complete(Unit)
            advanceUntilIdle()
            repository.refreshError = CancellationException()
            viewModel.onRefresh()
            advanceUntilIdle()
            assertNull(viewModel.uiState.value.notice)
            assertFalse(viewModel.uiState.value.isRefreshing)

            val empty = FakeExerciseCatalogRepository(refreshError = networkFailure())
            val first = ExerciseSearchViewModel(empty)
            advanceUntilIdle()
            first.onKeywordChanged("벤치")
            advanceUntilIdle()
            assertEquals(1, empty.refreshCount)
            first.onRefresh()
            advanceUntilIdle()
            assertEquals(2, empty.refreshCount)
            assertEquals(CatalogNotice.FIRST_CONNECTION, first.uiState.value.notice)
        }

    @Test
    fun failedRefreshKeepsPendingSearchLoadingAndBlocksStaleSelection() =
        runTest {
            val refresh = CompletableDeferred<Unit>()
            val search = CompletableDeferred<Unit>()
            val repository =
                catalog().apply {
                    refreshError = networkFailure()
                    beforeRefresh = { refresh.await() }
                    beforeSearch = { keyword, _ -> if (keyword == "스쿼트") search.await() }
                }
            val viewModel = ExerciseSearchViewModel(repository)
            advanceUntilIdle()
            viewModel.onKeywordChanged("벤치")
            advanceUntilIdle()
            viewModel.onRefresh()
            runCurrent()
            viewModel.onKeywordChanged("스쿼트")
            runCurrent()
            assertTrue(viewModel.uiState.value.isLoading)

            refresh.complete(Unit)
            runCurrent()
            val whileSearching = viewModel.uiState.value
            viewModel.onExerciseSelected(42)
            val pendingSelection = viewModel.uiState.value.pendingSelectedExerciseId
            search.complete(Unit)
            advanceUntilIdle()

            assertFalse(whileSearching.isRefreshing)
            assertEquals(listOf(42L), whileSearching.exercises.map { it.id })
            assertEquals(CatalogNotice.CONNECTION, whileSearching.notice)
            assertTrue(whileSearching.isLoading)
            assertNull(pendingSelection)
            assertFalse(viewModel.uiState.value.isLoading)
            assertEquals(
                listOf(43L),
                viewModel.uiState.value.exercises
                    .map { it.id },
            )
            viewModel.onExerciseSelected(43)
            assertEquals(43L, viewModel.uiState.value.pendingSelectedExerciseId)
        }

    @Test
    fun successfulRefreshKeepsRequeryLoadingAndBlocksStaleSelection() =
        runTest {
            val refresh = CompletableDeferred<Unit>()
            val search = CompletableDeferred<Unit>()
            val repository =
                catalog().apply {
                    beforeRefresh = { refresh.await() }
                    beforeSearch = { keyword, _ -> if (keyword == "스쿼트") search.await() }
                }
            val viewModel = ExerciseSearchViewModel(repository)
            advanceUntilIdle()
            viewModel.onKeywordChanged("벤치")
            advanceUntilIdle()
            viewModel.onRefresh()
            runCurrent()
            viewModel.onKeywordChanged("스쿼트")
            runCurrent()
            assertTrue(viewModel.uiState.value.isLoading)

            refresh.complete(Unit)
            runCurrent()
            val whileSearching = viewModel.uiState.value
            viewModel.onExerciseSelected(42)
            val pendingSelection = viewModel.uiState.value.pendingSelectedExerciseId
            search.complete(Unit)
            advanceUntilIdle()

            assertFalse(whileSearching.isRefreshing)
            assertEquals(listOf(42L), whileSearching.exercises.map { it.id })
            assertNull(whileSearching.notice)
            assertTrue(whileSearching.isLoading)
            assertNull(pendingSelection)
            assertFalse(viewModel.uiState.value.isLoading)
            assertEquals(
                listOf(43L),
                viewModel.uiState.value.exercises
                    .map { it.id },
            )
            viewModel.onExerciseSelected(43)
            assertEquals(43L, viewModel.uiState.value.pendingSelectedExerciseId)
        }

    /** 플랜 S15P31E101-645 T1. 복수 선택은 고른 순서를 지키고, "N개 추가"로 한 번에 돌려준 뒤 소비하면 비운다 */
    @Test
    fun multiSelectTogglesInOrder() =
        runTest {
            val viewModel =
                multiSelectViewModel(androidx.lifecycle.SavedStateHandle(mapOf(ExerciseSearchNavigation.ARG_MULTI_SELECT to true)))
            advanceUntilIdle()
            viewModel.onExerciseToggled(42)
            viewModel.onExerciseToggled(43)
            viewModel.onExerciseToggled(42)
            viewModel.onExerciseToggled(42)
            viewModel.onExerciseToggled(999)
            assertEquals(listOf(43L, 42L), viewModel.uiState.value.selectedIds)
            assertNull(viewModel.uiState.value.pendingSelectedExerciseId)

            viewModel.onAddSelected()
            assertEquals(listOf(43L, 42L), viewModel.uiState.value.pendingSelectedExerciseIds)
            viewModel.onSelectedExercisesConsumed()
            assertNull(viewModel.uiState.value.pendingSelectedExerciseIds)
        }

    /** 플랜 S15P31E101-645 T2. 부위를 바꿔도 선택이 남고, 같은 SavedStateHandle로 다시 만들면 선택을 되살린다 */
    @Test
    fun multiSelectKeepsSelectionAcrossFilterAndRestores() =
        runTest {
            val handle = androidx.lifecycle.SavedStateHandle(mapOf(ExerciseSearchNavigation.ARG_MULTI_SELECT to true))
            val viewModel = multiSelectViewModel(handle)
            advanceUntilIdle()
            viewModel.onExerciseToggled(42)
            viewModel.onBodyPartSelected(BodyPart.LOWER_BODY)
            advanceUntilIdle()
            viewModel.onExerciseToggled(43)
            assertEquals(listOf(42L, 43L), viewModel.uiState.value.selectedIds)

            val restored = multiSelectViewModel(handle)
            advanceUntilIdle()
            assertTrue(restored.uiState.value.multiSelect)
            assertEquals(listOf(42L, 43L), restored.uiState.value.selectedIds)
        }

    /** 플랜 S15P31E101-645 T3. 고른 것이 없으면 돌려주지 않고, 단일 선택 화면은 줄 선택을 복수 선택으로 받지 않는다 */
    @Test
    fun addSelectedIgnoredWhenEmpty() =
        runTest {
            val viewModel =
                multiSelectViewModel(androidx.lifecycle.SavedStateHandle(mapOf(ExerciseSearchNavigation.ARG_MULTI_SELECT to true)))
            advanceUntilIdle()
            viewModel.onAddSelected()
            assertNull(viewModel.uiState.value.pendingSelectedExerciseIds)

            val single = ExerciseSearchViewModel(catalog())
            advanceUntilIdle()
            single.onExerciseToggled(42)
            single.onAddSelected()
            assertTrue(
                single.uiState.value.selectedIds
                    .isEmpty(),
            )
            assertNull(single.uiState.value.pendingSelectedExerciseIds)
        }

    /** W45 바꾸기 모드. 지금 종목은 고를 수 없고, 고른 뒤 "바꾸기"를 눌러야 단일 결과로 돌려준다 */
    @Test
    fun swapModePicksThenConfirms() =
        runTest {
            val viewModel =
                ExerciseSearchViewModel(
                    catalog(),
                    androidx.lifecycle.SavedStateHandle(
                        mapOf(
                            ExerciseSearchNavigation.ARG_CURRENT_EXERCISE_ID to 42L,
                            ExerciseSearchNavigation.ARG_ROUTINE_NAME to "전신 A",
                            ExerciseSearchNavigation.ARG_CURRENT_EXERCISE_NAME to "바벨 벤치프레스",
                        ),
                    ),
                )
            advanceUntilIdle()
            val state = viewModel.uiState.value
            assertTrue(state.swapMode)
            assertEquals("전신 A", state.routineName)

            viewModel.onSwapConfirmed()
            assertNull(viewModel.uiState.value.pendingSelectedExerciseId)
            viewModel.onSwapPicked(42)
            assertNull(viewModel.uiState.value.swapSelectedId)
            viewModel.onSwapPicked(44)
            viewModel.onSwapPicked(43)
            assertEquals(43L, viewModel.uiState.value.swapSelectedId)
            assertNull(viewModel.uiState.value.pendingSelectedExerciseId)

            viewModel.onSwapConfirmed()
            assertEquals(43L, viewModel.uiState.value.pendingSelectedExerciseId)
        }

    /** 바꾸기 인자가 없으면 지금처럼 단일 선택이다(기존 호출 호환) */
    @Test
    fun withoutSwapArgsIsNotSwapMode() =
        runTest {
            val viewModel = ExerciseSearchViewModel(catalog())
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.swapMode)
            viewModel.onSwapPicked(43)
            assertNull(viewModel.uiState.value.swapSelectedId)
        }

    private fun multiSelectViewModel(handle: androidx.lifecycle.SavedStateHandle) = ExerciseSearchViewModel(catalog(), handle)

    private fun catalog() = FakeExerciseCatalogRepository(exercises = listOf(bench, shoulder, squat))

    private fun networkFailure() = ApiException(status = null, code = ApiException.NETWORK)

    private fun exercise(
        id: Long,
        nameKo: String,
        nameEn: String,
        bodyPart: BodyPart,
    ) = Exercise(id, nameKo, nameEn, bodyPart, Equipment.BARBELL, RecordType.WEIGHT_REPS, WeightType.EXTERNAL)
}
