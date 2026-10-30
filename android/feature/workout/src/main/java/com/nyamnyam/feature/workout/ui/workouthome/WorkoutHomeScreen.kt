package com.nyamnyam.feature.workout.ui.workouthome

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import com.nyamnyam.designsystem.component.KkugiAppBar
import com.nyamnyam.designsystem.component.KkugiButton
import com.nyamnyam.designsystem.component.KkugiButtonSize
import com.nyamnyam.designsystem.component.KkugiButtonVariant
import com.nyamnyam.designsystem.component.KkugiCard
import com.nyamnyam.designsystem.component.KkugiCardStyle
import com.nyamnyam.designsystem.component.KkugiListItem
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.completedCount
import com.nyamnyam.feature.workout.data.model.plannedCount
import java.time.Instant

/**
 * 상태와 콜백만 받는 무상태 화면. ViewModel은 받지 않는다(규칙 screen-no-viewmodel-param).
 * 상태 수집은 [WorkoutHomeRoute]가 맡는다. 다른 feature나 :app이 조립할 공개 Composable이다(ADR-05).
 * 진행 중 세션이 없으면 자유 운동 카드, 있으면 이어 하기·끝내기·취소 카드를 보인다(시안 2판 1-1, S15P31E101-365 시안 1-2, D10·D19).
 */
@Composable
fun WorkoutHomeScreen(
    uiState: WorkoutHomeUiState,
    modifier: Modifier = Modifier,
    onSearchExercises: () -> Unit = {},
    onOpenRoutines: () -> Unit = {},
    onOpenSchedule: () -> Unit = {},
    onStartFree: () -> Unit = {},
    onResumeSession: () -> Unit = {},
    onFinishSession: (clientId: String) -> Unit = {},
    onCancelSession: (clientId: String) -> Unit = {},
    onOpenRecords: () -> Unit = {},
) {
    val spacing = KkugiTheme.spacing
    Column(modifier = modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(spacing.componentDefault)) {
        KkugiAppBar(title = stringResource(R.string.workout_title))
        val active = uiState.activeSession
        KkugiCard(
            style = if (active == null) KkugiCardStyle.Line else KkugiCardStyle.BrandTint,
            modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.globalGutter),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.x2)) {
                Column {
                    Text(
                        text = stringResource(if (active == null) R.string.workout_free_title else R.string.workout_active_title),
                        style = KkugiTheme.typography.t6.copy(fontWeight = FontWeight.Bold),
                    )
                    Text(
                        text =
                            if (active == null) {
                                stringResource(R.string.workout_free_description)
                            } else {
                                stringResource(
                                    R.string.workout_active_summary,
                                    active.source?.routineName ?: stringResource(R.string.workout_free_title),
                                    active.completedCount(),
                                    active.plannedCount(),
                                )
                            },
                        style = KkugiTheme.typography.t3,
                        color = KkugiTheme.colors.fgNeutralMuted,
                    )
                }
                KkugiButton(
                    text = stringResource(if (active == null) R.string.workout_free_start else R.string.workout_resume),
                    onClick = if (active == null) onStartFree else onResumeSession,
                    size = KkugiButtonSize.Medium,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (active != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(spacing.x2)) {
                        KkugiButton(
                            text = stringResource(R.string.session_finish_workout),
                            onClick = { onFinishSession(active.clientId) },
                            size = KkugiButtonSize.Small,
                            variant = KkugiButtonVariant.NeutralWeak,
                            modifier = Modifier.weight(1f),
                        )
                        KkugiButton(
                            text = stringResource(R.string.workout_cancel),
                            onClick = { onCancelSession(active.clientId) },
                            size = KkugiButtonSize.Small,
                            variant = KkugiButtonVariant.NeutralWeak,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        Column {
            KkugiListItem(title = stringResource(R.string.schedule_open), showChevron = true, onClick = onOpenSchedule)
            KkugiListItem(title = stringResource(R.string.routine_list_open), showChevron = true, onClick = onOpenRoutines)
            KkugiListItem(title = stringResource(R.string.exercise_search_open), showChevron = true, onClick = onSearchExercises)
            KkugiListItem(title = stringResource(R.string.record_open), showChevron = true, onClick = onOpenRecords)
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun WorkoutHomeScreenPreview() {
    KkugiTheme {
        WorkoutHomeScreen(uiState = WorkoutHomeUiState())
    }
}

@Preview(showBackground = true)
@Composable
private fun WorkoutHomeActivePreview() {
    KkugiTheme {
        WorkoutHomeScreen(
            uiState =
                WorkoutHomeUiState(
                    activeSession = WorkoutSession("preview", Instant.EPOCH, null, emptyList(), emptyList()),
                ),
        )
    }
}
