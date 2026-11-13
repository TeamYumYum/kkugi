package com.nyamnyam.feature.workout.ui.workouthome

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.workout.data.FakeExerciseCatalogRepository
import com.nyamnyam.feature.workout.data.FakeRoutineRepository
import com.nyamnyam.feature.workout.data.FakeWeeklyWorkoutRepository
import com.nyamnyam.feature.workout.data.FakeWorkoutScheduleRepository
import com.nyamnyam.feature.workout.data.FakeWorkoutSessionRepository
import com.nyamnyam.feature.workout.data.model.WorkoutSchedule
import com.nyamnyam.feature.workout.data.model.WorkoutStreak
import com.nyamnyam.feature.workout.ui.routinelist.GoalSaveError
import com.nyamnyam.feature.workout.ui.routinerecommend.RoutineRecommendResult
import com.nyamnyam.feature.workout.ui.workoutstart.PendingStart
import com.nyamnyam.feature.workout.ui.workoutstart.RoutineChoice
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant

/**
 * ViewModel 단위 테스트는 Hilt 없이 생성자로 만든다(ADR-06). 오늘은 [WEDNESDAY_CLOCK]으로 고정한다.
 * 플랜 S15P31E101-641 T8~T13과 기존 진입 갱신(D31·D32)을 다룬다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class WorkoutHomeViewModelTest {
    private val catalog = FakeExerciseCatalogRepository()
    private val routines = FakeRoutineRepository()
    private val sessions = FakeWorkoutSessionRepository()
    private val schedules = FakeWorkoutScheduleRepository()
    private val weekly = FakeWeeklyWorkoutRepository()

    @Before
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = WorkoutHomeViewModel(catalog, routines, sessions, schedules, weekly, WEDNESDAY_CLOCK)

    @Test
    fun entryRefreshesCatalogOnceAndIgnoresFailure() =
        runTest {
            // D31: 운동 탭 진입 때 카탈로그를 한 번 조용히 갱신한다. 오프라인이거나 저장에 실패해도 화면은 그대로다
            val failures = listOf(ApiException(status = null, code = ApiException.NETWORK), IllegalStateException("저장 공간 부족"))
            for (failure in failures) {
                val catalog = FakeExerciseCatalogRepository(refreshError = failure)
                val viewModel = WorkoutHomeViewModel(catalog, routines, sessions, schedules, weekly, WEDNESDAY_CLOCK)
                advanceUntilIdle()

                assertEquals(1, catalog.refreshCount)
                assertFalse(viewModel.uiState.value.loadFailed)
            }
        }

    @Test
    fun resumeRefreshesRoutinesAndSchedulesAndIgnoresFailure() =
        runTest {
            // D32: 화면이 보일 때 루틴·일정 사본을 조용히 갱신하고 다시 읽는다. 실패해도 기존 사본을 그대로 보인다
            routines.routines += routine(1, "푸시 데이", 5)
            routines.refreshError = ApiException(status = null, code = ApiException.NETWORK)
            schedules.refreshError = IllegalStateException("저장 공간 부족")
            val viewModel = viewModel()

            viewModel.onResume()
            advanceUntilIdle()

            assertEquals(1, routines.refreshCount)
            assertEquals(1, schedules.refreshCount)
            assertFalse(viewModel.uiState.value.isFirstRun)
            assertFalse(viewModel.uiState.value.isLoading)
        }

    @Test
    fun readsCurrentKstWeek() =
        runTest {
            routines.routines += listOf(routine(1, "푸시 데이", 5), routine(2, "풀 데이", 4))
            schedules.schedules +=
                listOf(
                    WorkoutSchedule(1, 2, MONDAY.minusDays(1), false),
                    WorkoutSchedule(2, 2, MONDAY, false),
                    WorkoutSchedule(3, 1, WEDNESDAY, false),
                    WorkoutSchedule(4, 2, SUNDAY, false),
                    WorkoutSchedule(5, 2, SUNDAY.plusDays(1), false),
                )
            val viewModel = viewModel()

            viewModel.onResume()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(TodayTile.Scheduled(3, 1, "푸시 데이", 5, 25), state.today)
            // 지난 날짜(월요일)의 일정은 운동 탭에 보이지 않는다(시안 W1′-2). 오늘 일정을 더해 이번 주 남은 일정은 2개다
            assertEquals(listOf(4L), state.weekTiles.map { it.scheduleId })
            assertEquals(2, state.weekRoutineCount)
            assertEquals(NextSchedule(SUNDAY, "풀 데이"), state.nextSchedule)
            assertFalse(state.isFirstRun)
        }

    @Test
    fun noRoutinesShowsFirstRun() =
        runTest {
            val viewModel = viewModel()
            assertTrue(viewModel.uiState.value.isLoading)

            viewModel.onResume()
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.isFirstRun)
            assertFalse(viewModel.uiState.value.isLoading)

            // 루틴이 없어도 진행 중 세션이 있으면 W1에서 이어 하기를 보인다(D19·D21)
            sessions.active = session("active", exercises = 2, done = 0, routineName = null)
            viewModel.onResume()
            advanceUntilIdle()

            assertFalse(viewModel.uiState.value.isFirstRun)
            assertEquals(
                TodayTile.Active("active", null, 0, 2, startedAt = Instant.EPOCH, completedSets = 0),
                viewModel.uiState.value.today,
            )
        }

    @Test
    fun goalFailureFallsBackToLastAndMarksOffline() =
        runTest {
            val network = ApiException(status = null, code = ApiException.NETWORK)
            weekly.goal = { throw network }
            weekly.streak = { throw network }
            weekly.last = FakeWeeklyWorkoutRepository.configured(thisWeek = 3, nextWeek = 3, counted = 2)
            weekly.lastStreakValue = WorkoutStreak(4, null)
            val viewModel = viewModel()

            viewModel.onResume()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(WeeklyCard.Progress(2, 3), state.weekly)
            assertEquals(4, state.streakWeeks)
            assertTrue(state.isOffline)

            // 다시 연결되면 배너를 내리고 서버 값을 쓴다. 스트릭 0은 숨긴다
            weekly.goal = { FakeWeeklyWorkoutRepository.configured(thisWeek = 3, nextWeek = 3, counted = 3) }
            weekly.streak = { WorkoutStreak(0, null) }
            viewModel.onResume()
            advanceUntilIdle()

            assertFalse(viewModel.uiState.value.isOffline)
            assertEquals(WeeklyCard.Progress(3, 3), viewModel.uiState.value.weekly)
            assertNull(viewModel.uiState.value.streakWeeks)
        }

    @Test
    fun goalChipSavesGoal() =
        runTest {
            val viewModel = viewModel()
            viewModel.onResume()
            advanceUntilIdle()
            assertEquals(WeeklyCard.Unset, viewModel.uiState.value.weekly)

            // 처음 정한 주는 서버가 이번 주를 1회로, 고른 값을 다음 주로 준다(리뷰 F2)
            weekly.put = { FakeWeeklyWorkoutRepository.configured(thisWeek = 1, nextWeek = it, firstWeek = true) }
            viewModel.onGoalSelected(4)
            advanceUntilIdle()

            assertEquals(listOf(4), weekly.putCounts)
            assertEquals(WeeklyCard.Progress(0, 1), viewModel.uiState.value.weekly)
            assertEquals(
                4,
                viewModel.uiState.value.goal
                    ?.nextWeek
                    ?.targetCount,
            )
            assertFalse(viewModel.uiState.value.goalSaving)

            // 저장이 연결 실패면 오류를 보이고 목표는 그대로다
            weekly.put = { throw ApiException(status = null, code = ApiException.NETWORK) }
            viewModel.onGoalSelected(5)
            advanceUntilIdle()

            assertEquals(GoalSaveError.CONNECTION, viewModel.uiState.value.goalError)
            assertEquals(WeeklyCard.Progress(0, 1), viewModel.uiState.value.weekly)
        }

    @Test
    fun goalSheetSavesOtherCount() =
        runTest {
            // 리뷰 F1: "다른 횟수"는 1~7회 시트를 연다. 첫 설정이면 변경 시트가 아니다
            val viewModel = viewModel()
            viewModel.onResume()
            advanceUntilIdle()

            viewModel.onOpenGoalSheet()
            assertEquals(
                false,
                viewModel.uiState.value.goalSheet
                    ?.isChange,
            )
            viewModel.onGoalSheetSelected(7)
            viewModel.onGoalSheetSave()
            advanceUntilIdle()

            assertEquals(listOf(7), weekly.putCounts)
            assertNull(viewModel.uiState.value.goalSheet)
            assertEquals(WeeklyCard.Progress(0, 7), viewModel.uiState.value.weekly)

            // 저장이 실패하면 시트를 열어 둔 채 오류를 보인다
            weekly.put = { throw ApiException(status = null, code = ApiException.NETWORK) }
            viewModel.onOpenGoalSheet()
            assertEquals(
                true,
                viewModel.uiState.value.goalSheet
                    ?.isChange,
            )
            viewModel.onGoalSheetSelected(1)
            viewModel.onGoalSheetSave()
            advanceUntilIdle()

            assertEquals(
                GoalSaveError.CONNECTION,
                viewModel.uiState.value.goalSheet
                    ?.error,
            )
            assertFalse(
                viewModel.uiState.value.goalSheet
                    ?.isSaving ?: true,
            )
        }

    @Test
    fun staleGoalFetchDoesNotOverwriteSavedGoal() =
        runTest {
            // 리뷰 F3: 저장 전에 보낸 목표 조회가 저장 응답보다 늦게 와도 저장한 목표를 덮지 않는다
            val gate = CompletableDeferred<Unit>()
            weekly.goal = {
                gate.await()
                FakeWeeklyWorkoutRepository.UNSET
            }
            val viewModel = viewModel()
            viewModel.onResume()
            advanceUntilIdle()

            viewModel.onGoalSelected(4)
            advanceUntilIdle()
            assertEquals(WeeklyCard.Progress(0, 4), viewModel.uiState.value.weekly)

            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(WeeklyCard.Progress(0, 4), viewModel.uiState.value.weekly)
        }

    @Test
    fun emptyCacheStaysLoadingUntilFirstRefresh() =
        runTest {
            // 리뷰 F4: 사본이 비었으면 첫 갱신 시도가 끝날 때까지 W14를 보이지 않는다
            val gate = CompletableDeferred<Unit>()
            routines.beforeRefresh = { gate.await() }
            routines.refreshedRoutines = listOf(routine(1, "푸시 데이", 5))
            val viewModel = viewModel()

            viewModel.onResume()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.isLoading)

            gate.complete(Unit)
            advanceUntilIdle()

            assertFalse(viewModel.uiState.value.isLoading)
            assertFalse(viewModel.uiState.value.isFirstRun)
        }

    @Test
    fun emptyCacheShowsFirstRunAfterFailedRefresh() =
        runTest {
            // 오프라인이면 갱신이 실패한 뒤에 W14를 보인다
            routines.refreshError = ApiException(status = null, code = ApiException.NETWORK)
            val viewModel = viewModel()

            viewModel.onResume()
            advanceUntilIdle()

            assertFalse(viewModel.uiState.value.isLoading)
            assertTrue(viewModel.uiState.value.isFirstRun)
        }

    @Test
    fun recommendResultShowsSavedNotice() =
        runTest {
            // 리뷰 F6: 추천 화면에서 저장하고 돌아오면 안내를 띄우고, 다음 화면 표시 때 내린다
            val viewModel = viewModel()
            viewModel.onResume()
            viewModel.onRecommendResult(RoutineRecommendResult.SAVED)
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.recommendSaved)

            viewModel.onResume()
            viewModel.onRecommendResult(RoutineRecommendResult.UNKNOWN)
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.recommendSaved)
        }

    /** 가져온 개수가 오면 저장됐는지 모르는(UNKNOWN) 결과여도 "루틴 N개를 가져왔어요"를 띄운다 */
    @Test
    fun recommendResultCarriesImportedCount() =
        runTest {
            val viewModel = viewModel()
            viewModel.onResume()

            viewModel.onRecommendResult(RoutineRecommendResult.UNKNOWN, importedCount = 2)
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.recommendSaved)
            assertEquals(2, viewModel.uiState.value.recommendImported)
        }

    @Test
    fun recommendNeedsGoal() =
        runTest {
            val viewModel = viewModel()
            viewModel.onResume()
            advanceUntilIdle()

            viewModel.onRecommend()
            assertTrue(viewModel.uiState.value.goalNeeded)
            assertNull(viewModel.uiState.value.openRecommend)

            // 이번 주는 첫 주라 1회이고 고른 값은 다음 주 4회다. 추천은 다음 주 값으로 연다(S15P31E101-490 결정 1)
            weekly.goal = { FakeWeeklyWorkoutRepository.configured(thisWeek = 1, nextWeek = 4, firstWeek = true) }
            viewModel.onResume()
            advanceUntilIdle()
            viewModel.onRecommend()

            assertEquals(4, viewModel.uiState.value.openRecommend)
            assertFalse(viewModel.uiState.value.goalNeeded)
            viewModel.onRecommendOpened()
            assertNull(viewModel.uiState.value.openRecommend)
        }

    @Test
    fun localReadFailureShowsErrorAndRetry() =
        runTest {
            routines.routines += routine(1, "푸시 데이", 5)
            routines.readError = IllegalStateException("읽기 실패")
            val viewModel = viewModel()

            viewModel.onResume()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.loadFailed)

            routines.readError = null
            viewModel.onRetry()
            advanceUntilIdle()

            assertFalse(viewModel.uiState.value.loadFailed)
            assertFalse(viewModel.uiState.value.isFirstRun)

            // 한 번 읽은 뒤의 읽기 실패는 마지막 사본을 그대로 보인다
            val before = viewModel.uiState.value
            routines.readError = IllegalStateException("읽기 실패")
            viewModel.onResume()
            advanceUntilIdle()

            assertFalse(viewModel.uiState.value.loadFailed)
            assertEquals(before.today, viewModel.uiState.value.today)
            assertEquals(before.isFirstRun, viewModel.uiState.value.isFirstRun)
        }

    /** W29: 마지막 세트에서 3시간이 지난 진행 중 운동은 운동 탭이 보일 때 한 번만 알린다 */
    @Test
    fun unfinishedWorkoutPromptsOnce() =
        runTest {
            routines.routines += routine(1, "푸시 데이", 5)
            // fixture의 세트 완료 시각은 1970년이라 오래 둔 운동이다
            sessions.active = session("old", exercises = 5, done = 2)
            val viewModel = viewModel()

            viewModel.onResume()
            advanceUntilIdle()
            val prompt = viewModel.uiState.value.unfinished
            assertEquals("old", prompt?.clientId)
            assertEquals(2, prompt?.completedSets)
            assertEquals(Instant.EPOCH, prompt?.lastSetAt)

            viewModel.onUnfinishedDismissed()
            viewModel.onResume()
            advanceUntilIdle()
            assertNull(viewModel.uiState.value.unfinished)
        }

    /** 마지막 세트가 방금이면 W29를 띄우지 않는다 */
    @Test
    fun recentWorkoutDoesNotPrompt() =
        runTest {
            val now = WEDNESDAY_CLOCK.instant()
            assertNull(session("a", exercises = 2, done = 1).copy(startedAt = now).withSetsAt(now).unfinishedPrompt(now.plusSeconds(3600)))
            assertEquals(
                "a",
                session("a", exercises = 2, done = 1).withSetsAt(now).unfinishedPrompt(now.plus(UNFINISHED_AFTER))?.clientId,
            )
        }

    /** W27 뒤 운동 탭으로 돌아왔을 때 진행 중 운동이 없으면 고른 새 운동을 열고, 남아 있으면 버린다 */
    @Test
    fun pendingStartOpensOnlyWithoutActive() =
        runTest {
            routines.routines += routine(1, "푸시 데이", 5)
            sessions.active = session("a", exercises = 1, done = 0)
            val viewModel = viewModel()

            viewModel.onResume(PendingStart.Routine(2))
            advanceUntilIdle()
            assertNull(viewModel.uiState.value.startPending)

            sessions.active = null
            viewModel.onResume(PendingStart.Schedule(7))
            advanceUntilIdle()
            assertEquals(PendingStart.Schedule(7), viewModel.uiState.value.startPending)

            viewModel.onPendingStartOpened()
            assertNull(viewModel.uiState.value.startPending)
        }

    /** W1′-1: 오늘 일정이 없으면 저장한 루틴과 오늘 뒤의 첫 예정 일정을 보인다. 다음 일정의 루틴이 맨 앞이다 */
    @Test
    fun freeDayListsRoutinesAndNextSchedule() =
        runTest {
            routines.routines += listOf(routine(1, "푸시 데이", 5), routine(2, "풀 데이", 4))
            schedules.schedules += WorkoutSchedule(9, 2, WEDNESDAY.plusDays(9), false)
            val viewModel = viewModel()

            viewModel.onResume()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(TodayTile.Free, state.today)
            assertEquals(WEDNESDAY, state.date)
            assertEquals(listOf(RoutineChoice(2, "풀 데이", 4, 12), RoutineChoice(1, "푸시 데이", 5, 15)), state.routines)
            assertEquals(NextSchedule(WEDNESDAY.plusDays(9), "풀 데이"), state.nextSchedule)
        }
}
