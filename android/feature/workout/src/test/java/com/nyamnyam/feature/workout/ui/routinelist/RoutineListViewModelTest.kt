package com.nyamnyam.feature.workout.ui.routinelist

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.workout.data.DefaultWeeklyWorkoutRepository
import com.nyamnyam.feature.workout.data.FakeRoutineRepository
import com.nyamnyam.feature.workout.data.FakeWeeklyCoachingService
import com.nyamnyam.feature.workout.data.FakeWeeklyGrowthService
import com.nyamnyam.feature.workout.data.FakeWeeklyWorkoutRepository
import com.nyamnyam.feature.workout.data.FakeWorkoutScheduleRepository
import com.nyamnyam.feature.workout.data.FakeWorkoutSessionRepository
import com.nyamnyam.feature.workout.data.RoutineRepository
import com.nyamnyam.feature.workout.data.WeeklyWorkoutRepository
import com.nyamnyam.feature.workout.data.WorkoutScheduleRepository
import com.nyamnyam.feature.workout.data.WorkoutSessionRepository
import com.nyamnyam.feature.workout.data.model.Routine
import com.nyamnyam.feature.workout.data.model.SessionSource
import com.nyamnyam.feature.workout.data.model.WorkoutSchedule
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import com.nyamnyam.feature.workout.ui.routinerecommend.RoutineRecommendResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** 플랜 S15P31E101-114의 T13-T15. 목록은 사본을 먼저 보이고 수동 새로고침만 서버를 부른다 */
@OptIn(ExperimentalCoroutinesApi::class)
class RoutineListViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun listEntryShowsCopyWithoutAutoRefresh() =
        runTest {
            val repository = FakeRoutineRepository(routines = mutableListOf(routine(5), routine(3)))
            val gate = CompletableDeferred<Unit>()
            repository.beforeRefresh = { gate.await() }

            val viewModel = listViewModel(repository, FakeWeeklyWorkoutRepository())
            advanceUntilIdle()

            assertEquals(
                listOf(3L, 5L),
                viewModel.uiState.value.routines
                    .map { it.id },
            )
            assertFalse(viewModel.uiState.value.isLoading)
            assertEquals(0, repository.refreshCount)
        }

    @Test
    fun manualRefreshFailureKeepsListAndShowsNotice() =
        runTest {
            val cases =
                listOf(
                    ApiException(status = null, code = ApiException.NETWORK) to RoutineListNotice.CONNECTION,
                    ApiException(status = 500, code = ApiException.UNKNOWN) to RoutineListNotice.REFRESH_FAILED,
                    IllegalStateException("저장 실패") to RoutineListNotice.REFRESH_FAILED,
                )
            for ((failure, expected) in cases) {
                val repository = FakeRoutineRepository(routines = mutableListOf(routine(3)), refreshError = failure)
                val gate = CompletableDeferred<Unit>()
                repository.beforeRefresh = { gate.await() }
                val viewModel = listViewModel(repository, FakeWeeklyWorkoutRepository())
                advanceUntilIdle()

                viewModel.onRefresh()
                viewModel.onRefresh()
                runCurrent()
                assertTrue(viewModel.uiState.value.isRefreshing)
                gate.complete(Unit)
                advanceUntilIdle()

                assertEquals(expected.name, 1, repository.refreshCount)
                assertEquals(expected, viewModel.uiState.value.notice)
                assertEquals(
                    listOf(3L),
                    viewModel.uiState.value.routines
                        .map { it.id },
                )
                assertFalse(viewModel.uiState.value.isRefreshing)
            }
        }

    @Test
    fun manualRefreshSuccessReplacesList() =
        runTest {
            val repository = FakeRoutineRepository(routines = mutableListOf(routine(3)))
            repository.refreshedRoutines = listOf(routine(8), routine(5))
            val viewModel = listViewModel(repository, FakeWeeklyWorkoutRepository())
            advanceUntilIdle()

            viewModel.onRefresh()
            advanceUntilIdle()

            assertEquals(
                listOf(5L, 8L),
                viewModel.uiState.value.routines
                    .map { it.id },
            )
            assertNull(viewModel.uiState.value.notice)
            assertEquals(1, repository.refreshCount)
        }

    @Test
    fun resumeReloadsCopyAfterEditing() =
        runTest {
            val repository = FakeRoutineRepository(routines = mutableListOf(routine(3)))
            val viewModel = listViewModel(repository, FakeWeeklyWorkoutRepository())
            advanceUntilIdle()
            repository.routines += routine(4)

            viewModel.onResume()
            advanceUntilIdle()

            assertEquals(
                listOf(3L, 4L),
                viewModel.uiState.value.routines
                    .map { it.id },
            )
            assertEquals(0, repository.refreshCount)
        }

    /** 리뷰 E: 편집 화면이 계약 404로 돌아오면 목록이 "이미 삭제된 루틴" 안내를 보인다 */
    @Test
    fun goneNoticeShowsAfterEditorLeft() =
        runTest {
            val viewModel = listViewModel(FakeRoutineRepository(routines = mutableListOf(routine(3))), FakeWeeklyWorkoutRepository())
            advanceUntilIdle()

            viewModel.onRoutineGone()
            advanceUntilIdle()

            assertEquals(RoutineListNotice.GONE, viewModel.uiState.value.notice)
            assertEquals(
                listOf(3L),
                viewModel.uiState.value.routines
                    .map { it.id },
            )
            viewModel.onNoticeDismissed()
            assertNull(viewModel.uiState.value.notice)
        }

    /** S15P31E101-358 T4: 목표를 정한 적이 없으면 카드가 설정 안내다. 목록 진입만으로 시트를 열지 않는다(Q3) */
    @Test
    fun goalNotConfiguredShowsGuide() =
        runTest {
            val viewModel = goalViewModel(FakeWeeklyWorkoutRepository())

            viewModel.onResume()
            advanceUntilIdle()

            assertEquals(GoalCard.Loaded(FakeWeeklyWorkoutRepository.UNSET), viewModel.uiState.value.goal)
            assertNull(viewModel.uiState.value.goalSheet)
        }

    /** T5: 새 루틴을 저장하고 돌아오면 목표가 없을 때만 시트를 연다 */
    @Test
    fun createdRoutineOpensGoalSheetWhenNotConfigured() =
        runTest {
            val unset = goalViewModel(FakeWeeklyWorkoutRepository())
            unset.onRoutineCreated()
            advanceUntilIdle()
            assertEquals(GoalSheet(isChange = false), unset.uiState.value.goalSheet)

            val set = goalViewModel(FakeWeeklyWorkoutRepository(goal = { FakeWeeklyWorkoutRepository.configured(3, 3) }))
            set.onRoutineCreated()
            advanceUntilIdle()
            assertNull(set.uiState.value.goalSheet)
        }

    /** T6 */
    @Test
    fun saveGoalSuccessClosesSheet() =
        runTest {
            val saved = FakeWeeklyWorkoutRepository.configured(1, 3, firstWeek = true)
            val weekly = FakeWeeklyWorkoutRepository(put = { saved })
            val viewModel = goalViewModel(weekly)
            viewModel.onResume()
            advanceUntilIdle()

            viewModel.onOpenGoalSheet()
            viewModel.onGoalSave() // 고르기 전에는 저장하지 않는다(자동 기본값 없음)
            viewModel.onGoalSelected(3)
            viewModel.onGoalSave()
            advanceUntilIdle()

            assertEquals(listOf(3), weekly.putCounts)
            assertNull(viewModel.uiState.value.goalSheet)
            assertEquals(GoalCard.Loaded(saved), viewModel.uiState.value.goal)
        }

    /** T7·T8: 실패하면 시트를 닫지 않고 고른 값을 남긴다 */
    @Test
    fun saveGoalFailureKeepsSheetWithReason() =
        runTest {
            val cases =
                listOf(
                    ApiException(status = null, code = ApiException.NETWORK) to GoalSaveError.CONNECTION,
                    ApiException(status = 400, code = "WEEKLY_WORKOUT_GOAL_OUT_OF_RANGE") to GoalSaveError.OUT_OF_RANGE,
                    ApiException(status = 400, code = "INVALID_INPUT") to GoalSaveError.OUT_OF_RANGE,
                    ApiException(status = 401, code = "UNAUTHORIZED") to GoalSaveError.FAILED,
                )
            for ((failure, expected) in cases) {
                val viewModel = goalViewModel(FakeWeeklyWorkoutRepository(put = { throw failure }))
                viewModel.onResume()
                advanceUntilIdle()

                viewModel.onOpenGoalSheet()
                viewModel.onGoalSelected(3)
                viewModel.onGoalSave()
                advanceUntilIdle()

                assertEquals(GoalSheet(isChange = false, selected = 3, error = expected), viewModel.uiState.value.goalSheet)
                assertEquals(GoalCard.Loaded(FakeWeeklyWorkoutRepository.UNSET), viewModel.uiState.value.goal)
            }
        }

    /** T9: 첫 주는 이번 주 1회와 다음 주 목표를 서버 값 그대로 둔다. 바꾸기 시트는 다음 주 목표가 골라져 있다(W02·W03) */
    @Test
    fun progressFirstWeek() =
        runTest {
            val goal = FakeWeeklyWorkoutRepository.configured(1, 4, counted = 0, firstWeek = true)
            val viewModel = goalViewModel(FakeWeeklyWorkoutRepository(goal = { goal }))

            viewModel.onResume()
            advanceUntilIdle()
            viewModel.onOpenGoalSheet()

            assertEquals(GoalCard.Loaded(goal), viewModel.uiState.value.goal)
            assertEquals(GoalSheet(isChange = true, selected = 4, thisWeekTarget = 1), viewModel.uiState.value.goalSheet)
        }

    /** T10·T11: 달성과 횟수를 세지 못한 상태도 서버 값 그대로 카드에 실린다 */
    @Test
    fun progressAchievedAndUnknown() =
        runTest {
            listOf(
                FakeWeeklyWorkoutRepository.configured(3, 3, counted = 3, achieved = true),
                FakeWeeklyWorkoutRepository.configured(3, 3, counted = null),
            ).forEach { goal ->
                val viewModel = goalViewModel(FakeWeeklyWorkoutRepository(goal = { goal }))
                viewModel.onResume()
                advanceUntilIdle()
                assertEquals(GoalCard.Loaded(goal), viewModel.uiState.value.goal)
            }
        }

    /** T12 */
    @Test
    fun goalLoadFailureShowsRetry() =
        runTest {
            var fail = true
            val weekly =
                FakeWeeklyWorkoutRepository(goal = {
                    if (fail) throw ApiException(status = null, code = ApiException.NETWORK)
                    FakeWeeklyWorkoutRepository.configured(3, 3)
                })
            val viewModel = goalViewModel(weekly)
            viewModel.onResume()
            advanceUntilIdle()
            assertEquals(GoalCard.Failed, viewModel.uiState.value.goal)
            assertEquals(
                listOf(3L),
                viewModel.uiState.value.routines
                    .map { it.id },
            )

            fail = false
            viewModel.onRetryGoal()
            advanceUntilIdle()
            assertEquals(GoalCard.Loaded(FakeWeeklyWorkoutRepository.configured(3, 3)), viewModel.uiState.value.goal)
            assertEquals(2, weekly.getGoalCount)
        }

    /** 리뷰 F5: 첫 루틴이 아니면(두 번째 루틴, 기능 이전에 루틴이 있던 회원의 추가) 목표가 없어도 시트를 자동으로 열지 않는다 */
    @Test
    fun createdRoutineOpensSheetOnlyForFirstRoutine() =
        runTest {
            val viewModel =
                listViewModel(FakeRoutineRepository(routines = mutableListOf(routine(3), routine(4))), FakeWeeklyWorkoutRepository())

            viewModel.onRoutineCreated()
            advanceUntilIdle()

            assertNull(viewModel.uiState.value.goalSheet)
            assertEquals(GoalCard.Loaded(FakeWeeklyWorkoutRepository.UNSET), viewModel.uiState.value.goal)
        }

    /** 리뷰 F2: 저장 중에는 닫기 요청을 받지 않고, 저장이 실패하면 열린 시트에 고른 값과 이유가 남는다 */
    @Test
    fun dismissWhileSavingIsIgnoredAndFailureStaysOnSheet() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val weekly =
                FakeWeeklyWorkoutRepository(put = {
                    gate.await()
                    throw ApiException(status = null, code = ApiException.NETWORK)
                })
            val viewModel = goalViewModel(weekly)
            viewModel.onResume()
            advanceUntilIdle()
            viewModel.onOpenGoalSheet()
            viewModel.onGoalSelected(3)

            viewModel.onGoalSave()
            runCurrent()
            assertEquals(
                true,
                viewModel.uiState.value.goalSheet
                    ?.isSaving,
            )
            viewModel.onGoalSheetDismissed()
            assertEquals(
                true,
                viewModel.uiState.value.goalSheet
                    ?.isSaving,
            )

            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(GoalSheet(isChange = false, selected = 3, error = GoalSaveError.CONNECTION), viewModel.uiState.value.goalSheet)
        }

    /** 리뷰 F3: 복귀 때 시작한 조회가 저장보다 늦게 끝나도 카드와 다음 시트의 기본 선택은 저장한 값이다 */
    @Test
    fun staleGoalReadAfterSaveKeepsSavedGoal() =
        runTest {
            val coaching = FakeWeeklyCoachingService()
            val repository = DefaultWeeklyWorkoutRepository(coaching, FakeWeeklyGrowthService()) { 1L }
            coaching.get = { FakeWeeklyCoachingService.goalResponse(FakeWeeklyCoachingService.goalJson(3, 3)) }
            val viewModel = listViewModel(FakeRoutineRepository(routines = mutableListOf(routine(3))), repository)
            viewModel.onResume()
            advanceUntilIdle()

            val gate = CompletableDeferred<Unit>()
            coaching.get = {
                gate.await()
                FakeWeeklyCoachingService.goalResponse(FakeWeeklyCoachingService.goalJson(3, 3))
            }
            coaching.put = { FakeWeeklyCoachingService.goalResponse(FakeWeeklyCoachingService.goalJson(3, 5)) }
            viewModel.onResume()
            runCurrent()
            viewModel.onOpenGoalSheet()
            viewModel.onGoalSelected(5)
            viewModel.onGoalSave()
            advanceUntilIdle()
            gate.complete(Unit)
            advanceUntilIdle()

            val card = viewModel.uiState.value.goal as GoalCard.Loaded
            assertEquals(5, card.goal.nextWeek?.targetCount)
            viewModel.onOpenGoalSheet()
            assertEquals(
                5,
                viewModel.uiState.value.goalSheet
                    ?.selected,
            )
        }

    /** 리뷰 F6: 내 루틴 진입이 실제 조회 경로(growth/me)로 스트릭을 받아 둔다. 완료 화면 쪽은 WorkoutFinishViewModelTest가 본다 */
    @Test
    fun routineListPrefetchesStreakForFinishScreen() =
        runTest {
            val growth = FakeWeeklyGrowthService(weeks = 2)
            val repository = DefaultWeeklyWorkoutRepository(FakeWeeklyCoachingService(), growth) { 1L }
            val viewModel = listViewModel(FakeRoutineRepository(routines = mutableListOf(routine(3))), repository)

            viewModel.onResume()
            advanceUntilIdle()

            assertEquals(1, growth.calls)
            assertEquals(2, repository.lastStreak()?.currentWeeks)
        }

    /** 플랜 S15P31E101-490 T16. 처음 정한 목표를 저장하면 추천 안내 시트를 띄우고, 바꾼 목표면 띄우지 않는다 */
    @Test
    fun firstGoalSaveOpensRecommendPrompt() =
        runTest {
            val first =
                goalViewModel(FakeWeeklyWorkoutRepository(put = { FakeWeeklyWorkoutRepository.configured(1, it, firstWeek = true) }))
            first.onResume()
            advanceUntilIdle()
            first.onOpenGoalSheet()
            first.onGoalSelected(4)
            first.onGoalSave()
            advanceUntilIdle()
            assertEquals(4, first.uiState.value.recommendPrompt)
            assertNull(first.uiState.value.openRecommend)

            first.onRecommendPromptAccepted()
            assertNull(first.uiState.value.recommendPrompt)
            assertEquals(4, first.uiState.value.openRecommend)
            first.onRecommendOpened()
            assertNull(first.uiState.value.openRecommend)

            val change = goalViewModel(FakeWeeklyWorkoutRepository(goal = { FakeWeeklyWorkoutRepository.configured(3, 3) }))
            change.onResume()
            advanceUntilIdle()
            change.onOpenGoalSheet()
            change.onGoalSelected(5)
            change.onGoalSave()
            advanceUntilIdle()
            assertNull(change.uiState.value.recommendPrompt)
            assertNull(change.uiState.value.openRecommend)
        }

    /** T17. 목표가 있으면 다음 주 횟수로 추천에 간다. 없으면 목표 시트를 열고 저장하면 안내 없이 바로 간다 */
    @Test
    fun recommendLinkUsesGoalOrAsksFirst() =
        runTest {
            val withGoal =
                goalViewModel(FakeWeeklyWorkoutRepository(goal = { FakeWeeklyWorkoutRepository.configured(1, 4, firstWeek = true) }))
            withGoal.onOpenRecommend()
            assertNull(withGoal.uiState.value.openRecommend)
            withGoal.onResume()
            advanceUntilIdle()
            withGoal.onOpenRecommend()
            assertEquals(4, withGoal.uiState.value.openRecommend)

            val unset =
                goalViewModel(FakeWeeklyWorkoutRepository(put = { FakeWeeklyWorkoutRepository.configured(1, it, firstWeek = true) }))
            unset.onResume()
            advanceUntilIdle()
            unset.onOpenRecommend()
            assertNull(unset.uiState.value.openRecommend)
            assertFalse(
                unset.uiState.value.goalSheet!!
                    .isChange,
            )
            unset.onGoalSelected(3)
            unset.onGoalSave()
            advanceUntilIdle()
            assertEquals(3, unset.uiState.value.openRecommend)
            assertNull(unset.uiState.value.recommendPrompt)
        }

    /** T18. 저장하고 돌아오면 안내하고, 저장됐는지 모르면 서버 목록을 새로 받는다 */
    @Test
    fun recommendResultConsumed() =
        runTest {
            val repository = FakeRoutineRepository(routines = mutableListOf(routine(3)))
            val vm = listViewModel(repository, FakeWeeklyWorkoutRepository())
            advanceUntilIdle()
            repository.routines += routine(21)

            vm.onRecommendResult(RoutineRecommendResult.SAVED)
            advanceUntilIdle()
            assertEquals(RoutineListNotice.RECOMMEND_SAVED, vm.uiState.value.notice)
            assertEquals(
                listOf(3L, 21L),
                vm.uiState.value.routines
                    .map { it.id },
            )
            assertEquals(0, repository.refreshCount)

            vm.onRecommendResult(RoutineRecommendResult.UNKNOWN)
            advanceUntilIdle()
            assertEquals(1, repository.refreshCount)
        }

    /** 서버 저장은 확인했지만 사본을 못 고쳤으면(UNKNOWN과 개수) 목록을 새로 받으면서 가져온 개수를 알린다. 새로고침이 안내를 지우지 않는다 */
    @Test
    fun unknownResultWithCountKeepsImportedNotice() =
        runTest {
            val repository = FakeRoutineRepository(routines = mutableListOf(routine(3)))
            val vm = listViewModel(repository, FakeWeeklyWorkoutRepository())
            advanceUntilIdle()

            vm.onRecommendResult(RoutineRecommendResult.UNKNOWN, importedCount = 2)
            advanceUntilIdle()

            assertEquals(1, repository.refreshCount)
            assertEquals(RoutineListNotice.RECOMMEND_SAVED, vm.uiState.value.notice)
            assertEquals(2, vm.uiState.value.importedCount)
        }

    private fun goalViewModel(weekly: FakeWeeklyWorkoutRepository) =
        listViewModel(FakeRoutineRepository(routines = mutableListOf(routine(3))), weekly)

    /** 오늘은 2026-10-27(화, 한국 날짜)이다 */
    private val clock: Clock = Clock.fixed(Instant.parse("2026-10-27T01:00:00Z"), ZoneOffset.UTC)

    private fun listViewModel(
        routines: RoutineRepository,
        weekly: WeeklyWorkoutRepository,
        schedules: WorkoutScheduleRepository = FakeWorkoutScheduleRepository(),
        sessions: WorkoutSessionRepository = FakeWorkoutSessionRepository(),
    ) = RoutineListViewModel(routines, weekly, schedules, sessions, clock)

    // T4(S15P31E101-762). 이 폰에 진행 중인 운동이 있으면 시작을 막도록 알리고, 없으면 막지 않는다
    @Test
    fun activeSessionIsReported() =
        runTest {
            val sessions = FakeWorkoutSessionRepository()
            val viewModel =
                listViewModel(
                    FakeRoutineRepository(routines = mutableListOf(routine(3))),
                    FakeWeeklyWorkoutRepository(),
                    sessions = sessions,
                )
            advanceUntilIdle()
            assertEquals(false, viewModel.uiState.value.hasActiveSession)

            sessions.active =
                WorkoutSession(
                    clientId = "p",
                    startedAt = Instant.parse("2026-10-27T01:00:00Z"),
                    source = SessionSource(3, "상체 A", null, null),
                    startExercises = emptyList(),
                    performedExercises = emptyList(),
                    state = WorkoutSessionState.IN_PROGRESS,
                    endedAt = null,
                )
            viewModel.onResume()
            advanceUntilIdle()
            assertEquals(true, viewModel.uiState.value.hasActiveSession)
        }

    /** W18. 루틴마다 아직 하지 않은 일정의 첫 날을 다음 일정으로 둔다. 지난 일정과 서버 완료 일정은 빼고 날짜순으로 모은다 */
    @Test
    fun upcomingSchedulesPerRoutine() =
        runTest {
            val schedules =
                FakeWorkoutScheduleRepository(
                    mutableListOf(
                        WorkoutSchedule(1, 3, LocalDate.parse("2026-11-06"), false),
                        WorkoutSchedule(2, 3, LocalDate.parse("2026-10-30"), false),
                        WorkoutSchedule(3, 3, LocalDate.parse("2026-10-26"), false),
                        WorkoutSchedule(4, 3, LocalDate.parse("2026-10-28"), true),
                        WorkoutSchedule(5, 4, LocalDate.parse("2026-10-27"), false),
                    ),
                )
            val viewModel =
                listViewModel(
                    FakeRoutineRepository(routines = mutableListOf(routine(3), routine(4))),
                    FakeWeeklyWorkoutRepository(),
                    schedules,
                )
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(LocalDate.parse("2026-10-27"), state.today)
            assertEquals(listOf(LocalDate.parse("2026-10-30"), LocalDate.parse("2026-11-06")), state.upcoming[3L])
            assertEquals(listOf(LocalDate.parse("2026-10-27")), state.upcoming[4L])
        }

    /** W19 → W20. 메뉴의 삭제는 확인 창을 열고, 확인하면 지운 뒤 일정 사본을 다시 받고 안내한다 */
    @Test
    fun menuDeleteConfirmsThenDeletes() =
        runTest {
            val routines = FakeRoutineRepository(routines = mutableListOf(routine(3), routine(4)))
            val schedules = FakeWorkoutScheduleRepository()
            val viewModel = listViewModel(routines, FakeWeeklyWorkoutRepository(), schedules)
            advanceUntilIdle()

            viewModel.onOpenMenu(3)
            assertEquals(3L, viewModel.uiState.value.menuRoutineId)
            viewModel.onDeleteRequested(3)
            assertNull(viewModel.uiState.value.menuRoutineId)
            assertEquals(3L, viewModel.uiState.value.deleteRoutineId)
            viewModel.onDeleteDismissed()
            assertNull(viewModel.uiState.value.deleteRoutineId)
            assertEquals(0, routines.deleteCount)

            viewModel.onDeleteRequested(3)
            viewModel.onDeleteConfirmed()
            advanceUntilIdle()

            assertEquals(1, routines.deleteCount)
            assertEquals(1, schedules.refreshCount)
            assertEquals(RoutineListNotice.DELETED, viewModel.uiState.value.notice)
            assertEquals(
                listOf(4L),
                viewModel.uiState.value.routines
                    .map { it.id },
            )
        }

    /** W20. 연결이 없으면 지우지 않고 "연결되면 삭제할 수 있어요"를 안내한다 */
    @Test
    fun deleteOfflineKeepsRoutine() =
        runTest {
            val routines =
                FakeRoutineRepository(routines = mutableListOf(routine(3)), writeError = ApiException(null, ApiException.NETWORK))
            val viewModel = listViewModel(routines, FakeWeeklyWorkoutRepository())
            advanceUntilIdle()

            viewModel.onDeleteRequested(3)
            viewModel.onDeleteConfirmed()
            advanceUntilIdle()

            assertEquals(RoutineListNotice.DELETE_CONNECTION, viewModel.uiState.value.notice)
            assertEquals(
                listOf(3L),
                viewModel.uiState.value.routines
                    .map { it.id },
            )
        }

    /** W22c. 이미 넣은 날을 표시하고, 오늘 이전은 고를 수 없으며, 고른 날마다 일정을 만든다 */
    @Test
    fun datesSheetCreatesSchedulesForSelectedDays() =
        runTest {
            val schedules = FakeWorkoutScheduleRepository(mutableListOf(WorkoutSchedule(1, 3, LocalDate.parse("2026-10-30"), false)))
            val viewModel =
                listViewModel(FakeRoutineRepository(routines = mutableListOf(routine(3))), FakeWeeklyWorkoutRepository(), schedules)
            advanceUntilIdle()

            viewModel.onOpenDates(3)
            advanceUntilIdle()
            val sheet = viewModel.uiState.value.dates!!
            assertEquals(setOf(LocalDate.parse("2026-10-30")), sheet.existing)
            assertEquals(LocalDate.parse("2026-10-26"), sheet.firstDay)
            assertEquals(28, sheet.days.size)

            viewModel.onToggleDate(LocalDate.parse("2026-10-26"))
            viewModel.onToggleDate(LocalDate.parse("2026-11-13"))
            viewModel.onToggleDate(LocalDate.parse("2026-11-09"))
            assertEquals(
                setOf(LocalDate.parse("2026-11-09"), LocalDate.parse("2026-11-13")),
                viewModel.uiState.value.dates
                    ?.selected,
            )

            viewModel.onConfirmDates()
            advanceUntilIdle()

            assertEquals(listOf("create 3 2026-11-09", "create 3 2026-11-13"), schedules.writes)
            assertNull(viewModel.uiState.value.dates)
            assertEquals(listOf(LocalDate.parse("2026-11-09"), LocalDate.parse("2026-11-13")), viewModel.uiState.value.scheduledDates)
            assertEquals(
                listOf(LocalDate.parse("2026-10-30"), LocalDate.parse("2026-11-09"), LocalDate.parse("2026-11-13")),
                viewModel.uiState.value.upcoming[3L],
            )
        }

    /** W22c. 연결이 끊기면 시트를 남기고 이유를 적는다. 고른 날은 그대로다 */
    @Test
    fun datesSheetKeepsSelectionOnConnectionFailure() =
        runTest {
            val schedules = FakeWorkoutScheduleRepository().apply { writeError = ApiException(null, ApiException.NETWORK) }
            val viewModel =
                listViewModel(FakeRoutineRepository(routines = mutableListOf(routine(3))), FakeWeeklyWorkoutRepository(), schedules)
            advanceUntilIdle()

            viewModel.onOpenDates(3)
            advanceUntilIdle()
            viewModel.onToggleDate(LocalDate.parse("2026-11-09"))
            viewModel.onConfirmDates()
            advanceUntilIdle()

            val sheet = viewModel.uiState.value.dates!!
            assertEquals(com.nyamnyam.feature.workout.ui.routineeditor.RoutineDatesError.CONNECTION, sheet.error)
            assertEquals(setOf(LocalDate.parse("2026-11-09")), sheet.selected)
            assertFalse(sheet.isSaving)
        }

    private fun routine(id: Long) = Routine(id = id, name = "루틴$id", exercises = emptyList())
}
