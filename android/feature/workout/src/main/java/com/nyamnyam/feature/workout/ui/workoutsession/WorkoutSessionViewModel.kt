package com.nyamnyam.feature.workout.ui.workoutsession

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.feature.workout.data.ExerciseCatalogRepository
import com.nyamnyam.feature.workout.data.RoutineRepository
import com.nyamnyam.feature.workout.data.WorkoutScheduleRepository
import com.nyamnyam.feature.workout.data.WorkoutSessionRepository
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.SessionPosition
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.SetValues
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.addExercise
import com.nyamnyam.feature.workout.data.model.addSet
import com.nyamnyam.feature.workout.data.model.adjustRest
import com.nyamnyam.feature.workout.data.model.completeSet
import com.nyamnyam.feature.workout.data.model.completedCount
import com.nyamnyam.feature.workout.data.model.endTimeRange
import com.nyamnyam.feature.workout.data.model.exerciseAt
import com.nyamnyam.feature.workout.data.model.freeSession
import com.nyamnyam.feature.workout.data.model.moveExercise
import com.nyamnyam.feature.workout.data.model.moveTo
import com.nyamnyam.feature.workout.data.model.pendingPositions
import com.nyamnyam.feature.workout.data.model.removeSet
import com.nyamnyam.feature.workout.data.model.setAt
import com.nyamnyam.feature.workout.data.model.skipExercise
import com.nyamnyam.feature.workout.data.model.skipRest
import com.nyamnyam.feature.workout.data.model.toSession
import com.nyamnyam.feature.workout.data.model.uncompleteSet
import com.nyamnyam.feature.workout.data.model.unskipExercise
import com.nyamnyam.feature.workout.data.model.validEndTime
import com.nyamnyam.feature.workout.data.rest.RestAlarmScheduler
import com.nyamnyam.feature.workout.data.upload.WorkoutUploadScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.math.BigDecimal
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.UUID
import javax.inject.Inject

/**
 * 운동 시작·세트 입력·휴식(REQ-WORKOUT-09·12·14·15·20). 열 때 진행 중 세션을 먼저 읽고, 없을 때만 루틴이나 자유 운동으로 시작한다(D19).
 * 진행 규칙은 모델(`SessionProgress.kt`)이 지키고 ViewModel은 부른 뒤 상태가 바뀔 때마다 [WorkoutSessionRepository.updateActive]로 저장한다.
 * 휠·직접 입력으로 바꾼 입력값은 저장하지 않는다(플랜 결정 19). 의존성은 Repository 인터페이스와 업로드 요청만 받는다.
 * 화면은 종목 하나씩 보인다. 무게 휠 폭은 SavedStateHandle에 두어 프로세스 재생성 뒤에도 남는다(S15P31E101-642).
 * 진행 중 변경(건너뜀·순서)과 종료·취소는 S15P31E101-99다. 종료는 최신 세션 저장 → `finish` → 업로드 요청 한 번 순서다.
 */
