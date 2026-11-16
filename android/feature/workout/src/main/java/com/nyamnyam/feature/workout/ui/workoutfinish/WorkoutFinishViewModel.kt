package com.nyamnyam.feature.workout.ui.workoutfinish

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.generated.model.NewRecordResponse
import com.nyamnyam.feature.workout.data.RoutineRepository
import com.nyamnyam.feature.workout.data.WeeklyWorkoutRepository
import com.nyamnyam.feature.workout.data.WorkoutBadgeRepository
import com.nyamnyam.feature.workout.data.WorkoutSessionRepository
import com.nyamnyam.feature.workout.data.model.Routine
import com.nyamnyam.feature.workout.data.model.SessionExercise
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.WeeklyGoalHistory
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import com.nyamnyam.feature.workout.data.model.totalVolumeKg
import com.nyamnyam.feature.workout.data.withoutAssistance
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.Duration
import java.time.temporal.TemporalAdjusters
import javax.inject.Inject

/**
 * 운동 완료 화면(REQ-WORKOUT-25 중 운동 시간, D42, S15P31E101-102). 폰에 저장된 세션 행을 관찰하므로 서버 응답을 기다리지 않고,
 * 업로드가 전송 상태를 바꾸면 다시 그린다. 프로세스가 다시 만들어져도 SavedStateHandle의 ID로 다시 읽는다.
 *
 * 운동 스트릭(S15P31E101-358)은 전송 상태를 따른다. 저장 전에는 마지막 서버 값과 대기를 보이고, 저장 완료가 되면 다시 조회한다.
 * 서버가 달성이라고 답했는데 스트릭에 아직 이번 주가 없으면 반영 중으로 보고 몇 번 더 조회한다(플랜 결정 5·6).
 *
 * "루틴에 반영하기"(D51, S15P31E101-491)는 누를 때만 루틴을 새로 받아 이번 기록의 무게를 루틴에 쓴다. 자동 재시도는 없다.
 */
