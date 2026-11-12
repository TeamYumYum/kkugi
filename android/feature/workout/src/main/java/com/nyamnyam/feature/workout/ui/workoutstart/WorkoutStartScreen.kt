package com.nyamnyam.feature.workout.ui.workoutstart

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GErrorState
import com.nyamnyam.designsystem.g.GLoadingState
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.ui.workouthome.FButton
import com.nyamnyam.feature.workout.ui.workouthome.StartPill
import com.nyamnyam.feature.workout.ui.workouthome.TabCard
import com.nyamnyam.feature.workout.ui.workouthome.TabSection
import com.nyamnyam.feature.workout.ui.workouthome.TodayTile
import com.nyamnyam.feature.workout.ui.workouthome.elapsedMinutes
import com.nyamnyam.feature.workout.ui.workouthome.startClockText
import com.nyamnyam.feature.workout.ui.workouthome.t3
import com.nyamnyam.feature.workout.ui.workouthome.t4
import com.nyamnyam.feature.workout.ui.workouthome.tabText
import java.time.Instant

/**
 * 운동 시작 화면의 콜백 묶음. 화면은 상태와 이 콜백만 받는다(규칙 screen-no-viewmodel-param)
 *
 * @property onSaveAndStart W27 "저장하고 … 시작". 진행 중 세션 ID와 이어서 시작할 운동을 넘긴다
 * @property onDiscardAndStart W27 "버리고 … 시작"
 */
data class WorkoutStartActions(
    val onBack: () -> Unit = {},
    val onStartRoutine: (Long) -> Unit = {},
    val onStartSchedule: (Long) -> Unit = {},
    val onStartFree: () -> Unit = {},
    val onCreateRoutine: () -> Unit = {},
    val onResumeSession: () -> Unit = {},
    val onSaveAndStart: (clientId: String, next: PendingStart) -> Unit = { _, _ -> },
    val onDiscardAndStart: (clientId: String, next: PendingStart) -> Unit = { _, _ -> },
    val onRetry: () -> Unit = {},
)

/**
 * 운동 시작 화면. 운동 탭에서 들어와 오늘 일정, 저장한 루틴, 빈 운동 중에서 고른다. 시안에 없는 화면이라
 * 운동 탭 W1′-1의 "오늘" 카드와 같은 모양(꾸기 안내 줄, 루틴마다 "시작 ▶", 아래 "빈 운동으로 시작")으로 그린다.
 * 진행 중 운동이 있으면 맨 위에 진행 중 줄을 두고, 다른 운동의 "시작"은 W27 시트를 연다. 같은 운동이면 그 운동으로 돌아간다(D48).
 *
 * @param now 진행 중 줄과 W27의 "운동 N분째"를 계산할 현재 시각. Route가 분마다 바꿔 넘긴다
 */
@Composable
fun WorkoutStartScreen(
    uiState: WorkoutStartUiState,
    actions: WorkoutStartActions,
    now: Instant,
    modifier: Modifier = Modifier,
) {
    // W27을 연 새 운동. 이름은 매번 지금 목록에서 찾는다
    var pendingCode by rememberSaveable { mutableStateOf<String?>(null) }
    val start: (PendingStart) -> Unit = { next ->
        val active = uiState.active
        when {
            active == null || active.isSame(next) -> next.open(actions, resume = active != null)
            else -> pendingCode = next.encode()
        }
    }
    Column(modifier.fillMaxSize().background(GTheme.colors.background)) {
        GAppBar(
            title = stringResource(R.string.workout_start_title),
            onBack = actions.onBack,
            modifier = Modifier.padding(horizontal = GTheme.spacing.gutter),
        )
        val body = Modifier.weight(1f).fillMaxWidth()
        when {
            uiState.loadFailed ->
                Box(body) {
                    GErrorState(
                        onRetry = actions.onRetry,
                        modifier = Modifier.align(Alignment.Center),
                        title = stringResource(R.string.workout_start_load_failed),
                    )
                }
            uiState.isLoading -> Box(body) { GLoadingState(Modifier.align(Alignment.Center), message = null) }
            else -> Choices(uiState, actions, now, start, body)
        }
    }
    val active = uiState.active
    val next = PendingStart.decode(pendingCode)
    if (active != null && next != null) {
        SecondWorkoutSheet(
            active = active,
            newName = next.name(uiState) ?: stringResource(R.string.w_tab_free_name),
            now = now,
            onResume = actions.onResumeSession,
            onSaveAndStart = { actions.onSaveAndStart(active.clientId, next) },
            onDiscardAndStart = { actions.onDiscardAndStart(active.clientId, next) },
            onDismiss = { pendingCode = null },
        )
    }
}

