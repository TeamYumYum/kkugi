package com.nyamnyam.feature.workout.ui.airecommend

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.component.KkugiBottomCta
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GErrorState
import com.nyamnyam.designsystem.g.GLoadingState
import com.nyamnyam.designsystem.g.GSpeechBubble
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.ui.routinerecommend.Notice
import com.nyamnyam.feature.workout.ui.routinerecommend.RoutineCard

/** AI 추천 결과 화면(시안 4, 결정 9). 카드는 규칙 추천 화면의 컴포저블을 그대로 쓴다 */
@Composable
fun GAiRoutineResultScreen(
    uiState: AiRoutineResultUiState,
    onBack: () -> Unit,
    onExpand: (Int) -> Unit,
    onToggleRoutine: (Int) -> Unit,
    onSwapExercise: (Int, Int) -> Unit,
    onRemoveExercise: (Int, Int) -> Unit,
    onRestoreExercise: (Int, Int) -> Unit,
    onRetry: () -> Unit,
    onOpenRoutines: () -> Unit,
    onRetakeSurvey: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = GTheme.spacing
    val inset = Modifier.padding(horizontal = spacing.gutter)
    Column(modifier.fillMaxSize().background(GTheme.colors.background)) {
        GAppBar(title = stringResource(R.string.ai_result_title), onBack = onBack)
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing.gap)) {
            when {
                uiState.isLoading -> item(key = "loading") { GLoadingState(message = stringResource(R.string.routine_recommend_loading)) }
                uiState.loadFailed ->
                    item(key = "error") {
                        GErrorState(
                            onRetry = onRetry,
                            title = stringResource(R.string.ai_result_load_failed_title),
                            message = stringResource(R.string.ai_result_load_failed_message),
                            retryLabel = stringResource(R.string.routine_recommend_retry),
                            secondaryLabel = stringResource(R.string.ai_result_retake),
                            onSecondary = onRetakeSurvey,
                        )
                    }
                else -> {
                    item(key = "heading") { Heading(uiState.remainingCount, inset) }
                    if (uiState.needsMedicalNotice) item(key = "medical") { MedicalNotice(inset) }
                    uiState.comment?.let { comment -> item(key = "comment") { GSpeechBubble(comment, inset.fillMaxWidth()) } }
                    uiState.notice?.let { notice -> item(key = "notice") { Notice(notice, onOpenRoutines, inset) } }
                    itemsIndexed(uiState.routines, key = { _, routine -> routine.key }) { index, routine ->
                        RoutineCard(
                            routine = routine,
                            expanded = uiState.expandedIndex == index,
                            enabled = !uiState.isSaving,
                            onExpand = { onExpand(index) },
                            onToggle = { onToggleRoutine(index) },
                            onSwap = { onSwapExercise(index, it) },
                            onRemove = { onRemoveExercise(index, it) },
                            onRestore = { onRestoreExercise(index, it) },
                            modifier = inset,
                        )
                    }
                    item(key = "guide") {
                        GText(
                            stringResource(R.string.ai_result_guide),
                            inset.padding(vertical = spacing.small),
                            style = GTheme.typography.caption,
                            color = GTheme.colors.muted,
                        )
                    }
                    item(key = "retake") {
                        GButton(
                            stringResource(R.string.ai_result_retake),
                            onRetakeSurvey,
                            inset.fillMaxWidth(),
                            enabled = !uiState.isSaving,
                            tone = GButtonTone.Outline,
                        )
                    }
                }
            }
        }
        KkugiBottomCta {
            GButton(
                text =
                    if (uiState.selectedCount > 0) {
                        stringResource(R.string.routine_recommend_save, uiState.selectedCount)
                    } else {
                        stringResource(R.string.routine_recommend_save_none)
                    },
                onClick = onSave,
                modifier = Modifier.weight(1f),
                enabled = uiState.canSave,
                tone = GButtonTone.Dark,
            )
        }
    }
}

@Composable
private fun Heading(
    remainingCount: Int?,
    modifier: Modifier,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        GCharacter("front", Modifier.size(GTheme.spacing.characterSmall), contentDescription = null)
        Column(Modifier.weight(1f)) {
            GText(stringResource(R.string.ai_result_heading), style = GTheme.typography.title)
            if (remainingCount != null) GText(stringResource(R.string.ai_result_remaining, remainingCount), color = GTheme.colors.muted)
        }
    }
}

/** 고정 의료 안내(REQ-WORKOUT-01). 치료·재활·진단을 말하지 않는다 */
@Composable
private fun MedicalNotice(modifier: Modifier) {
    GText(
        stringResource(R.string.ai_result_medical_notice),
        modifier
            .fillMaxWidth()
            .background(GTheme.colors.trophySoft, RoundedCornerShape(GTheme.radius.field))
            .padding(12.dp),
        color = GTheme.colors.text,
    )
}