@HiltViewModel
class WorkoutFinishViewModel
    @Inject
    constructor(
        sessionRepository: WorkoutSessionRepository,
        private val weeklyRepository: WeeklyWorkoutRepository,
        private val routineRepository: RoutineRepository,
        private val badgeRepository: WorkoutBadgeRepository,
        savedStateHandle: SavedStateHandle,
    ) : ViewModel() {
        private val clientId: String? = savedStateHandle[WorkoutFinishNavigation.ARG_CLIENT_ID]
        private val session = clientId?.let(sessionRepository::observeSession) ?: flowOf(null)

        /** 스트릭과 그 값을 만든 전송 상태. 화면의 전송 상태와 다른 상태에서 만든 값은 붙이지 않아 둘이 어긋난 화면이 나오지 않는다 */
        private val streak = MutableStateFlow<Pair<WorkoutSessionState, FinishStreak>?>(null)

        /** 루틴 반영 진행. [ApplyRun.pending]은 덮어쓰기 확인을 기다리는 새로 받은 루틴이다 */
        private val apply = MutableStateFlow(ApplyRun())

        /** 주 표시용 판정 이력(플랜 S15P31E101-644 결정 2). 받기 전이거나 실패하면 null이다 */
        private val history = MutableStateFlow<WeeklyGoalHistory?>(null)
        private var historyJob: Job? = null
        private var goneChecked = false

        val uiState: StateFlow<WorkoutFinishUiState> =
            session
                .map { WorkoutFinishUiState(isLoading = false, result = it?.toResult()) }
                // 기기 데이터를 읽지 못하면 찾을 수 없음과 같이 운동 홈으로 보낸다
                .catch { emit(WorkoutFinishUiState(isLoading = false)) }
                .combine(streak) { state, streak -> state to streak }
                .scan(WorkoutFinishUiState()) { previous, (state, streak) ->
                    val matched = streak?.takeIf { it.first == state.result?.uploadState }?.second
                    state.copy(streak = (matched ?: previous.streak).takeIf { state.result != null })
                }.combine(apply) { state, run -> state.copy(routineApply = run.toUi(state.result)) }
                .combine(history) { state, history ->
                    state.copy(weeks = history?.takeIf { state.result != null }?.toFinishWeeks())
                }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), WorkoutFinishUiState())

        /** 화면이 보이는 동안(STARTED 이상)만 스트릭을 조회한다. Route가 생명주기에 맞춰 바꾼다(리뷰 F4) */
        private val visible = MutableStateFlow(false)

        init {
            // 화면이 가려지거나 세션이 사라지면 진행 중 조회·대기를 취소한다. 다시 보이면 같은 전송 상태라도 다시 처리한다
            viewModelScope.launch {
                session
                    .map { it?.toResult()?.uploadState }
                    .catch { emit(null) }
                    .combine(visible) { state, visible -> state.takeIf { visible } }
                    .distinctUntilChanged()
                    .collectLatest { state -> state?.let { updateStreak(it) } }
            }
            // 이 화면은 받은 배지를 곧바로 시트로 띄운다. 본 것으로 적어 성장 탭이 같은 배지를 다시 띄우지 않게 한다(S15P31E101-675)
            viewModelScope.launch {
                session
                    .map { session ->
                        session
                            ?.newBadges
                            .orEmpty()
                            .map { it.code }
                            .toSet()
                    }.catch { emit(emptySet<String>()) }
                    .distinctUntilChanged()
                    .collect { codes -> if (codes.isNotEmpty()) markBadgesShown(codes) }
            }
        }

        private suspend fun markBadgesShown(codes: Set<String>) {
            try {
                badgeRepository.markShown(codes)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 적지 못하면 성장 탭이 같은 배지를 한 번 더 띄울 뿐이라 화면에는 알리지 않는다
            }
        }

        fun onStart() {
            visible.value = true
            loadHistory()
            checkRoutine()
        }

        fun onStop() {
            visible.value = false
        }

        /**
         * 루틴을 새로 받아 반영 계획을 세운다(결정 7, W40·W41). 바뀌는 무게가 없으면 쓰지 않고 알린다.
         * 시작 뒤 루틴이 바뀌었으면 무엇이 바뀌는지 적어 덮어쓸지 묻고, 같으면 바로 쓰고 결과 시트를 연다
         */
        fun onApplyToRoutine() {
            if (!apply.value.idle()) return
            // 앞의 안내는 새 결과가 올 때 바꾼다. 누를 때 지우면 시트가 줄었다 늘어 들썩인다(S15P31E101-740)
            apply.update { it.copy(running = true) }
            viewModelScope.launch {
                runApply { session ->
                    val routineId = session.source?.routineId ?: return@runApply null
                    routineRepository.refreshRoutines()
                    val routine = routineRepository.getRoutine(routineId) ?: return@runApply RoutineApplyNotice.GONE
                    val plan = planRoutineApply(routine, session)
                    when {
                        plan.matched == 0 -> RoutineApplyNotice.NO_MATCH
                        plan.same -> RoutineApplyNotice.SAME
                        routine.shape() != session.startExercises.startShape() -> {
                            apply.update { it.copy(pending = routine, plan = plan) }
                            null
                        }
                        else -> write(routine.id, plan)
                    }
                }
            }
        }

        /** 덮어쓰기를 확인했다. 새로 받은 루틴 위에 대응 종목만 반영한다(결정 7) */
        fun onApplyConfirmed() {
            val routine = apply.value.pending ?: return
            val plan = apply.value.plan ?: return
            apply.update { it.copy(pending = null, running = true) }
            viewModelScope.launch { runApply { write(routine.id, plan) } }
        }

        fun onApplyDismissed() = apply.update { it.copy(pending = null, plan = null) }

        /** 반영 결과 시트(W40)를 닫는다. 반영한 루틴은 그대로다 */
        fun onAppliedSheetDismissed() = apply.update { it.copy(sheet = false) }

        /** 반영 한 번의 공통 처리. [block]이 돌려준 안내를 보이고, 오류는 편집 화면과 같은 기준으로 나눈다(결정 11) */
        private suspend fun runApply(block: suspend (WorkoutSession) -> RoutineApplyNotice?) {
            val notice =
                try {
                    session.first()?.let { block(it) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    when {
                        e is ApiException && e.code == ApiException.NETWORK -> RoutineApplyNotice.CONNECTION
                        e is ApiException && e.code == ROUTINE_NOT_FOUND -> RoutineApplyNotice.GONE
                        else -> RoutineApplyNotice.FAILED
                    }
                }
            apply.update { it.copy(running = false, notice = notice, sheet = notice == RoutineApplyNotice.APPLIED) }
        }

        /** 계획대로 쓴다. 바뀐 값이 없는 계획은 여기 오지 않는다(결정 6·9) */
        private suspend fun write(
            routineId: Long,
            plan: RoutineApplyPlan,
        ): RoutineApplyNotice {
            routineRepository.replaceRoutine(routineId, plan.applied)
            apply.update { it.copy(plan = plan) }
            return RoutineApplyNotice.APPLIED
        }

        /**
         * 운동하는 동안 루틴이 삭제됐으면 누르기 전에 줄을 막는다(W42). 시작할 때 사본에서 루틴을 복사했으므로
         * 지금 사본에 없으면 그 사이 지워진 것이다. 서버는 부르지 않는다
         */
        private fun checkRoutine() {
            if (goneChecked) return
            goneChecked = true
            viewModelScope.launch {
                val routineId =
                    try {
                        session.first()?.source?.routineId
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    } ?: return@launch
                val gone =
                    try {
                        routineRepository.getRoutine(routineId) == null
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        false
                    }
                if (gone) apply.update { if (it.notice == null) it.copy(notice = RoutineApplyNotice.GONE) else it }
            }
        }

        /** 이력은 이번 기록의 전송과 관계없는 지난 주 판정이라 한 번만 받는다. 실패하면 다음에 보일 때 다시 받는다 */
        private fun loadHistory() {
            if (history.value != null || historyJob?.isActive == true) return
            historyJob =
                viewModelScope.launch {
                    history.value =
                        try {
                            weeklyRepository.getHistory()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            null
                        }
                }
        }

        private suspend fun updateStreak(state: WorkoutSessionState) {
            when (state) {
                // 이미 확인한 서버 값을 보이고 있으면 다시 부르지 않는다. 대기·반영 중이면 복귀 때 다시 조회한다
                WorkoutSessionState.SAVED ->
                    if (streak.value?.let { it.first == state && it.second.status == StreakStatus.SHOWN } != true) refetch()
                // 서버가 거절한 기록은 스트릭에 들어가지 않는다. 마지막 값만 보인다
                WorkoutSessionState.NEEDS_ATTENTION -> streak.value = state to lastKnown(StreakStatus.SHOWN)
                WorkoutSessionState.PENDING_UPLOAD, WorkoutSessionState.UPLOADING, WorkoutSessionState.IN_PROGRESS ->
                    streak.value = state to lastKnown(StreakStatus.WAITING)
            }
        }

        private suspend fun refetch() {
            for (attempt in 0..REFLECT_RETRIES) {
                if (attempt > 0) delay(REFLECT_RETRY_MILLIS)
                val (current, goal) =
                    try {
                        weeklyRepository.getStreak() to weeklyRepository.getGoal()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // 연결이 끊겼으면 마지막 서버 값과 대기를 보인다. 화면에 다시 돌아오면 다시 조회한다
                        streak.value = WorkoutSessionState.SAVED to lastKnown(StreakStatus.WAITING)
                        return
                    }
                val reflecting = goal.progress?.achieved == true && current.lastWeekStartDate != goal.thisWeek?.weekStartDate
                val status = if (reflecting) StreakStatus.REFLECTING else StreakStatus.SHOWN
                streak.value = WorkoutSessionState.SAVED to FinishStreak(current.currentWeeks, goal, status)
                if (!reflecting) return
            }
        }

        private suspend fun lastKnown(status: StreakStatus) =
            weeklyRepository.lastStreak().let { last ->
                FinishStreak(last?.currentWeeks, weeklyRepository.lastGoal(), status, last?.checkedAt)
            }

        private companion object {
            const val STOP_TIMEOUT_MILLIS = 5_000L
            const val ROUTINE_NOT_FOUND = "WORKOUT_ROUTINE_NOT_FOUND"

            /** 반영 중이면 처음 조회 뒤 이만큼 더 조회한다(플랜 결정 6) */
            const val REFLECT_RETRIES = 3
            const val REFLECT_RETRY_MILLIS = 2_000L
        }
    }