@Composable
private fun Choices(
    state: WorkoutStartUiState,
    actions: WorkoutStartActions,
    now: Instant,
    start: (PendingStart) -> Unit,
    modifier: Modifier,
) {
    Column(
        modifier
            .verticalScroll(rememberScrollState())
            .padding(start = GTheme.spacing.gutter, end = GTheme.spacing.gutter, top = 6.dp, bottom = GTheme.spacing.gap),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        var number = 1
        state.active?.let { active ->
            TabSection(sectionNo(number++), stringResource(R.string.workout_home_section_active))
            ActiveRow(active, now, actions.onResumeSession)
        }
        state.todaySchedule?.let { schedule ->
            TabSection(sectionNo(number++), stringResource(R.string.workout_start_today))
            TabCard {
                RoutineRow(
                    name = schedule.name,
                    detail =
                        if (schedule.estimatedMinutes > 0) {
                            stringResource(R.string.workout_start_schedule_summary, schedule.totalExercises, schedule.estimatedMinutes)
                        } else {
                            stringResource(R.string.workout_start_schedule_summary_short, schedule.totalExercises)
                        },
                    divider = false,
                    onStart = { start(PendingStart.Schedule(schedule.scheduleId)) },
                )
            }
        }
        TabSection(
            sectionNo(number),
            stringResource(R.string.w_tab_my_routines),
            stringResource(R.string.w_tab_routine_count, state.routines.size).takeIf { state.routines.isNotEmpty() },
        )
        TabCard {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                GCharacter("f-calm", Modifier.size(34.dp), contentDescription = null)
                GText(
                    stringResource(if (state.routines.isEmpty()) R.string.w_tab_start_empty else R.string.w_tab_start_guide),
                    Modifier.weight(1f),
                    style = t3(),
                    color = GTheme.colors.subtleText,
                )
            }
            state.routines.forEach { routine ->
                RoutineRow(
                    name = routine.name,
                    detail = stringResource(R.string.workout_start_routine_summary, routine.exerciseCount, routine.setCount),
                    divider = true,
                    onStart = { start(PendingStart.Routine(routine.id)) },
                )
            }
            if (state.routines.isEmpty()) {
                FButton(stringResource(R.string.workout_start_create_routine), actions.onCreateRoutine, small = true)
            }
            FButton(stringResource(R.string.w_tab_free_start), { start(PendingStart.Free) }, small = true)
        }
    }
}

/** W1′-1의 루틴 줄: 높이 40, 위 1px 선, 이름 14px 700과 `.t4` 요약, 오른쪽 "시작 ▶" */
@Composable
internal fun RoutineRow(
    name: String,
    detail: String,
    divider: Boolean,
    onStart: () -> Unit,
) {
    Column {
        if (divider) Box(Modifier.fillMaxWidth().height(1.dp).background(GTheme.colors.line))
        Row(
            Modifier.fillMaxWidth().heightIn(min = 40.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                GText(name, style = tabText(14f, FontWeight.Bold), maxLines = 1)
                Spacer(Modifier.size(4.dp))
                GText(detail, style = t4(), color = GTheme.colors.muted, maxLines = 1)
            }
            StartPill(
                stringResource(R.string.workout_start_action),
                stringResource(R.string.workout_start_action_description, name),
                onStart,
            )
        }
    }
}

/** 진행 중 운동 줄: 이름, "오후 7:02 시작 · 운동 18분째 · 끝낸 세트 2개", 오른쪽 "돌아가기 ▶" */
@Composable
private fun ActiveRow(
    active: TodayTile.Active,
    now: Instant,
    onResume: () -> Unit,
) {
    val name = active.routineName ?: stringResource(R.string.workout_free_title)
    TabCard(color = GTheme.colors.primarySoft, shadow = false) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                GText(name, style = tabText(14f, FontWeight.Bold), maxLines = 1)
                GText(
                    stringResource(
                        R.string.workout_start_active_detail,
                        active.startedAt.startClockText(),
                        elapsedMinutes(active.startedAt, now),
                        active.completedSets,
                    ),
                    style = t4(),
                    color = GTheme.colors.muted,
                )
            }
            StartPill(stringResource(R.string.workout_home_resume), stringResource(R.string.workout_home_resume), onResume)
        }
    }
}

private fun sectionNo(number: Int) = "%02d".format(number)

/** 진행 중 운동과 같은 운동인지. 같은 일정, 또는 일정 없이 같은 루틴이면 W27 없이 그 운동으로 돌아간다(D48) */
internal fun TodayTile.Active.isSame(next: PendingStart): Boolean =
    when (next) {
        is PendingStart.Schedule -> scheduleId == next.scheduleId
        is PendingStart.Routine -> scheduleId == null && routineId == next.routineId
        PendingStart.Free -> false
    }

private fun PendingStart.open(
    actions: WorkoutStartActions,
    resume: Boolean,
) {
    if (resume) {
        actions.onResumeSession()
        return
    }
    when (this) {
        is PendingStart.Routine -> actions.onStartRoutine(routineId)
        is PendingStart.Schedule -> actions.onStartSchedule(scheduleId)
        PendingStart.Free -> actions.onStartFree()
    }
}

private fun PendingStart.name(state: WorkoutStartUiState): String? =
    when (this) {
        is PendingStart.Routine -> state.routines.find { it.id == routineId }?.name
        is PendingStart.Schedule -> state.todaySchedule?.takeIf { it.scheduleId == scheduleId }?.name
        PendingStart.Free -> null
    }
