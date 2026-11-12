package com.nyamnyam.feature.workout.ui.routinelist

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.component.KkugiAppBar
import com.nyamnyam.designsystem.component.KkugiAppBarTextAction
import com.nyamnyam.designsystem.component.KkugiBottomCta
import com.nyamnyam.designsystem.component.KkugiButton
import com.nyamnyam.designsystem.component.KkugiButtonSize
import com.nyamnyam.designsystem.component.KkugiButtonVariant
import com.nyamnyam.designsystem.component.KkugiCallout
import com.nyamnyam.designsystem.component.KkugiListItem
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.GoalProgress
import com.nyamnyam.feature.workout.data.model.GoalWeek
import com.nyamnyam.feature.workout.data.model.Routine
import com.nyamnyam.feature.workout.data.model.WeeklyGoal
import java.time.LocalDate

/** 상태와 콜백만 받는 무상태 목록 화면(규칙 screen-no-viewmodel-param). 목록은 폰 사본이며 오프라인에서도 보인다(D07) */
@Composable
fun RoutineListScreen(
    uiState: RoutineListUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onOpenRoutine: (Long) -> Unit,
    onCreateRoutine: () -> Unit,
    modifier: Modifier = Modifier,
    onStartRoutine: (Long) -> Unit = {},
    onOpenGoalSheet: () -> Unit = {},
    onRetryGoal: () -> Unit = {},
    onGoalSelected: (Int) -> Unit = {},
    onGoalSave: () -> Unit = {},
    onGoalSheetDismissed: () -> Unit = {},
) {
    val spacing = KkugiTheme.spacing
    Column(modifier = modifier.fillMaxSize()) {
        KkugiAppBar(
            title = stringResource(R.string.routine_list_title),
            onBack = onBack,
            actions = {
                if (!uiState.isRefreshing) KkugiAppBarTextAction(text = stringResource(R.string.exercise_refresh), onClick = onRefresh)
            },
        )
        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
            // 주간 운동 목표와 이번 주 진행(S15P31E101-358 시안 2장)
            item(key = "weekly-goal") {
                WeeklyGoalCard(
                    card = uiState.goal,
                    onOpenSheet = onOpenGoalSheet,
                    onRetry = onRetryGoal,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.globalGutter, vertical = spacing.x2),
                )
            }
            if (uiState.isRefreshing) {
                item { Hint(stringResource(R.string.routine_list_refreshing)) }
            }
            uiState.notice?.let { notice ->
                item {
                    KkugiCallout(
                        text =
                            stringResource(
                                when (notice) {
                                    RoutineListNotice.CONNECTION -> R.string.routine_list_connection_failed
                                    RoutineListNotice.REFRESH_FAILED -> R.string.routine_list_refresh_failed
                                    RoutineListNotice.GONE -> R.string.routine_list_gone
                                    RoutineListNotice.RECOMMEND_SAVED -> R.string.routine_list_recommend_saved
                                    RoutineListNotice.DELETED -> R.string.w_routine_deleted
                                    RoutineListNotice.DELETE_CONNECTION -> R.string.w_routine_delete_offline
                                    RoutineListNotice.DELETE_FAILED -> R.string.w_routine_delete_failed_other
                                },
                            ),
                        modifier = Modifier.padding(horizontal = spacing.globalGutter, vertical = spacing.x2),
                    )
                }
            }
            when {
                uiState.isLoading -> item { Hint(stringResource(R.string.routine_list_loading)) }
                uiState.routines.isEmpty() -> item { Hint(stringResource(R.string.routine_list_empty)) }
                else ->
                    items(uiState.routines, key = { it.id }) { routine ->
                        KkugiListItem(
                            title = routine.name,
                            detail =
                                stringResource(
                                    R.string.routine_list_summary,
                                    routine.exercises.size,
                                    routine.exercises.sumOf { it.targets.size },
                                ),
                            suffix = {
                                // 운동 탭, 내 루틴, 시작의 3탭으로 루틴 운동을 시작한다(REQ-WORKOUT-09, D05)
                                val description = stringResource(R.string.routine_list_start_description, routine.name)
                                KkugiButton(
                                    text = stringResource(R.string.routine_list_start),
                                    onClick = { onStartRoutine(routine.id) },
                                    size = KkugiButtonSize.Small,
                                    variant = KkugiButtonVariant.NeutralWeak,
                                    modifier = Modifier.semantics { contentDescription = description },
                                )
                            },
                            showChevron = true,
                            onClick = { onOpenRoutine(routine.id) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
            }
        }
        KkugiBottomCta {
            KkugiButton(text = stringResource(R.string.routine_create), onClick = onCreateRoutine, modifier = Modifier.weight(1f))
        }
    }
    uiState.goalSheet?.let { sheet ->
        WeeklyGoalSheet(sheet = sheet, onSelect = onGoalSelected, onSave = onGoalSave, onDismiss = onGoalSheetDismissed)
    }
}

@Composable
private fun Hint(text: String) {
    Text(
        text = text,
        style = KkugiTheme.typography.t5,
        color = KkugiTheme.colors.fgNeutralMuted,
        modifier = Modifier.padding(KkugiTheme.spacing.globalGutter),
    )
}

@Preview(showBackground = true)
@Composable
private fun RoutineListPreview() {
    KkugiTheme {
        RoutineListScreen(
            uiState =
                RoutineListUiState(
                    routines = listOf(Routine(1, "상체 A", emptyList()), Routine(2, "하체", emptyList())),
                    isLoading = false,
                    notice = RoutineListNotice.CONNECTION,
                    goal =
                        GoalCard.Loaded(
                            WeeklyGoal(
                                configured = true,
                                thisWeek = GoalWeek(LocalDate.parse("2026-10-26"), 3, firstWeek = false),
                                nextWeek = GoalWeek(LocalDate.parse("2026-11-02"), 4, firstWeek = false),
                                progress = GoalProgress(2, achieved = false),
                            ),
                        ),
                ),
            onBack = {},
            onRefresh = {},
            onOpenRoutine = {},
            onCreateRoutine = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun RoutineListEmptyPreview() {
    KkugiTheme {
        RoutineListScreen(RoutineListUiState(isLoading = false), onBack = {}, onRefresh = {}, onOpenRoutine = {}, onCreateRoutine = {})
    }
}