/** 종료한 세션만 결과가 된다. 진행 중 세션은 아직 끝나지 않았으므로 찾을 수 없음으로 본다 */
internal fun WorkoutSession.toResult(): FinishResult? {
    val ended = endedAt ?: return null
    if (state == WorkoutSessionState.IN_PROGRESS) return null
    return FinishResult(
        routineName = source?.routineName,
        routineId = source?.routineId,
        startedAt = startedAt,
        endedAt = ended,
        elapsed = Duration.between(startedAt, ended),
        exercises =
            performedExercises
                .sortedBy { it.sortOrder }
                .map { FinishedExercise(it.exerciseName, it.sets.count { set -> set.status == SetStatus.COMPLETED }) }
                .filter { it.completedSets > 0 },
        uploadState = state,
        rejectCode = rejectCode,
        totalVolumeKg = totalVolumeKg(performedExercises),
        clientId = clientId,
        newBadges = newBadges,
        // 보조 무게 종목은 서버가 보조가 큰(더 쉬운) 세트를 새 PR로 판정하므로 성취로 보이지 않는다(D26, Q-WORKOUT-25)
        newRecords = newRecords.withoutAssistance(performedExercises),
        totalSets = performedExercises.sumOf { it.sets.size },
    )
}

/** 판정 이력의 마지막 [FINISH_WEEKS]주. 응답의 `to`가 든 주가 이번 주이고, 달성·미달성 판정이 있으면 그대로 쓰고 판정이 없는 주는 판정 없음이다(결정 2, 리뷰 R2 F6) */
internal fun WeeklyGoalHistory.toFinishWeeks(): List<FinishWeek> {
    val current = to.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val judged = weeks.filter { it.achieved != null }.associate { it.weekStartDate to it.achieved }
    return (FINISH_WEEKS - 1 downTo 0).map { back ->
        val start = current.minusWeeks(back.toLong())
        val state =
            when {
                back == 0 -> FinishWeekState.CURRENT
                judged[start] == true -> FinishWeekState.DONE
                judged[start] == false -> FinishWeekState.MISSED
                else -> FinishWeekState.NONE
            }
        FinishWeek(start, state)
    }
}

