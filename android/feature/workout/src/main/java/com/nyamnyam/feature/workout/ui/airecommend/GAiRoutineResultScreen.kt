package com.nyamnyam.feature.workout.ui.airecommend

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GCallout
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GConfirmDialog
import com.nyamnyam.designsystem.g.GLoadingState
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.ui.routinerecommend.ExerciseActionSheet
import com.nyamnyam.feature.workout.ui.routinerecommend.HintFoot
import com.nyamnyam.feature.workout.ui.routinerecommend.ImportButton
import com.nyamnyam.feature.workout.ui.routinerecommend.InfoIcon
import com.nyamnyam.feature.workout.ui.routinerecommend.PickHeading
import com.nyamnyam.feature.workout.ui.routinerecommend.RecommendFailContent
import com.nyamnyam.feature.workout.ui.routinerecommend.RecommendNotice
import com.nyamnyam.feature.workout.ui.routinerecommend.RecommendRoutineCard

/** AI 추천 결과 화면의 콜백. 기본값은 아무것도 하지 않는다 */
data class AiRoutineResultActions(
    val onBack: () -> Unit = {},
    val onToggleRoutine: (Int) -> Unit = {},
    val onExerciseClick: (Int, Int) -> Unit = { _, _ -> },
    val onSheetDismissed: () -> Unit = {},
    val onSwapExercise: (Int, Int) -> Unit = { _, _ -> },
    val onRemoveExercise: (Int, Int) -> Unit = { _, _ -> },
    val onRetry: () -> Unit = {},
    val onOpenRoutines: () -> Unit = {},
    val onCreateRoutine: () -> Unit = {},
    val onRetakeSurvey: () -> Unit = {},
    val onSave: () -> Unit = {},
    val onLeaveConfirm: () -> Unit = {},
    val onLeaveDismiss: () -> Unit = {},
)

/**
 * AI 추천 결과 화면(REQ-WORKOUT-01·32, 시안 화면 설계 2 W52). 위 오른쪽 "다시 받기"는 설문으로 돌아간다.
 * 통증을 골랐으면 맨 위에 의료진 지시를 먼저 따르라는 진한 띠를 고정으로 두고, 꾸기 말풍선(AI 설명 문장)을 보인다.
 * 머리말 "가져올 루틴을 골라요"·루틴 카드·종목 칩·바꾸기·빼기 시트·"루틴 N개 가져오기"는 규칙 추천(W43·W44)과 같다.
 * 가져오면 이 화면과 규칙 추천을 닫고, 추천을 연 화면이 알림을 띄운다.
 */
@Composable
fun GAiRoutineResultScreen(
    uiState: AiRoutineResultUiState,
    actions: AiRoutineResultActions,
    modifier: Modifier = Modifier,
) {
    when {
        uiState.loadFailed ->
            RecommendFailContent(
                title = stringResource(R.string.w_rec_fail_title),
                body = stringResource(R.string.w_rec_ai_result_fail_body),
                primaryLabel = stringResource(R.string.w_rec_retry),
                onPrimary = actions.onRetry,
                onBack = actions.onBack,
                secondaryLabel = stringResource(R.string.w_rec_ai_result_retake),
                onSecondary = actions.onRetakeSurvey,
                modifier = modifier,
            )
        uiState.notice == RecommendNotice.SAVE_FAILED ->
            RecommendFailContent(
                title = stringResource(R.string.w_rec_save_failed_title),
                body = stringResource(R.string.w_rec_save_failed_body),
                primaryLabel = stringResource(R.string.w_rec_retry),
                onPrimary = actions.onSave,
                onBack = actions.onBack,
                secondaryLabel = stringResource(R.string.w_rec_manual),
                onSecondary = actions.onCreateRoutine,
                modifier = modifier,
            )
        uiState.notice == RecommendNotice.SAVE_UNKNOWN ->
            RecommendFailContent(
                title = stringResource(R.string.w_rec_save_unknown_title),
                body = stringResource(R.string.w_rec_save_unknown_body),
                primaryLabel = stringResource(R.string.w_rec_open_routines),
                onPrimary = actions.onOpenRoutines,
                onBack = actions.onBack,
                modifier = modifier,
            )
        else -> Result(uiState, actions, modifier)
    }
    val sheet = uiState.exerciseSheet
    val sheetRoutine = sheet?.let { uiState.routines.getOrNull(it.routineIndex) }
    if (sheet != null && sheetRoutine != null) {
        ExerciseActionSheet(
            routine = sheetRoutine,
            exerciseIndex = sheet.exerciseIndex,
            onSwap = { actions.onSwapExercise(sheet.routineIndex, sheet.exerciseIndex) },
            onRemove = { actions.onRemoveExercise(sheet.routineIndex, sheet.exerciseIndex) },
            onDismiss = actions.onSheetDismissed,
        )
    }
    uiState.leaveConfirm?.let { LeaveConfirmDialog(it, actions) }
}

