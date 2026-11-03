package com.nyamnyam.feature.workout.ui.workouthome

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GGridBackground
import com.nyamnyam.designsystem.g.GIconButton
import com.nyamnyam.designsystem.g.GSectionHeading
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.SCHEDULE_ZONE
import com.nyamnyam.feature.workout.data.model.ScheduleStatus
import com.nyamnyam.feature.workout.data.model.completedCount
import com.nyamnyam.feature.workout.data.model.plannedCount
import com.nyamnyam.feature.workout.data.model.status
import com.nyamnyam.feature.workout.ui.g.GWorkoutListItem
import java.time.LocalDate

@Composable
internal fun GWorkoutHomeScreen(
    uiState: WorkoutHomeUiState,
    overview: GWorkoutOverview,
    modifier: Modifier = Modifier,
    onSearchExercises: () -> Unit = {},
    onOpenRoutines: () -> Unit = {},
    onOpenSchedule: () -> Unit = {},
    onStartFree: () -> Unit = {},
    onResumeSession: () -> Unit = {},
    onFinishSession: (String) -> Unit = {},
    onCancelSession: (String) -> Unit = {},
    onOpenRecords: () -> Unit = {},
    onCreateRoutine: () -> Unit = {},
    onOpenRoutine: (Long) -> Unit = {},
    onStartSchedule: (Long) -> Unit = {},
) {
    Column(
        modifier.fillMaxSize().background(GTheme.colors.background).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
    ) {
        GAppBar(stringResource(R.string.workout_title), action = {
            GIconButton("cal", stringResource(R.string.schedule_open), onOpenSchedule)
        })
        GCard(Modifier.fillMaxWidth().padding(horizontal = GTheme.spacing.gutter)) {
            val goal = overview.goal
            val count = goal?.progress?.countedCount
            val target = goal?.thisWeek?.targetCount
            if (count != null && target != null) {
                GText(stringResource(R.string.g_workout_week_count, count, target), style = GTheme.typography.section)
            } else {
                GText(stringResource(R.string.g_workout_week_unknown), color = GTheme.colors.muted)
            }
            overview.streak?.let { GText(stringResource(R.string.g_workout_streak, it.currentWeeks), color = GTheme.colors.pink) }
        }
        val active = uiState.activeSession
        val today = LocalDate.now(SCHEDULE_ZONE)

        fun status(item: com.nyamnyam.feature.workout.data.model.WorkoutSchedule) =
            item.status(
                overview.scheduleSessions.find {
                    it.source?.scheduleId ==
                        item.id
                },
                today,
            )
        val scheduled = overview.todaySchedules.firstOrNull { status(it) == ScheduleStatus.PLANNED && it.routineId != null }
        val routine = scheduled?.let { item -> overview.routines.find { it.id == item.routineId } }
        GGridBackground(Modifier.fillMaxWidth().padding(horizontal = GTheme.spacing.gutter)) {
            Column(Modifier.padding(GTheme.spacing.medium), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GCharacter("hiking", Modifier.size(80.dp), contentDescription = null)
                GText(
                    active?.source?.routineName ?: if (active != null) {
                        stringResource(R.string.workout_free_title)
                    } else {
                        routine?.name ?: stringResource(R.string.workout_free_title)
                    },
                    style = GTheme.typography.title,
                )
                if (active != null) {
                    GText(
                        stringResource(
                            R.string.workout_active_summary,
                            active.source?.routineName ?: stringResource(R.string.workout_free_title),
                            active.completedCount(),
                            active.plannedCount(),
                        ),
                    )
                } else if (routine != null) {
                    GText(stringResource(R.string.g_workout_today_exercises, routine.exercises.size))
                }
                GButton(
                    stringResource(
                        when {
                            active != null -> R.string.workout_resume
                            routine != null -> R.string.g_workout_schedule_start
                            else -> R.string.workout_free_start
                        },
                    ),
                    onClick =
                        when {
                            active != null -> onResumeSession
                            scheduled != null && routine != null -> ({ onStartSchedule(scheduled.id) })
                            else -> onStartFree
                        },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (active != null) {
                    GButton(stringResource(R.string.session_finish_workout), {
                        onFinishSession(active.clientId)
                    }, Modifier.fillMaxWidth(), tone = GButtonTone.Neutral)
                    GButton(
                        stringResource(R.string.workout_cancel),
                        { onCancelSession(active.clientId) },
                        Modifier.fillMaxWidth(),
                        tone = GButtonTone.Outline,
                    )
                }
            }
        }
        GSectionHeading(stringResource(R.string.routine_list_open), Modifier.padding(horizontal = GTheme.spacing.gutter), trailing = {
            GIconButton("plus", stringResource(R.string.routine_create), onCreateRoutine)
        })
        overview.routines.forEach { routineItem ->
            GWorkoutListItem(
                routineItem.name,
                detail =
                    stringResource(
                        R.string.routine_list_summary,
                        routineItem.exercises.size,
                        routineItem.exercises.sumOf { it.targets.size },
                    ),
                onClick = { onOpenRoutine(routineItem.id) },
                showChevron = true,
            )
        }
        if (overview.routinesLoaded && overview.routines.isEmpty()) {
            GText(
                stringResource(R.string.routine_list_empty),
                Modifier.padding(horizontal = GTheme.spacing.gutter),
                color = GTheme.colors.muted,
            )
        }
        if (overview.schedulesLoaded) {
            GSectionHeading(stringResource(R.string.g_workout_today), Modifier.padding(horizontal = GTheme.spacing.gutter))
            overview.todaySchedules.forEach { item ->
                GWorkoutListItem(
                    overview.routines.find { it.id == item.routineId }?.name ?: stringResource(R.string.schedule_routine_missing),
                    detail =
                        stringResource(
                            when (status(item)) {
                                ScheduleStatus.COMPLETED -> R.string.g_workout_schedule_done
                                ScheduleStatus.IN_PROGRESS -> R.string.workout_active_title
                                else -> R.string.g_workout_schedule_planned
                            },
                        ),
                    onClick = onOpenSchedule,
                )
            }
        }
        GWorkoutListItem(stringResource(R.string.routine_list_open), onClick = onOpenRoutines, showChevron = true)
        GWorkoutListItem(stringResource(R.string.schedule_open), onClick = onOpenSchedule, showChevron = true)
        GWorkoutListItem(stringResource(R.string.exercise_search_open), onClick = onSearchExercises, showChevron = true)
        GWorkoutListItem(stringResource(R.string.record_open), onClick = onOpenRecords, showChevron = true)
        if (active == null && routine != null) {
            GButton(
                stringResource(R.string.workout_free_start),
                onStartFree,
                Modifier.fillMaxWidth().padding(GTheme.spacing.gutter),
                tone = GButtonTone.Outline,
            )
        }
    }
}
