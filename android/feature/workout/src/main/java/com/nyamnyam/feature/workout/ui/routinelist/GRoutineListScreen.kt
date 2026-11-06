package com.nyamnyam.feature.workout.ui.routinelist

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.component.KkugiBottomCta
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCallout
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GSheet
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.ui.g.GWorkoutListItem

/** 상태와 콜백만 받는 무상태 목록 화면(규칙 screen-no-viewmodel-param). 목록은 폰 사본이며 오프라인에서도 보인다(D07) */
@Composable
fun GRoutineListScreen(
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
    onOpenRecommend: () -> Unit = {},
    onRecommendPromptAccept: () -> Unit = {},
    onRecommendPromptDismiss: () -> Unit = {},
) {
    val spacing = GTheme.spacing
    Column(modifier = modifier.fillMaxSize().background(GTheme.colors.background)) {
        GAppBar(
            title = stringResource(R.string.routine_list_title),
            onBack = onBack,
            action = {
                if (!uiState.isRefreshing) {
                    GButton(
                        text = stringResource(R.string.exercise_refresh),
                        onClick = onRefresh,
                    )
                }
            },
        )
        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
            // 주간 운동 목표와 이번 주 진행(S15P31E101-358 시안 2장)
            item(key = "weekly-goal") {
                GWeeklyGoalCard(
                    card = uiState.goal,
                    onOpenSheet = onOpenGoalSheet,
                    onRetry = onRetryGoal,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.gutter, vertical = spacing.small),
                )
            }
            if (uiState.isRefreshing) {
                item { gHint(stringResource(R.string.routine_list_refreshing)) }
            }
            uiState.notice?.let { notice ->
                item {
                    GCallout(
                        text =
                            stringResource(
                                when (notice) {
                                    RoutineListNotice.CONNECTION -> R.string.routine_list_connection_failed
                                    RoutineListNotice.REFRESH_FAILED -> R.string.routine_list_refresh_failed
                                    RoutineListNotice.GONE -> R.string.routine_list_gone
                                    RoutineListNotice.RECOMMEND_SAVED -> R.string.routine_list_recommend_saved
                                },
                            ),
                        modifier = Modifier.padding(horizontal = spacing.gutter, vertical = spacing.small),
                    )
                }
            }
            when {
                uiState.isLoading -> item { gHint(stringResource(R.string.routine_list_loading)) }
                uiState.routines.isEmpty() -> item { gHint(stringResource(R.string.routine_list_empty)) }
                else ->
                    items(uiState.routines, key = { it.id }) { routine ->
                        GWorkoutListItem(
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
                                GButton(
                                    text = stringResource(R.string.routine_list_start),
                                    onClick = { onStartRoutine(routine.id) },
                                    modifier = Modifier.semantics { contentDescription = description },
                                    tone = GButtonTone.Neutral,
                                )
                            },
                            showChevron = true,
                            onClick = { onOpenRoutine(routine.id) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
            }
            // 목표를 읽은 뒤에만 보인다. 목표가 없으면 목표 시트를 먼저 연다(S15P31E101-490)
            if (uiState.goal is GoalCard.Loaded) {
                item(key = "recommend") {
                    GWorkoutListItem(
                        title = stringResource(R.string.routine_recommend_open),
                        prefix = { GIcon("bolt", null, tint = GTheme.colors.primaryInk) },
                        showChevron = true,
                        onClick = onOpenRecommend,
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }
        }
        KkugiBottomCta {
            GButton(
                text = stringResource(R.string.routine_create),
                onClick = onCreateRoutine,
                modifier = Modifier.weight(1f),
                tone = GButtonTone.Dark,
            )
        }
    }
    uiState.goalSheet?.let { sheet ->
        WeeklyGoalSheet(sheet = sheet, onSelect = onGoalSelected, onSave = onGoalSave, onDismiss = onGoalSheetDismissed)
    }
    uiState.recommendPrompt?.let { times ->
        GSheet(onDismiss = onRecommendPromptDismiss, title = stringResource(R.string.routine_recommend_prompt_title, times)) {
            GText(stringResource(R.string.routine_recommend_prompt_body), color = GTheme.colors.muted)
            Row(horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small)) {
                GButton(
                    stringResource(R.string.routine_recommend_prompt_later),
                    onRecommendPromptDismiss,
                    Modifier.weight(1f),
                    tone = GButtonTone.Neutral,
                )
                GButton(stringResource(R.string.routine_recommend_prompt_accept), onRecommendPromptAccept, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun gHint(text: String) {
    Text(
        text = text,
        style = GTheme.typography.body,
        color = GTheme.colors.muted,
        modifier = Modifier.padding(GTheme.spacing.gutter),
    )
}