/** 시안 W8의 주 표시 개수 */
private const val FINISH_WEEKS = 5

/** 루틴 반영의 VM 안 상태. 화면에는 [toUi]로 바꿔 보인다. [plan]은 확인을 기다리거나 반영한 계획이다 */
private data class ApplyRun(
    val running: Boolean = false,
    val pending: Routine? = null,
    val plan: RoutineApplyPlan? = null,
    val notice: RoutineApplyNotice? = null,
    val sheet: Boolean = false,
) {
    /** 반영 중·확인 대기·성공·삭제 뒤에는 다시 누를 수 없다(결정 10) */
    fun idle() = !running && pending == null && notice != RoutineApplyNotice.APPLIED && notice != RoutineApplyNotice.GONE

    fun toUi(result: FinishResult?): RoutineApply {
        val blocked =
            when {
                notice == RoutineApplyNotice.GONE -> RoutineApplyBlock.DELETED
                // 연결이 없어 전송을 기다리는 동안은 반영할 수 없다(W8′-2, D51). 연결 실패 안내 뒤에도 전송이 진행되면 다시 누를 수 있다
                result?.uploadState == WorkoutSessionState.PENDING_UPLOAD -> RoutineApplyBlock.OFFLINE
                else -> null
            }
        return RoutineApply(
            visible = result?.routineName != null && result.completedSets > 0,
            enabled = idle() && blocked == null,
            confirming = pending != null,
            notice = notice,
            routineName = result?.routineName.orEmpty(),
            blocked = blocked,
            confirmChanges = if (pending != null) plan?.changes.orEmpty() else emptyList(),
            applied = plan?.takeIf { sheet && notice == RoutineApplyNotice.APPLIED },
        )
    }
}

/** 시작 뒤 루틴이 바뀌었는지 보는 값. (순서, 운동 ID, 세트 번호 순 목표)이고 무게는 자릿수와 무관하게 비교한다(결정 8) */
private fun Routine.shape() =
    exercises.sortedBy { it.sortOrder }.map { exercise ->
        Triple(
            exercise.sortOrder,
            exercise.exerciseId,
            exercise.targets.sortedBy { it.setNo }.map { listOf(it.weightKg?.stripTrailingZeros(), it.reps, it.durationSeconds) },
        )
    }

private fun List<SessionExercise>.startShape() =
    sortedBy { it.sortOrder }.map { exercise ->
        Triple(
            exercise.sortOrder,
            exercise.exerciseId,
            exercise.sets.sortedBy { it.setNo }.map {
                listOf(it.target.weightKg?.stripTrailingZeros(), it.target.reps, it.target.durationSeconds)
            },
        )
    }

/** 보조 무게 종목의 새 PR을 뺀다. 판정 기준은 [withoutAssistance](종목 ID 집합)와 같다 */
private fun List<NewRecordResponse>.withoutAssistance(exercises: List<SessionExercise>): List<NewRecordResponse> {
    val kept = mapTo(mutableSetOf()) { it.exerciseId }.withoutAssistance(exercises)
    return filter { it.exerciseId in kept }
}