/** 결과가 사라지고 이번 주 횟수가 돌아오지 않는다고 묻는다(S15P31E101-733). 뒤로와 "다시 받기"는 문구가 다르다 */
@Composable
private fun LeaveConfirmDialog(
    reason: AiResultLeave,
    actions: AiRoutineResultActions,
) {
    val retake = reason == AiResultLeave.RETAKE
    GConfirmDialog(
        title =
            stringResource(if (retake) R.string.w_rec_ai_result_retake_confirm_title else R.string.w_rec_ai_result_leave_title),
        message =
            stringResource(if (retake) R.string.w_rec_ai_result_retake_confirm_body else R.string.w_rec_ai_result_leave_body),
        confirmLabel =
            stringResource(if (retake) R.string.w_rec_ai_result_retake_confirm else R.string.w_rec_ai_result_leave_confirm),
        onConfirm = actions.onLeaveConfirm,
        dismissLabel = stringResource(R.string.w_rec_ai_result_leave_stay),
        onDismiss = actions.onLeaveDismiss,
    )
}

@Composable
private fun Result(
    uiState: AiRoutineResultUiState,
    actions: AiRoutineResultActions,
    modifier: Modifier,
) {
    val gutter = GTheme.spacing.gutter
    Box(modifier.fillMaxSize().background(GTheme.colors.background)) {
        Column(Modifier.fillMaxSize()) {
            GAppBar(
                title = stringResource(R.string.w_rec_ai_result_title),
                onBack = actions.onBack,
                action = { RetakeLink(enabled = !uiState.isSaving, onClick = actions.onRetakeSurvey) },
            )
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = gutter, end = gutter, top = 9.dp, bottom = AI_FOOT_SPACE.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                if (uiState.isLoading) {
                    item(key = "loading") { GLoadingState(message = stringResource(R.string.routine_recommend_loading)) }
                } else {
                    if (uiState.needsMedicalNotice) item(key = "medical") { MedicalNotice() }
                    uiState.comment?.let { comment -> item(key = "comment") { Comment(comment) } }
                    if (uiState.notice == RecommendNotice.RELOADED) {
                        item(key = "notice") { GCallout(stringResource(R.string.routine_recommend_reloaded), Modifier.fillMaxWidth()) }
                    }
                    item(key = "section") { PickHeading(Modifier.padding(top = 4.dp)) }
                    itemsIndexed(uiState.routines, key = { _, routine -> routine.key }) { index, routine ->
                        RecommendRoutineCard(
                            routine = routine,
                            enabled = !uiState.isSaving,
                            onToggle = { actions.onToggleRoutine(index) },
                            onExerciseClick = { actions.onExerciseClick(index, it) },
                        )
                    }
                }
            }
        }
        // 시안 `aiRes` 아래: 남은 횟수(`.t4` 가운데)와 저장 단추를 세로로 쌓는다
        HintFoot(
            uiState.remainingCount?.let { stringResource(R.string.w_rec_ai_result_remaining, it) },
            Modifier.align(Alignment.BottomCenter),
        ) {
            ImportButton(uiState.selectedCount, uiState.canSave, actions.onSave, Modifier.fillMaxWidth())
        }
    }
}

/** 위 오른쪽 `.tbtn` "다시 받기": 12.5px 600 #2E6DB4. 설문(W48)으로 돌아간다 */
@Composable
private fun RetakeLink(
    enabled: Boolean,
    onClick: () -> Unit,
) {
    GText(
        stringResource(R.string.w_rec_ai_result_retake),
        Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        style = GTheme.typography.chip,
        color = if (enabled) GTheme.colors.primaryInk else GTheme.colors.disabled,
        maxLines = 1,
    )
}

/** 고정 의료 안내(REQ-WORKOUT-01): 진한 띠(#26292E), 흰 `info` 16과 12px 글자. 치료·재활·진단을 말하지 않는다 */
@Composable
private fun MedicalNotice() {
    Row(
        Modifier
            .fillMaxWidth()
            .background(GTheme.colors.ink, RoundedCornerShape(18.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(InfoIcon, null, Modifier.padding(top = 1.dp).size(16.dp), tint = GTheme.colors.surface)
        GText(
            stringResource(R.string.w_rec_ai_result_medical),
            Modifier.weight(1f),
            style = GTheme.typography.body.copy(fontSize = 12.sp, lineHeight = 1.5.em),
            color = GTheme.colors.surface,
        )
    }
}

/** `say`: 꾸기 `laptop` 40과 흰 말풍선(`.bub`, 12.5px, 줄 높이 1.5). AI 설명 문장이며 다시 보기에서는 없다 */
@Composable
private fun Comment(comment: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
        GCharacter("laptop", Modifier.size(40.dp), contentDescription = null)
        GText(
            comment,
            Modifier
                .weight(1f)
                .background(GTheme.colors.surface, RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            style = GTheme.typography.bubble.copy(lineHeight = 1.5.em),
        )
    }
}

/** 아래 고정 영역(위 26 + 안내 한 줄 + 6 + 단추 52 + 26)에 가리지 않는 여백 */
private const val AI_FOOT_SPACE = 130