@HiltViewModel
class WorkoutSessionViewModel internal constructor(
    private val sessionRepository: WorkoutSessionRepository,
    private val routineRepository: RoutineRepository,
    private val catalogRepository: ExerciseCatalogRepository,
    private val scheduleRepository: WorkoutScheduleRepository,
    private val savedStateHandle: SavedStateHandle,
    private val uploadScheduler: WorkoutUploadScheduler,
    private val restAlarm: RestAlarmScheduler,
    private val clock: Clock,
) : ViewModel() {
    @Inject
    constructor(
        sessionRepository: WorkoutSessionRepository,
        routineRepository: RoutineRepository,
        catalogRepository: ExerciseCatalogRepository,
        scheduleRepository: WorkoutScheduleRepository,
        savedStateHandle: SavedStateHandle,
        uploadScheduler: WorkoutUploadScheduler,
        restAlarm: RestAlarmScheduler,
    ) : this(
        sessionRepository,
        routineRepository,
        catalogRepository,
        scheduleRepository,
        savedStateHandle,
        uploadScheduler,
        restAlarm,
        Clock.systemUTC(),
    )

    private val routineId: Long? =
        savedStateHandle.get<Long>(WorkoutSessionNavigation.ARG_ROUTINE_ID)?.takeIf { it != WorkoutSessionNavigation.NO_ROUTINE_ID }
    private val action: String? = savedStateHandle.get<String>(WorkoutSessionNavigation.ARG_ACTION)
    private val actionSessionId: String? = savedStateHandle.get<String>(WorkoutSessionNavigation.ARG_SESSION_ID)
    private val resume: Boolean = savedStateHandle.get<Boolean>(WorkoutSessionNavigation.ARG_RESUME) == true || action != null
    private val scheduleId: Long? =
        savedStateHandle.get<Long>(WorkoutSessionNavigation.ARG_SCHEDULE_ID)?.takeIf { it != WorkoutSessionNavigation.NO_SCHEDULE_ID }
    private val _uiState =
        MutableStateFlow(
            WorkoutSessionUiState(
                weightStep =
                    savedStateHandle
                        .get<String>(WEIGHT_STEP_KEY)
                        ?.toBigDecimalOrNull()
                        ?.let { step -> WEIGHT_STEPS.firstOrNull { it.compareTo(step) == 0 } } ?: DEFAULT_WEIGHT_STEP,
            ),
        )
    private var exerciseDoneId = 0L
    val uiState: StateFlow<WorkoutSessionUiState> = _uiState.asStateFlow()

    // 빠른 연속 동작에서 앞선 쓰기가 늦게 끝나 최신 상태를 덮지 않도록 한 번에 하나씩, 잡은 시점의 최신 세션을 쓴다(플랜 결정 20)
    private val writeLock = Mutex()

    init {
        viewModelScope.launch {
            try {
                open()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _uiState.update { it.copy(isLoading = false, notice = WorkoutSessionNotice.START_FAILED) }
            }
        }
    }

    private suspend fun open() {
        sessionRepository.getActiveSession()?.let { active ->
            // 이 화면이 이미 시작한 세션이면(프로세스 재생성) 이어 하기다. 다른 시작 요청이었으면 진행 중 세션으로 돌아왔음을 알린다
            val ownStart = savedStateHandle.get<String>(STARTED_ID_KEY) == active.clientId
            show(active, if (resume || ownStart) null else WorkoutSessionNotice.ALREADY_IN_PROGRESS)
            requestAction(active)
            return
        }
        if (resume) return fail(WorkoutSessionNotice.NO_ACTIVE)
        val session = newSession(UUID.randomUUID().toString(), clock.instant()) ?: return
        if (sessionRepository.start(session)) {
            savedStateHandle[STARTED_ID_KEY] = session.clientId
            show(session, null)
            return
        }
        // 회원당 진행 중 하나라 거절됐다. 그 사이 생긴 진행 중 세션이 있으면 그것을 보인다.
        // 없으면 그 사이 같은 일정의 기록이 생겼거나(D48) 로그아웃 상태다
        val active = sessionRepository.getActiveSession()
        when {
            active != null -> show(active, WorkoutSessionNotice.ALREADY_IN_PROGRESS)
            scheduleId != null && isScheduleUsed(scheduleId) -> fail(WorkoutSessionNotice.SCHEDULE_COMPLETED)
            else -> fail(WorkoutSessionNotice.START_FAILED)
        }
    }

    /**
     * 홈·일정에서 고른 끝내기·취소를 연 직후 한 번만 기존 확인으로 띄운다(S15P31E101-365 결정 2-4).
     * 처리 표시를 SavedStateHandle에 남겨 프로세스 재생성 뒤 다시 띄우지 않는다. 0세트면 어느 쪽이든 빈 기록 확인이다(Q-WORKOUT-13).
     * 고른 세션과 열린 세션이 다르면 다른 세션을 끝내거나 버리지 않도록 확인 없이 안내만 보인다(리뷰 F1)
     */
    private fun requestAction(session: WorkoutSession) {
        if (action == null || savedStateHandle.get<Boolean>(ACTION_HANDLED_KEY) == true) return
        savedStateHandle[ACTION_HANDLED_KEY] = true
        when {
            actionSessionId != session.clientId -> _uiState.update { it.copy(notice = WorkoutSessionNotice.SESSION_CHANGED) }
            // 홈·일정에서 이미 끝내기를 골랐으므로 W12 확인 없이 종료 시트를 연다
            action == WorkoutSessionNavigation.ACTION_FINISH ->
                if (session.completedCount() == 0) {
                    _uiState.update { it.copy(cancelDialog = CancelDialog.EMPTY, cancelFailed = false) }
                } else {
                    openFinishSheet()
                }
            action != WorkoutSessionNavigation.ACTION_CANCEL -> Unit
            session.completedCount() == 0 -> _uiState.update { it.copy(cancelDialog = CancelDialog.EMPTY, cancelFailed = false) }
            else -> onDiscardRequest()
        }
    }

    /** 경로 인자에 맞는 시작 구성. 시작할 수 없으면 이유를 보이고 null이다 */
    private suspend fun newSession(
        clientId: String,
        startedAt: Instant,
    ): WorkoutSession? {
        if (scheduleId == null && routineId == null) return freeSession(clientId, startedAt)
        val schedule =
            scheduleId?.let { id ->
                val found = scheduleRepository.getSchedule(id) ?: return failed(WorkoutSessionNotice.SCHEDULE_GONE)
                // 일정 하나에 완료 기록 하나다. 서버가 완료를 알거나 이 폰에 그 일정의 기록이 있으면 시작하지 않는다(D48)
                if (found.completedOnServer || isScheduleUsed(id)) return failed(WorkoutSessionNotice.SCHEDULE_COMPLETED)
                found
            }
        val sourceRoutineId = if (schedule != null) schedule.routineId else routineId
        val routine =
            sourceRoutineId?.let { routineRepository.getRoutine(it) } ?: return failed(WorkoutSessionNotice.ROUTINE_GONE)
        val names = catalogRepository.searchExercises("", null).associate { it.id to it.nameKo }
        val session = routine.toSession(names, clientId, startedAt) ?: return failed(WorkoutSessionNotice.EXERCISE_UNAVAILABLE)
        // 일정에서 시작하면 그 일정 ID와 당시 예정일을 출처에 보관한다. 늦게 시작해도 예정일은 원래 날짜다(D04·D50)
        return if (schedule == null) {
            session
        } else {
            session.copy(source = session.source?.copy(scheduleId = schedule.id, scheduledDate = schedule.scheduledDate))
        }
    }

    private suspend fun isScheduleUsed(id: Long) = sessionRepository.getScheduleSessions().any { it.source?.scheduleId == id }

    private fun failed(notice: WorkoutSessionNotice): WorkoutSession? {
        fail(notice)
        return null
    }

    /**
     * 복귀 때 이미 지난 휴식은 끝난 상태로 보고 다시 시작하지 않는다(REQ-WORKOUT-20). 저장된 값은 그대로 둔다.
     * 남은 휴식은 알람을 다시 예약한다. 재부팅·강제 종료로 알람이 지워졌어도 화면을 열면 돌아온다(S15P31E101-327 결정 9)
     */
    private fun show(
        session: WorkoutSession,
        notice: WorkoutSessionNotice?,
    ) {
        val visible = if (session.rest?.isOver(clock.instant()) == true) session.copy(rest = null) else session
        restAlarm.schedule(visible.rest?.endsAt)
        _uiState.update { it.copy(isLoading = false, session = visible, input = inputFor(visible), notice = notice) }
        loadPrevious(visible)
    }

    /**
     * 아직 조회하지 않은 종목의 이전 기록을 읽는다(D30, 플랜 S15P31E101-326 결정 7). 표시만 하며 목표와 입력은 바꾸지 않는다.
     * 실패하면 그 종목은 조회 전으로 남아 줄을 그리지 않는다. 운동 진행을 막지 않으므로 안내하지 않는다
     */
    private fun loadPrevious(session: WorkoutSession) {
        val missing = session.performedExercises.map { it.exerciseId }.toSet() - _uiState.value.previous.keys
        if (missing.isEmpty()) return
        viewModelScope.launch {
            val found =
                try {
                    sessionRepository.getLastPerformed(missing)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // 조회 중 회원이 바뀐 경우(MemberChangedException)도 여기서 버린다(-379 리뷰 F1)
                    return@launch
                }
            _uiState.update {
                // 조회를 시작한 세션이 아직 화면의 세션일 때만 반영한다. 회원은 Repository가 반환 직전에 확인했다(-379 리뷰 F1)
                if (it.session?.clientId != session.clientId) return@update it
                // 출처는 종목마다 둔다. 다른 종목의 서버 실패가 서버에서 읽은 종목의 문구를 바꾸지 않는다(-379 리뷰 F2)
                it.copy(
                    previous = it.previous + missing.associateWith { id -> found.exercises[id] },
                    previousPhoneOnlyIds =
                        if (found.serverChecked) it.previousPhoneOnlyIds - missing else it.previousPhoneOnlyIds + missing,
                )
            }
        }
    }

    private fun fail(notice: WorkoutSessionNotice) = _uiState.update { it.copy(isLoading = false, notice = notice) }

    /** 무게 휠 한 칸의 폭을 바꾼다. 입력값은 그대로 둔다(D28, S15P31E101-642) */
    fun onWeightStep(step: BigDecimal) {
        val known = WEIGHT_STEPS.firstOrNull { it.compareTo(step) == 0 } ?: return
        savedStateHandle[WEIGHT_STEP_KEY] = known.toPlainString()
        _uiState.update { it.copy(weightStep = known) }
    }

    fun onInputChanged(
        field: InputField,
        text: String,
    ) = _uiState.update { state ->
        state.copy(
            input =
                when (field) {
                    InputField.WEIGHT -> state.input.copy(weightKg = text)
                    InputField.REPS -> state.input.copy(reps = text)
                    InputField.DURATION -> state.input.copy(durationSeconds = text)
                },
        )
    }

    /**
     * [position]의 세트를 지금 입력값으로 완료한다. 화면이 그릴 때의 위치를 넘기므로, 연타해도 이미 완료한 세트는 모델이 거절해 다음 세트가 완료되지 않는다.
     * 입력이 범위 밖이면 아무것도 하지 않는다(D27).
     */
    fun onCompleteSet(position: SessionPosition) {
        val state = _uiState.value
        val session = state.session ?: return
        if (state.position != position || !state.canComplete) return
        val completed = session.completeSet(position, state.input.toValues(), clock.instant()) ?: return
        replace(completed)
        announceExerciseDone(position.exerciseOrder, completed)
    }

    /** 종목의 마지막 남은 세트를 마쳐 다른 종목의 세트로 넘어갔으면 알림을 남긴다(W13) */
    private fun announceExerciseDone(
        exerciseOrder: Int,
        session: WorkoutSession,
    ) {
        val exercise = session.exerciseAt(exerciseOrder) ?: return
        val next = session.position?.takeIf { session.setAt(it)?.status == SetStatus.PENDING } ?: return
        if (next.exerciseOrder == exerciseOrder || exercise.sets.any { it.status == SetStatus.PENDING }) return
        val done = ExerciseDone(exerciseDoneId++, exercise.exerciseName, exercise.sets.count { it.status == SetStatus.COMPLETED })
        _uiState.update { it.copy(exerciseDone = done) }
    }

    /** 화면이 종목 완료 알림을 띄웠다 */
    fun onExerciseDoneShown() = _uiState.update { it.copy(exerciseDone = null) }

    /** 미완료 세트를 누르면 그 세트로 옮기고, 완료 세트는 "완료 취소"를, 건너뛰지 않은 종목의 건너뛴 세트는 "되돌리기"를 보인다(D16) */
    fun onSetSelected(position: SessionPosition) {
        val session = _uiState.value.session ?: return
        val toggle = { _uiState.update { it.copy(selectedCompleted = if (it.selectedCompleted == position) null else position) } }
        when (session.setAt(position)?.status) {
            SetStatus.PENDING -> if (session.position != position) replace(session.moveTo(position))
            SetStatus.COMPLETED -> toggle()
            SetStatus.SKIPPED -> if (session.exerciseAt(position.exerciseOrder)?.skipped == false) toggle()
            null -> Unit
        }
    }

    /** 완료를 취소하고 이전 실제값을 입력 칸에 남긴다. 그 세트가 시작한 휴식도 지운다(D16·D39). 건너뛴 종목이면 위치가 그대로라 입력도 그대로다 */
    fun onUncomplete(position: SessionPosition) {
        val session = _uiState.value.session ?: return
        val previous = session.setAt(position)?.actual ?: return
        val reverted = session.uncompleteSet(position) ?: return
        replace(reverted, input = previous.toInput().takeIf { reverted.position == position })
    }

    /**
     * 세트 줄을 밀어 지운다(W16). 루틴에서 온 세트는 건너뜀으로 남고 운동 중 더한 세트는 빠진다(모델 [removeSet]).
     * 지울 수 없는 세트(종목에 하나 남은 세트 등)면 아무것도 하지 않는다
     */
    fun onRemoveSet(position: SessionPosition) {
        val session = _uiState.value.session ?: return
        replace(session.removeSet(position) ?: return, keepView = true)
    }

    /**
     * 종목 목록에서 고른 종목을 보인다. 미완료 세트가 있으면 그 첫 세트로 진행 위치를 옮기고,
     * 없으면(다 끝냈거나 건너뜀) 진행 위치는 두고 보기만 한다. null이면 진행 위치의 종목으로 돌아온다
     */
    fun onViewExercise(exerciseOrder: Int?) {
        val session = _uiState.value.session ?: return
        val first = session.pendingPositions().firstOrNull { it.exerciseOrder == exerciseOrder }
        when {
            exerciseOrder == null || exerciseOrder == session.position?.exerciseOrder ->
                _uiState.update { it.copy(viewedExercise = null, exerciseList = false) }
            first != null -> {
                _uiState.update { it.copy(exerciseList = false) }
                replace(session.moveTo(first))
            }
            session.exerciseAt(exerciseOrder) != null ->
                _uiState.update { it.copy(viewedExercise = exerciseOrder, exerciseList = false, selectedCompleted = null) }
        }
    }

    /** 종목 목록 시트를 열거나 닫는다 */
    fun onExerciseList(open: Boolean) = _uiState.update { it.copy(exerciseList = open) }

    /** 종목의 "변경" 시트를 열거나(순번) 닫는다(null) */
    fun onExerciseSheet(exerciseOrder: Int?) = _uiState.update { it.copy(exerciseSheet = exerciseOrder) }

    fun onSkipExercise(exerciseOrder: Int) = editExercise { it.skipExercise(exerciseOrder) }

    fun onUnskipExercise(exerciseOrder: Int) = editExercise { it.unskipExercise(exerciseOrder) }

    fun onMoveExercise(
        exerciseOrder: Int,
        up: Boolean,
    ) = editExercise { session -> session.moveExercise(exerciseOrder, up).takeIf { it != session } }

    /** 시트의 동작은 시트를 닫고, 바뀐 것이 있을 때만 저장한다 */
    private fun editExercise(edit: (WorkoutSession) -> WorkoutSession?) {
        val session = _uiState.value.session ?: return
        _uiState.update { it.copy(exerciseSheet = null) }
        replace(edit(session) ?: return)
    }

    /** 휴식을 15초 늘리거나 줄인다(D37). 범위 끝이면 그대로라 저장하지 않는다 */
    fun onRestAdjust(up: Boolean) {
        val session = _uiState.value.session ?: return
        if (session.rest == null) return
        val adjusted = session.adjustRest(up, clock.instant())
        if (adjusted != session) replace(adjusted)
    }

    fun onRestSkip() {
        val session = _uiState.value.session ?: return
        if (session.rest == null) return
        replace(session.skipRest())
    }

    /** 화면이 앞에 있는 동안 휴식이 0초가 됐다. 안내만 바꾸고 저장하지 않는다. 다시 열면 지난 휴식으로 처리된다 */
    fun onRestFinished() =
        _uiState.update { state ->
            if (state.session?.rest == null) state else state.copy(session = state.session.copy(rest = null), restOver = true)
        }

    /** 화면 복귀 때 알림 권한 상태가 바뀌었다. 정확한 알람을 허용했으면 남은 휴식이 정확한 알람으로 바뀐다(S15P31E101-327 리뷰 C) */
    fun onAlertPermissionChanged() = restAlarm.refresh()

    /**
     * 보이는 종목 끝에 세트를 더한다(W11). 지금 세트가 같은 종목에 있으면 그대로 둔다.
     * 다른 종목을 보던 중이었으면 새 세트로 진행 위치를 옮긴다. "세트 완료"가 보이지 않는 다른 종목의 세트를 완료하지 않게 하기 위해서다(S15P31E101-515)
     */
    fun onAddSet(exerciseOrder: Int) {
        val session = _uiState.value.session ?: return
        val added = session.addSet(exerciseOrder)
        if (added == session) return
        val newSet =
            added
                .exerciseAt(exerciseOrder)
                ?.sets
                ?.maxByOrNull { it.setNo }
                ?.let { SessionPosition(exerciseOrder, it.setNo) }
        val moved = if (session.position?.exerciseOrder != exerciseOrder && newSet != null) added.moveTo(newSet) else added
        replace(moved)
        _uiState.update { it.copy(addedSet = newSet) }
    }

    /** 검색 화면(-95)이 돌려준 종목 ID. 카탈로그 사본에 있을 때만 종료 당시 구성 끝에 붙인다(Q1) */
    fun onExerciseSelected(id: Long) {
        viewModelScope.launch {
            val exercise =
                try {
                    catalogRepository.searchExercises("", null).find { it.id == id }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                } ?: return@launch
            // 프로세스 재생성 뒤 복귀하면 세션을 읽기 전에 결과가 올 수 있다. 읽기가 끝날 때까지 기다린다(리뷰 F4)
            val session = _uiState.first { !it.isLoading }.session ?: return@launch
            replace(session.addExercise(exercise))
            _uiState.value.session?.let(::loadPrevious)
        }
    }

    /** 스낵바의 다시 시도. 지금 화면의 최신 상태를 다시 쓴다 */
    fun onRetrySave() = persist()

    /**
     * "종료"·"운동 끝내기". 완료 세트가 없으면 빈 기록 확인을 연다(D20). 남은 세트가 있으면 무엇이 빠지는지 먼저 묻고(W12),
     * 없으면 종료 시트를 연다(플랜 결정 9·10). 종료 시트는 끝난 시각을 고르게 한다(REQ-WORKOUT-17)
     */
    fun onFinishRequest() {
        val state = _uiState.value
        val session = state.session ?: return
        if (state.busy) return
        when {
            session.completedCount() == 0 -> _uiState.update { it.copy(cancelDialog = CancelDialog.EMPTY, cancelFailed = false) }
            session.pendingPositions().isNotEmpty() -> _uiState.update { it.copy(endConfirm = true) }
            else -> openFinishSheet()
        }
    }

    /** 끝내기 확인(W12)의 "끝내기". 확인을 닫고 종료 시트를 연다 */
    fun onEndConfirm() {
        if (!_uiState.value.endConfirm) return
        _uiState.update { it.copy(endConfirm = false) }
        openFinishSheet()
    }

    /** 끝내기 확인의 "계속하기"나 닫기 */
    fun onEndConfirmDismiss() = _uiState.update { it.copy(endConfirm = false) }

    private fun openFinishSheet() {
        val now = clock.instant()
        _uiState.update { it.copy(finishSheet = FinishSheet(openedAt = now, endedAt = now)) }
    }

    /** 종료 시각을 5분씩 바꾼다. 범위 끝에서 멈춘다(D23, 플랜 결정 11) */
    fun onEndTimeStep(up: Boolean) =
        updateEndTime { sheet, range ->
            val step = if (up) END_TIME_STEP else END_TIME_STEP.negated()
            sheet.endedAt.plus(step).coerceIn(range)
        }

    /** "마지막 세트 끝난 시각으로" */
    fun onEndTimeLastSet() = updateEndTime { _, range -> range.start }

    /** 종료를 저장하는 중에는 바꾸지 않는다. 확정한 시각이 그대로 저장되기 때문이다(리뷰 F1) */
    private fun updateEndTime(pick: (FinishSheet, ClosedRange<Instant>) -> Instant) =
        _uiState.update { state ->
            if (state.busy) return@update state
            val sheet = state.finishSheet ?: return@update state
            val session = state.session ?: return@update state
            state.copy(finishSheet = sheet.copy(endedAt = pick(sheet, session.endTimeRange(sheet.openedAt)), invalid = false))
        }

    /**
     * 시트를 닫는다. 저장 중에는 시트가 이미 내려간 뒤 불리므로 상태를 지우지 않고 다시 그리게 한다.
     * 실패 안내와 다시 시도가 숨지 않게 하기 위해서다(리뷰 F2)
     */
    fun onFinishDismiss() =
        _uiState.update { state ->
            val sheet = state.finishSheet ?: return@update state
            state.copy(finishSheet = if (state.busy) sheet.copy(reopened = sheet.reopened + 1) else null)
        }

    /**
     * 종료를 확정한다. 확정 시점의 시계로 범위를 다시 보고(플랜 결정 12), 쓰기 잠금 안에서 최신 세션 저장 → `finish` → 업로드 요청 한 번이다(결정 13).
     * 실패하면 업로드를 부르지 않고 시트를 연 채 둔다.
     */
    fun onFinishConfirm() {
        val state = _uiState.value
        val session = state.session ?: return
        val sheet = state.finishSheet ?: return
        if (state.busy) return
        if (!session.validEndTime(sheet.endedAt, clock.instant())) {
            _uiState.update { it.copy(finishSheet = sheet.copy(invalid = true)) }
            return
        }
        _uiState.update { it.copy(busy = true, finishSheet = sheet.copy(failed = false)) }
        viewModelScope.launch {
            val done =
                writeLock.withLock {
                    attempt {
                        sessionRepository.updateActive(session)
                        sessionRepository.finish(session.clientId, sheet.endedAt)
                    }
                }
            if (done) {
                restAlarm.schedule(null)
                uploadScheduler.requestUpload()
                _uiState.update { it.copy(busy = false, finishSheet = null, exited = true, finishedClientId = session.clientId) }
            } else {
                _uiState.update { it.copy(busy = false, finishSheet = it.finishSheet?.copy(failed = true)) }
            }
        }
    }

    /** 종료 시트의 "기록 버리기". 시트를 닫고 폐기 확인을 연다(D41) */
    fun onDiscardRequest() =
        _uiState.update { if (it.busy) it else it.copy(finishSheet = null, cancelDialog = CancelDialog.DISCARD, cancelFailed = false) }

    fun onCancelDialogDismiss() = _uiState.update { if (it.busy) it else it.copy(cancelDialog = null) }

    /** 빈 기록 취소나 폐기를 확정한다. 쓰기 잠금 안에서 행을 지우며 업로드를 요청하지 않는다(플랜 결정 18) */
    fun onCancelConfirm() {
        val state = _uiState.value
        val session = state.session ?: return
        if (state.busy || state.cancelDialog == null) return
        _uiState.update { it.copy(busy = true) }
        viewModelScope.launch {
            val done = writeLock.withLock { attempt { sessionRepository.cancel(session.clientId) } }
            if (done) restAlarm.schedule(null)
            _uiState.update {
                it.copy(busy = false, cancelDialog = null, exited = done, cancelFailed = !done)
            }
        }
    }

    private suspend fun attempt(block: suspend () -> Unit): Boolean =
        try {
            block()
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }

    /**
     * 세션을 바꾸고 저장한다. 위치가 바뀌었으면 입력을 새 세트의 목표로 채운다.
     * [keepView]가 아니면 다른 종목 보기를 끝내고 진행 위치의 종목으로 돌아온다
     */
    private fun replace(
        session: WorkoutSession,
        input: SetInput? = null,
        keepView: Boolean = false,
    ) {
        // 종료·취소를 저장하는 중이거나 마친 뒤에는 바꾸지 않는다
        if (_uiState.value.let { it.busy || it.exited }) return
        _uiState.update { state ->
            val moved = state.session?.position != session.position
            state.copy(
                session = session,
                input = input ?: if (moved) inputFor(session) else state.input,
                viewedExercise = state.viewedExercise.takeIf { keepView && it != session.position?.exerciseOrder },
                selectedCompleted = null,
                restOver = false,
                addedSet = null,
            )
        }
        persist()
    }

    private fun persist() {
        viewModelScope.launch {
            writeLock.withLock {
                val session = _uiState.value.session ?: return@withLock
                try {
                    sessionRepository.updateActive(session)
                    // 휴식을 바꾸는 동작은 모두 여기를 지난다. 잠금 순서대로 마지막으로 저장된 상태가 예약된다.
                    // 저장이 실패하면 Room에 남은 휴식의 예약이 유효하므로 바꾸지 않는다(S15P31E101-327 결정 5, 리뷰 A)
                    restAlarm.schedule(session.rest?.endsAt)
                    _uiState.update { it.copy(saveFailed = false) }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    _uiState.update { it.copy(saveFailed = true) }
                }
            }
        }
    }

    /** 현재 세트의 입력 처음 값은 그 세트의 목표다(D36) */
    private fun inputFor(session: WorkoutSession): SetInput =
        session.position
            ?.let { session.setAt(it) }
            ?.takeIf { it.status == SetStatus.PENDING }
            ?.target
            ?.toInput() ?: SetInput()

    private fun SetInput.toValues(): SetValues {
        val recordType = _uiState.value.currentExercise?.recordType
        return SetValues(
            weightKg = if (recordType == RecordType.WEIGHT_REPS) weightKg.toBigDecimal() else null,
            reps = if (recordType != RecordType.DURATION) reps.toInt() else null,
            durationSeconds = if (recordType == RecordType.DURATION) durationSeconds.toInt() else null,
        )
    }

    private companion object {
        const val STARTED_ID_KEY = "workout.startedSessionId"
        const val ACTION_HANDLED_KEY = "workout.actionHandled"
        const val WEIGHT_STEP_KEY = "workout.weightStep"
        val END_TIME_STEP: Duration = Duration.ofMinutes(5)
    }
}

private fun SetValues.toInput() =
    SetInput(
        weightKg = weightKg?.toWeightText().orEmpty(),
        reps = reps?.toString().orEmpty(),
        durationSeconds = durationSeconds?.toString().orEmpty(),
    )

/** 지수 표기와 뒤의 0 없이 적는다. 예: 60.0 -> "60", 62.50 -> "62.5" */
internal fun BigDecimal.toWeightText(): String = stripTrailingZeros().toPlainString()
