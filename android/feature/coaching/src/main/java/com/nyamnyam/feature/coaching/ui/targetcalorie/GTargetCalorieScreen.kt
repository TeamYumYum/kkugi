package com.nyamnyam.feature.coaching.ui.targetcalorie

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GSectionHeading
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTextField
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.coaching.data.model.TargetBasis
import com.nyamnyam.feature.coaching.data.model.TargetCalorie

/** 화면이 ViewModel에 넘기는 동작. */
data class TargetCalorieActions(
    val onBack: () -> Unit,
    val onRetryLoad: () -> Unit,
    val onInputChange: (String) -> Unit,
    val onSave: () -> Unit,
    val onRecalculate: () -> Unit,
    val onDismissRecalc: () -> Unit = {},
)

/** 목표 칼로리 화면(S15P31E101-500). 홈 칼로리 카드에서 들어온다. 지금 목표, 근거, 다시 계산, 직접 정하기를 차례로 보인다. */
@Composable
fun GTargetCalorieScreen(
    uiState: TargetCalorieUiState,
    actions: TargetCalorieActions,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    // 스낵바는 스크롤과 상관없이 화면 아래(키보드 위)에 겹쳐 둔다. 아래쪽 버튼을 눌러도 안내가 보이게 하기 위해서다(리뷰 U2)
    Box(
        modifier
            .fillMaxSize()
            .background(GTheme.colors.background)
            .imePadding(),
    ) {
        Content(uiState, actions)
        SnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun Content(
    uiState: TargetCalorieUiState,
    actions: TargetCalorieActions,
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(GTheme.spacing.gutter),
        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
    ) {
        GAppBar(TargetCalorieTexts.TITLE, onBack = actions.onBack)
        val target = uiState.target
        when {
            target != null -> Loaded(uiState, target, actions)
            uiState.status == TargetCalorieStatus.LOAD_FAILED -> {
                GText(TargetCalorieTexts.LOAD_FAILED)
                GButton(TargetCalorieTexts.RETRY, actions.onRetryLoad)
            }
            else -> {
                CircularProgressIndicator()
                GText(TargetCalorieTexts.LOADING)
            }
        }
    }
}

@Composable
private fun Loaded(
    uiState: TargetCalorieUiState,
    target: TargetCalorie,
    actions: TargetCalorieActions,
) {
    // 프로필이 바뀌어 묻는 중이면 맨 위에서 고르게 한다(REQ-COACH-17, S15P31E101-577)
    if (target.recalcPending) {
        GCard(Modifier.fillMaxWidth(), color = GTheme.colors.primarySoft) {
            GText(TargetCalorieTexts.RECALC_PENDING_TITLE, style = GTheme.typography.section)
            GText(TargetCalorieTexts.RECALC_PENDING_BODY)
            GButton(
                if (uiState.isRecalculating) TargetCalorieTexts.RECALCULATING else TargetCalorieTexts.RECALC,
                actions.onRecalculate,
                Modifier.fillMaxWidth(),
                enabled = uiState.canRecalculate,
            )
            GButton(
                TargetCalorieTexts.KEEP,
                actions.onDismissRecalc,
                Modifier.fillMaxWidth(),
                enabled = uiState.canRecalculate,
                tone = GButtonTone.Outline,
            )
        }
    }
    GText(TargetCalorieTexts.kcal(target.targetKcal), style = GTheme.typography.display)
    if (uiState.appliesFromTomorrow) GText(TargetCalorieTexts.APPLIES_FROM_TOMORROW, color = GTheme.colors.muted)
    if (target.manualTarget) GText(TargetCalorieTexts.manualNotice(target.recommendedKcal), color = GTheme.colors.muted)

    GSectionHeading(TargetCalorieTexts.BASIS)
    GCard(Modifier.fillMaxWidth()) {
        basisLines(target.basis).forEach { GText(it) }
        GButton(
            if (uiState.isRecalculating) TargetCalorieTexts.RECALCULATING else TargetCalorieTexts.RECALC,
            actions.onRecalculate,
            Modifier.fillMaxWidth(),
            enabled = uiState.canRecalculate,
            tone = GButtonTone.Outline,
        )
        GText(TargetCalorieTexts.RECALC_HINT, color = GTheme.colors.muted)
        // 다시 계산은 직접 정한 목표도 바꾼다(REQ-COACH-14). 누르기 전에 알 수 있게 한다(리뷰 U3)
        if (target.manualTarget) GText(TargetCalorieTexts.RECALC_OVERRIDES_MANUAL, color = GTheme.colors.danger)
    }

    GSectionHeading(TargetCalorieTexts.EDIT)
    GCard(Modifier.fillMaxWidth()) {
        val range = target.range
        if (range == null) {
            GText(TargetCalorieTexts.EDIT_UNAVAILABLE, color = GTheme.colors.muted)
        } else {
            GTextField(
                value = uiState.input,
                onValueChange = actions.onInputChange,
                label = TargetCalorieTexts.INPUT_LABEL,
                suffix = TargetCalorieTexts.UNIT,
                isError = uiState.inputError != null,
                supportingText =
                    when (uiState.inputError) {
                        TargetInputError.EMPTY -> TargetCalorieTexts.INPUT_EMPTY
                        TargetInputError.OUT_OF_RANGE -> TargetCalorieTexts.outOfRange(range)
                        null -> TargetCalorieTexts.range(range)
                    },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            GButton(
                if (uiState.isSaving) TargetCalorieTexts.SAVING else TargetCalorieTexts.SAVE,
                actions.onSave,
                Modifier.fillMaxWidth(),
                enabled = uiState.canSave,
            )
        }
    }
}

/**
 * 근거 줄. 값이 있는 줄만 만든다. 첫 목표처럼 기록에서 나온 값이 하나도 없으면 "아직 기록이 쌓이지 않았어요"로 시작하고,
 * 공식으로 낸 추정 소모는 보이지 않는다(기록 근거로 오해하지 않게).
 */
internal fun basisLines(basis: TargetBasis?): List<String> =
    buildList {
        val fromRecords = basis != null && (basis.holdReason != null || basis.avgIntakeKcal != null || basis.weightKgPerWeek != null)
        if (!fromRecords || basis == null) {
            add(TargetCalorieTexts.NO_RECORDS_YET)
        } else {
            basis.holdReason?.let { add(TargetCalorieTexts.holdReason(it)) }
            basis.avgIntakeKcal?.let { add(TargetCalorieTexts.avgIntake(it, basis.loggedDays)) }
            basis.weightKgPerWeek?.let { add(TargetCalorieTexts.weightChange(it)) }
            basis.estimatedTdeeKcal?.let { add(TargetCalorieTexts.estimatedTdee(it)) }
        }
        if (basis?.goalCheckNeeded == true) add(TargetCalorieTexts.GOAL_CHECK)
    }
