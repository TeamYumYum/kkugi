package com.nyamnyam.feature.workout.ui.workoutsession

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.feature.workout.data.ExerciseCatalogRepository
import com.nyamnyam.feature.workout.data.RoutineRepository
import com.nyamnyam.feature.workout.data.WorkoutScheduleRepository
import com.nyamnyam.feature.workout.data.WorkoutSessionRepository
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.SessionExercise
import com.nyamnyam.feature.workout.data.model.SessionPosition
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.SetValues
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.addExercise
import com.nyamnyam.feature.workout.data.model.addSet
import com.nyamnyam.feature.workout.data.model.completeSet
import com.nyamnyam.feature.workout.data.model.completedCount
import com.nyamnyam.feature.workout.data.model.editCompletedSet
import com.nyamnyam.feature.workout.data.model.endTimeRange
import com.nyamnyam.feature.workout.data.model.exerciseAt
import com.nyamnyam.feature.workout.data.model.extendRest
import com.nyamnyam.feature.workout.data.model.freeSession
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
import com.nyamnyam.feature.workout.data.model.validWeight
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
 * 진행 중 변경(건너뜀)과 종료·취소는 S15P31E101-99다. 종료는 최신 세션 저장 → `finish` → 업로드 요청 한 번 순서다.
 * 끝낸 세트 고치기(W5′-2), 건너뛰기 확인(W5′-4), +30초 휴식(W6′-1), 끝내기 전 확인 화면(W31)은 시안 2판 흐름이다.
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
    private var toastId = 0L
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
            // 앱바 "끝내기"와 같다. 끝낸 세트가 없으면 빈 기록 확인(W30), 있으면 끝내기 전 확인 화면(W31)이다
            action == WorkoutSessionNavigation.ACTION_FINISH -> onFinishRequest()
            action == WorkoutSessionNavigation.ACTION_CANCEL -> onDiscardRequest()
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
     * 할 세트가 남아 있으면 휴식 끝 화면(W6′-2)에 끝난 시각을 보인다.
     * 남은 휴식은 알람을 다시 예약한다. 재부팅·강제 종료로 알람이 지워졌어도 화면을 열면 돌아온다(S15P31E101-327 결정 9)
     */
    private fun show(
        session: WorkoutSession,
        notice: WorkoutSessionNotice?,
    ) {
        val ended = session.rest?.takeIf { it.isOver(clock.instant()) }
        val visible = if (ended != null) session.copy(rest = null) else session
        restAlarm.schedule(visible.rest?.endsAt)
        _uiState.update {
            it.copy(
                isLoading = false,
                session = visible,
                input = initialInput(visible, it.previous),
                notice = notice,
                restEnded = ended?.endsAt?.takeIf { visible.hasPendingPosition() },
            )
        }
        loadPrevious(visible)
        if (visible.performedExercises.isEmpty()) checkCatalog()
    }

    /**
     * 빈 운동(W26)의 "종목 추가"는 운동 목록 사본에서 고른다. 사본이 한 번도 없으면 받아 보고, 못 받으면(오프라인 등)
     * 최초 연결이 필요하다고 알려 단추를 막는다(D34). 받는 중이나 확인 전에는 막지 않는다
     */
    private fun checkCatalog() {
        viewModelScope.launch {
            val missing =
                try {
                    if (catalogRepository.hasCatalog()) {
                        false
                    } else {
                        catalogRepository.refreshCatalog()
                        !catalogRepository.hasCatalog()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    true
                }
            _uiState.update { it.copy(catalogMissing = missing) }
        }
    }

    /** 빈 운동의 "다시 시도". 운동 목록을 다시 받아 본다 */
    fun onCatalogRetry() = checkCatalog()

    /**
     * 아직 조회하지 않은 종목의 이전 기록을 읽는다(D30, 플랜 S15P31E101-326 결정 7). 목표는 바꾸지 않는다(D51).
     * 회원이 아직 휠을 건드리지 않았으면(입력이 지난 기록 없이 정한 처음 값 그대로면) 입력을 지난 기록으로 다시 채운다(S15P31E101-676 결정 2).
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
                val shown = it.session?.takeIf { current -> current.clientId == session.clientId } ?: return@update it
                val previous = it.previous + missing.associateWith { id -> found.exercises[id] }
                val untouched = it.input == initialInput(shown, it.previous)
                // 출처는 종목마다 둔다. 다른 종목의 서버 실패가 서버에서 읽은 종목의 문구를 바꾸지 않는다(-379 리뷰 F2)
                it.copy(
                    previous = previous,
                    input = if (untouched) initialInput(shown, previous) else it.input,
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
    ) = _uiState.update { state -> state.copy(input = state.input.with(field, text)) }

    /**
     * [position]의 세트를 지금 입력값으로 완료한다. 화면이 그릴 때의 위치를 넘기므로, 연타해도 이미 완료한 세트는 모델이 거절해 다음 세트가 완료되지 않는다.
     * 입력이 범위 밖이면 아무것도 하지 않는다(D27).
     */
    fun onCompleteSet(position: SessionPosition) {
        val state = _uiState.value
        val session = state.session ?: return
        if (state.position != position || !state.canComplete) return
        val values = state.input.toValues(state.currentExercise?.recordType)
        val completed = session.completeSet(position, values, clock.instant()) ?: return
        // 회원이 무게를 처음 값에서 바꿔 끝냈으면 목표 무게가 같은 남은 세트의 이번 운동 목표도 그 무게로 맞춘다.
        // 저장되므로 화면을 다시 열어도, 휴식의 "다음" 카드와 세트 줄에도 같은 무게가 보인다(S15P31E101-676, 작업본 W5′-8)
        val changed = initialInput(session, state.previous).weightKg.sameWeight(state.input.weightKg) == false
        val from = session.setAt(position)?.target?.weightKg
        replace(
            if (changed &&
                from != null &&
                values.weightKg != null
            ) {
                completed.spreadWeight(position, from, values.weightKg)
            } else {
                completed
            },
        )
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

    /** 미완료 세트를 누르면 그 세트로 옮기고, 끝낸 세트를 누르면 그 세트의 실제값으로 고치기 창을 연다(W5′-2) */
    fun onSetSelected(position: SessionPosition) {
        val session = _uiState.value.session ?: return
        val set = session.setAt(position) ?: return
        when (set.status) {
            SetStatus.PENDING -> if (session.position != position) replace(session.moveTo(position))
            SetStatus.COMPLETED ->
                _uiState.update { it.copy(editingSet = SetEdit(position, (set.actual ?: set.target).toInput())) }
            SetStatus.SKIPPED -> Unit
        }
    }

    /** 고치기 창의 휠·직접 입력. 저장하기 전에는 세션을 바꾸지 않는다 */
    fun onEditInputChanged(
        field: InputField,
        text: String,
    ) = _uiState.update { state ->
        val edit = state.editingSet ?: return@update state
        state.copy(editingSet = edit.copy(input = edit.input.with(field, text)))
    }

    /** 고치기 창의 "저장". 고친 값은 그 세트에만 적용한다(D36). 범위 밖 값이면 아무것도 하지 않는다(D27) */
    fun onEditSave() {
        val state = _uiState.value
        val session = state.session ?: return
        val edit = state.editingSet ?: return
        if (!state.canSaveEdit || state.busy || state.exited) return
        val edited = session.editCompletedSet(edit.position, edit.input.toValues(state.editingExercise?.recordType))
        _uiState.update { it.copy(editingSet = null) }
        if (edited != null && edited != session) replace(edited, keepView = true)
    }

    /** 고치기 창을 닫는다. 고친 값은 버린다 */
    fun onEditDismiss() = _uiState.update { it.copy(editingSet = null) }

    /**
     * 완료를 취소하고 이전 실제값을 입력 칸에 남긴다. 그 세트가 시작한 휴식도 지운다(D16·D39). 건너뛴 종목이면 위치가 그대로라 입력도 그대로다.
     * 고치기 창을 닫고 "N세트 완료를 취소했어요" 알림을 남긴다(W5′-3)
     */
    fun onUncomplete(position: SessionPosition) {
        val state = _uiState.value
        val session = state.session ?: return
        if (state.busy || state.exited) return
        val previous = session.setAt(position)?.actual ?: return
        val reverted = session.uncompleteSet(position) ?: return
        val number =
            session
                .exerciseAt(position.exerciseOrder)
                ?.visibleSets()
                ?.firstOrNull { it.value.setNo == position.setNo }
                ?.index ?: position.setNo
        val restStopped = session.rest != null && reverted.rest == null
        _uiState.update { it.copy(editingSet = null) }
        replace(reverted, input = previous.toInput().takeIf { reverted.position == position })
        _uiState.update { it.copy(toast = SessionToast.Uncompleted(toastId++, number, restStopped)) }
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
                _uiState.update { it.copy(viewedExercise = exerciseOrder, exerciseList = false) }
        }
    }

    /** 종목 목록 시트를 열거나 닫는다 */
    fun onExerciseList(open: Boolean) = _uiState.update { it.copy(exerciseList = open) }

    /**
     * 종목 건너뛰기(D40). 끝낸 세트가 있으면 남는 것과 빠지는 것을 먼저 묻는다(W5′-4).
     * 끝낸 세트가 없으면 묻지 않고 건너뛰고 "되돌리기"가 있는 알림을 남긴다
     */
    fun onSkipExercise(exerciseOrder: Int) {
        val state = _uiState.value
        val session = state.session ?: return
        if (state.busy || state.exited) return
        val exercise = session.exerciseAt(exerciseOrder) ?: return
        val skipped = session.skipExercise(exerciseOrder) ?: return
        if (exercise.sets.any { it.status == SetStatus.COMPLETED }) {
            _uiState.update { it.copy(skipConfirm = exerciseOrder) }
            return
        }
        _uiState.update { it.copy(exerciseList = false) }
        replace(skipped)
        val previous = session.position?.takeIf { it.exerciseOrder == exerciseOrder }
        _uiState.update { it.copy(toast = SessionToast.Skipped(toastId++, exerciseOrder, exercise.exerciseName, previous)) }
    }

    /** 건너뛰기 확인의 "건너뛰기". 확인과 종목 목록을 닫는다 */
    fun onSkipConfirm() {
        val state = _uiState.value
        val order = state.skipConfirm ?: return
        val session = state.session ?: return
        _uiState.update { it.copy(skipConfirm = null, exerciseList = false) }
        replace(session.skipExercise(order) ?: return)
    }

    /** 건너뛰기 확인을 닫는다 */
    fun onSkipDismiss() = _uiState.update { it.copy(skipConfirm = null) }

    /** 건너뛴 종목을 되돌린다. 종목 목록의 "되돌리기"와 건너뛴 알림의 "되돌리기"가 부른다 */
    fun onUnskipExercise(exerciseOrder: Int) {
        val session = _uiState.value.session ?: return
        val reverted = session.unskipExercise(exerciseOrder) ?: return
        // 지금 하던 종목을 방금 건너뛰었으면(알림이 떠 있는 동안) 건너뛰며 다음 종목으로 옮긴 위치도 되돌린다
        val previous =
            (_uiState.value.toast as? SessionToast.Skipped)
                ?.takeIf { it.exerciseOrder == exerciseOrder }
                ?.previousPosition
        _uiState.update { state ->
            val toast = state.toast
            state.copy(toast = toast.takeUnless { it is SessionToast.Skipped && it.exerciseOrder == exerciseOrder })
        }
        replace(previous?.let(reverted::moveTo) ?: reverted)
    }

    /** 화면이 알림을 띄웠거나(완료 취소) 표시 시간이 지났다(건너뜀). 그 사이 새 알림이 왔으면 그대로 둔다 */
    fun onToastShown(id: Long) = _uiState.update { if (it.toast?.id == id) it.copy(toast = null) else it }

    /** 휴식을 30초 늘린다(D37). 상한이면 그대로라 저장하지 않는다 */
    fun onRestExtend() {
        val session = _uiState.value.session ?: return
        if (session.rest == null) return
        val extended = session.extendRest(clock.instant())
        if (extended != session) replace(extended)
    }

    /** 휴식 화면의 "방금 끝낸 N세트 완료 취소". 휴식을 시작한 세트의 완료를 취소해 휴식도 멈춘다(D39, W6′-1) */
    fun onRestUndo() {
        val rest = _uiState.value.session?.rest ?: return
        onUncomplete(SessionPosition(rest.exerciseOrder, rest.setNo))
    }

    fun onRestSkip() {
        val session = _uiState.value.session ?: return
        if (session.rest == null) return
        replace(session.skipRest())
    }

    /**
     * 휴식이 0초가 됐다. 끝난 휴식을 지운 세션을 저장한다.
     * 저장하지 않으면 다시 열 때마다 지난 휴식으로 보고 휴식 끝 화면(W6′-2)을 또 띄우기 때문이다.
     * 화면이 앞에 있는 동안 끝났으면 세트 화면에 짧은 안내를, 화면을 떠나 있던 사이 끝났으면 휴식 끝 화면을 보인다
     */
    fun onRestFinished() {
        if (_uiState.value.session?.rest == null) return
        _uiState.update { state ->
            val rest = state.session?.rest ?: return@update state
            val away = Duration.between(rest.endsAt, clock.instant()) >= REST_AWAY
            state.copy(
                session = state.session.copy(rest = null),
                restOver = !away,
                restEnded = rest.endsAt.takeIf { away && state.session.hasPendingPosition() },
            )
        }
        persist()
    }

    /**
     * 휴식 끝 화면의 "N세트 하러 가기". 세트 화면으로 돌아간다.
     * 다시 열면 앱을 닫아 둔 사이 끝난 휴식이 저장돼 있으므로, 화면에서 지운 상태를 저장해 휴식 끝 화면이 되풀이되지 않게 한다
     */
    fun onRestEndedDismiss() {
        _uiState.update { it.copy(restEnded = null) }
        persist()
    }

    /** 화면 복귀 때 알림 권한 상태가 바뀌었다. 정확한 알람을 허용했으면 남은 휴식이 정확한 알람으로 바뀐다(S15P31E101-327 리뷰 C) */
    fun onAlertPermissionChanged() = restAlarm.refresh()

    /**
     * 보이는 종목 끝에 세트를 더한다(W11). 지금 세트가 같은 종목에 있으면 그대로 둔다.
     * 다른 종목을 보던 중이었으면 새 세트로 진행 위치를 옮긴다. "세트 완료"가 보이지 않는 다른 종목의 세트를 완료하지 않게 하기 위해서다(S15P31E101-515)
     */
    fun onAddSet(exerciseOrder: Int) {
        val state = _uiState.value
        val session = state.session ?: return
        // 마지막 세트를 휠로 고르는 중이면 그 값을 복사한다. 범위 밖 값이면 저장된 목표를 쓴다(S15P31E101-663)
        val lastSet = session.exerciseAt(exerciseOrder)?.sets?.maxByOrNull { it.setNo }
        val choosing =
            state.position?.takeIf { it.exerciseOrder == exerciseOrder && it.setNo == lastSet?.setNo && state.canComplete }
        val lastInput = choosing?.let { state.input.toValues(state.currentExercise?.recordType) }
        val added = session.addSet(exerciseOrder, lastInput)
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
     * 앱바 "끝내기"·하단 "운동 끝내기". 끝낸 세트가 없으면 저장되지 않는다는 확인을 연다(D20, W30).
     * 있으면 끝내기 전 확인 화면(W31)을 연다. 그 화면에서 세트를 고치고 끝난 시각을 고른다(REQ-WORKOUT-17)
     */
    fun onFinishRequest() {
        val state = _uiState.value
        val session = state.session ?: return
        if (state.busy) return
        if (session.completedCount() == 0) {
            _uiState.update { it.copy(exerciseList = false, cancelDialog = CancelDialog.EMPTY, cancelFailed = false) }
        } else {
            val now = clock.instant()
            _uiState.update { it.copy(exerciseList = false, finishSheet = FinishSheet(openedAt = now, endedAt = now)) }
        }
    }

    /**
     * 끝난 시각 고르기 창(W32)을 열거나 닫는다. 저장 중에는 열지 않는다.
     * 창의 "끝내기" 없이 닫으면 휠로 고르던 시각을 버리고 창을 열 때의 시각으로 되돌린다(S15P31E101-663)
     */
    fun onEndTimePicker(open: Boolean) =
        _uiState.update { state ->
            val sheet = state.finishSheet ?: return@update state
            when {
                open && state.busy -> state
                open -> state.copy(finishSheet = sheet.copy(endTimePicker = true, pickerFrom = sheet.endedAt))
                state.busy || sheet.pickerFrom == null -> state.copy(finishSheet = sheet.copy(endTimePicker = false))
                else ->
                    state.copy(
                        finishSheet = sheet.copy(endTimePicker = false, endedAt = sheet.pickerFrom, pickerFrom = null, invalid = false),
                    )
            }
        }

    /**
     * 끝난 시각 휠(W32)에서 고른 시각. 범위 밖이어도 그대로 두어 창이 이유를 적고 "끝내기"를 끈다.
     * 확정할 때 [onFinishConfirm]이 범위를 다시 본다(D23)
     */
    fun onEndTimeSelected(endedAt: Instant) = updateEndTime { _, _ -> endedAt }

    /** 종료를 저장하는 중에는 바꾸지 않는다. 확정한 시각이 그대로 저장되기 때문이다(리뷰 F1) */
    private fun updateEndTime(pick: (FinishSheet, ClosedRange<Instant>) -> Instant) =
        _uiState.update { state ->
            if (state.busy) return@update state
            val sheet = state.finishSheet ?: return@update state
            val session = state.session ?: return@update state
            state.copy(finishSheet = sheet.copy(endedAt = pick(sheet, session.endTimeRange(sheet.openedAt)), invalid = false))
        }

    /** 끝내기 전 확인 화면을 닫고 운동으로 돌아간다. 저장 중에는 닫지 않아 실패 안내와 다시 시도가 남는다(리뷰 F2) */
    fun onFinishDismiss() = _uiState.update { if (it.busy) it else it.copy(finishSheet = null) }

    /**
     * 종료를 확정한다. 확정 시점의 시계로 범위를 다시 보고(플랜 결정 12), 쓰기 잠금 안에서 최신 세션 저장 → `finish` → 업로드 요청 한 번이다(결정 13).
     * 실패하면 업로드를 부르지 않고 시트를 연 채 둔다.
     */
    fun onFinishConfirm() {
        val state = _uiState.value
        val session = state.session ?: return
        val sheet = state.finishSheet ?: return
        if (state.busy) return
        // 확인 화면에서 마지막 끝낸 세트의 완료를 취소했으면 저장할 기록이 없다(W30)
        if (session.completedCount() == 0) {
            _uiState.update { it.copy(finishSheet = null, cancelDialog = CancelDialog.EMPTY, cancelFailed = false) }
            return
        }
        if (!session.validEndTime(sheet.endedAt, clock.instant())) {
            _uiState.update { it.copy(finishSheet = sheet.copy(invalid = true)) }
            return
        }
        _uiState.update { it.copy(busy = true, finishSheet = sheet.copy(failed = false, endTimePicker = false, pickerFrom = null)) }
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

    /**
     * 종목 목록의 "운동 취소 · 기록 버리기". 목록을 닫고 폐기 확인을 연다(D41, W28). 끝낸 세트가 없으면 버릴 기록이 없다는 확인이다
     */
    fun onDiscardRequest() =
        _uiState.update {
            if (it.busy) return@update it
            val dialog = if ((it.session?.completedCount() ?: 0) == 0) CancelDialog.EMPTY_CANCEL else CancelDialog.DISCARD
            it.copy(exerciseList = false, finishSheet = null, cancelDialog = dialog, cancelFailed = false)
        }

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
     * 세션을 바꾸고 저장한다. 위치가 바뀌었으면 입력을 새 세트의 처음 값으로 채운다([movedInput]).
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
                input = input ?: if (moved) movedInput(state, session) else state.input,
                viewedExercise = state.viewedExercise.takeIf { keepView && it != session.position?.exerciseOrder },
                restOver = false,
                restEnded = null,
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

    private fun initialInput(
        session: WorkoutSession,
        previous: Map<Long, SessionExercise?>,
    ): SetInput = startValues(session, previous)?.toInput() ?: SetInput()

    /**
     * 진행 위치가 바뀐 뒤의 입력(S15P31E101-676 결정 1). 같은 무게 종목 안에서 옮겼고 두 세트의 목표 무게가 같고,
     * 회원이 휠의 무게를 처음 값에서 바꿨으면 그 무게(세트를 끝냈으면 방금 끝낸 무게)를 이어받는다.
     * 바꾸지 않았으면 새 세트의 지난 기록이 덮이지 않게 새 세트의 처음 값([initialInput])을 쓴다. 횟수도 처음 값이다
     */
    private fun movedInput(
        state: WorkoutSessionUiState,
        session: WorkoutSession,
    ): SetInput {
        val initial = initialInput(session, state.previous)
        val from = state.position ?: return initial
        val to = session.position ?: return initial
        val fromWeight =
            state.session
                ?.setAt(from)
                ?.target
                ?.weightKg
        val toWeight = session.setAt(to)?.target?.weightKg
        val carry =
            from.exerciseOrder == to.exerciseOrder &&
                session.exerciseAt(to.exerciseOrder)?.recordType == RecordType.WEIGHT_REPS &&
                fromWeight != null &&
                toWeight != null &&
                fromWeight.compareTo(toWeight) == 0 &&
                validWeight(state.input.weightKg, required = true) &&
                state.session
                    ?.let { initialInput(it, state.previous) }
                    ?.weightKg
                    .sameWeight(state.input.weightKg) == false
        return if (carry) initial.copy(weightKg = state.input.weightKg) else initial
    }

    /** [position] 종목의 남은 세트 중 목표 무게가 [from]인 세트의 이번 운동 목표 무게를 [weight]로 바꾼다. 루틴은 바꾸지 않는다 */
    private fun WorkoutSession.spreadWeight(
        position: SessionPosition,
        from: BigDecimal,
        weight: BigDecimal,
    ): WorkoutSession =
        copy(
            performedExercises =
                performedExercises.map { exercise ->
                    if (exercise.sortOrder != position.exerciseOrder) return@map exercise
                    exercise.copy(
                        sets =
                            exercise.sets.map { set ->
                                val same = set.target.weightKg?.compareTo(from) == 0
                                if (set.status == SetStatus.PENDING && set.setNo != position.setNo && same) {
                                    set.copy(target = set.target.copy(weightKg = weight))
                                } else {
                                    set
                                }
                            },
                    )
                },
        )

    private fun String?.sameWeight(other: String): Boolean {
        val a = this?.toBigDecimalOrNull() ?: return false
        val b = other.toBigDecimalOrNull() ?: return false
        return a.compareTo(b) == 0
    }

    private fun SetInput.toValues(recordType: RecordType?): SetValues =
        SetValues(
            weightKg = if (recordType == RecordType.WEIGHT_REPS) weightKg.toBigDecimal() else null,
            reps = if (recordType != RecordType.DURATION) reps.toInt() else null,
            durationSeconds = if (recordType == RecordType.DURATION) durationSeconds.toInt() else null,
        )

    private fun WorkoutSession.hasPendingPosition(): Boolean = position?.let { setAt(it)?.status == SetStatus.PENDING } == true

    private companion object {
        const val STARTED_ID_KEY = "workout.startedSessionId"
        const val ACTION_HANDLED_KEY = "workout.actionHandled"
        const val WEIGHT_STEP_KEY = "workout.weightStep"

        /** 휴식 끝을 이만큼 지나서 알아챘으면 화면을 떠나 있던 사이 끝난 것으로 본다(W6′-2) */
        val REST_AWAY: Duration = Duration.ofSeconds(2)
    }
}

private fun SetInput.with(
    field: InputField,
    text: String,
): SetInput =
    when (field) {
        InputField.WEIGHT -> copy(weightKg = text)
        InputField.REPS -> copy(reps = text)
        InputField.DURATION -> copy(durationSeconds = text)
    }

private fun SetValues.toInput() =
    SetInput(
        weightKg = weightKg?.toWeightText().orEmpty(),
        reps = reps?.toString().orEmpty(),
        durationSeconds = durationSeconds?.toString().orEmpty(),
    )

/** 지수 표기와 뒤의 0 없이 적는다. 예: 60.0 -> "60", 62.50 -> "62.5" */
internal fun BigDecimal.toWeightText(): String = stripTrailingZeros().toPlainString()

/**
 * 현재 세트를 시작할 값(D36·D51, S15P31E101-676 결정 2). 지난번 같은 종목·같은 세트 번호의 완료 기록([previous], D30)이 있으면
 * 그 실제값이고, 없으면 그 세트의 목표다. 기록 방식이 바뀐 종목이면 지난 기록을 쓰지 않는다. 이번 운동에서 목표가 바뀐 세트
 * (세트 추가로 더한 세트, 앞 세트의 무게를 이어받은 세트)는 바뀐 목표를 쓰고 지난 기록으로 덮지 않는다(리뷰 F1).
 * 운동 중에 더한 종목은 시작 구성이 없으므로 지난 기록을 쓴다. 휠의 처음 값과 휴식의 "다음" 카드가 이 값을 함께 쓴다
 */
internal fun startValues(
    session: WorkoutSession,
    previous: Map<Long, SessionExercise?>,
): SetValues? {
    val position = session.position ?: return null
    val set = session.setAt(position)?.takeIf { it.status == SetStatus.PENDING } ?: return null
    val exercise = session.exerciseAt(position.exerciseOrder)
    val original =
        exercise
            ?.originStartOrder
            ?.let { order -> session.startExercises.find { it.sortOrder == order } }
            ?.sets
            ?.find { it.setNo == set.originStartSetNo }
            ?.target
    val keepTarget = exercise?.originStartOrder != null && (original == null || !original.sameValues(set.target))
    val last =
        exercise
            ?.takeUnless { keepTarget }
            ?.let { previous[it.exerciseId] }
            ?.takeIf { it.recordType == exercise.recordType }
            ?.sets
            ?.find { it.setNo == set.setNo }
            ?.takeIf { it.status == SetStatus.COMPLETED }
            ?.actual
    return last ?: set.target
}

private fun SetValues.sameValues(other: SetValues): Boolean =
    weightKg?.stripTrailingZeros() == other.weightKg?.stripTrailingZeros() &&
        reps == other.reps &&
        durationSeconds == other.durationSeconds
