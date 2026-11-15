package com.nyamnyam.feature.coaching.ui.targetcalorie

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.KeyboardType
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCallout
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GErrorState
import com.nyamnyam.designsystem.g.GLoadingState
import com.nyamnyam.designsystem.g.GSectionHeading
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTextField
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.coaching.data.model.TargetBasis
import com.nyamnyam.feature.coaching.data.model.TargetCalorie
import com.nyamnyam.feature.coaching.ui.common.CoachingDivider
import com.nyamnyam.feature.coaching.ui.common.CoachingHint
import com.nyamnyam.feature.coaching.ui.common.CoachingInfoRow
import com.nyamnyam.feature.coaching.ui.common.CoachingLinkRow
import com.nyamnyam.feature.coaching.ui.common.CoachingTag
import com.nyamnyam.feature.coaching.ui.common.wordWrap
import java.time.LocalDate
import java.time.ZoneId

/** 화면이 ViewModel에 넘기는 동작. [onOpenWeightRecords]가 있으면 근거 아래에 체중 기록으로 가는 줄을 둔다(S15P31E101-604 D4). */
data class TargetCalorieActions(
    val onBack: () -> Unit,
    val onRetryLoad: () -> Unit,
    val onInputChange: (String) -> Unit,
    val onSave: () -> Unit,
    val onRecalculate: () -> Unit,
    val onDismissRecalc: () -> Unit = {},
    val onOpenWeightRecords: (() -> Unit)? = null,
)

private val SEOUL: ZoneId = ZoneId.of("Asia/Seoul")

/**
 * 목표 칼로리 화면(S15P31E101-500). 홈 칼로리 카드에서 들어온다.
 * 위에서부터 하루 목표 카드, 근거("이렇게 정했어요"), 목표 바꾸기(다시 계산·직접 정하기)를 차례로 보인다(S15P31E101-604 D1~D3).
 * 앱바는 스크롤 영역 밖에 두어 아래로 내려도 제목과 뒤로가 남는다(S15P31E101-626 D8).
 *
 * @param today 다음 자동 조정일을 계산할 한국 날짜. 테스트가 고정한다
 */
@Composable
fun GTargetCalorieScreen(
    uiState: TargetCalorieUiState,
    actions: TargetCalorieActions,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
    today: LocalDate = remember { LocalDate.now(SEOUL) },
) {
    // 스낵바는 스크롤과 상관없이 화면 아래(키보드 위)에 겹쳐 둔다. 아래쪽 버튼을 눌러도 안내가 보이게 하기 위해서다(리뷰 U2)
    Box(
        modifier
            .fillMaxSize()
            .background(GTheme.colors.background)
            .imePadding(),
    ) {
        Content(uiState, actions, today)
        SnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun Content(
    uiState: TargetCalorieUiState,
    actions: TargetCalorieActions,
    today: LocalDate,
) {
    Column(Modifier.fillMaxSize()) {
        GAppBar(TargetCalorieTexts.TITLE, onBack = actions.onBack)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            val target = uiState.target
            when {
                target != null ->
                    Column(
                        Modifier.padding(start = GTheme.spacing.gutter, end = GTheme.spacing.gutter, bottom = GTheme.spacing.bottomSpace),
                        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
                    ) {
                        Loaded(uiState, target, actions, today)
                    }
                uiState.status == TargetCalorieStatus.LOAD_FAILED ->
                    GErrorState(onRetry = actions.onRetryLoad, title = TargetCalorieTexts.LOAD_FAILED)
                else -> GLoadingState(message = TargetCalorieTexts.LOADING)
            }
        }
    }
}

@Composable
private fun Loaded(
    uiState: TargetCalorieUiState,
    target: TargetCalorie,
    actions: TargetCalorieActions,
    today: LocalDate,
) {
    // 프로필이 바뀌어 묻는 중이면 맨 위에서 고르게 한다(REQ-COACH-17, S15P31E101-577)
    if (target.recalcPending) RecalcPendingCard(uiState, target, actions)
    GoalCard(uiState, target, today)

    GSectionHeading(TargetCalorieTexts.BASIS, Modifier.padding(top = GTheme.spacing.small))
    BasisCard(target.basis, target.recommendedKcal, actions.onOpenWeightRecords)

    GSectionHeading(TargetCalorieTexts.CHANGE, Modifier.padding(top = GTheme.spacing.small))
    RecalcCard(uiState, target, actions)
    EditCard(uiState, target, actions)
}

@Composable
private fun RecalcPendingCard(
    uiState: TargetCalorieUiState,
    target: TargetCalorie,
    actions: TargetCalorieActions,
) {
    GCard(Modifier.fillMaxWidth(), color = GTheme.colors.primarySoft) {
        GText(TargetCalorieTexts.RECALC_PENDING_TITLE, style = GTheme.typography.section)
        GText(TargetCalorieTexts.RECALC_PENDING_BODY, style = GTheme.typography.input.wordWrap())
        // 다시 계산은 직접 정한 목표도 바꾼다(REQ-COACH-14). 묻는 동안 아래 다시 계산 카드에는 버튼과 이 경고가 없으므로 여기서 알린다
        if (target.manualTarget) CoachingHint(TargetCalorieTexts.RECALC_OVERRIDES_MANUAL, color = GTheme.colors.danger)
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

/** 하루 목표 카드. 이름, 큰 숫자, 자동/직접 상태와 언제 바뀌는지를 함께 보인다(D1) */
@Composable
private fun GoalCard(
    uiState: TargetCalorieUiState,
    target: TargetCalorie,
    today: LocalDate,
) {
    GCard(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            GText(TargetCalorieTexts.GOAL_LABEL, Modifier.weight(1f), style = GTheme.typography.input, color = GTheme.colors.muted)
            if (!target.manualTarget) CoachingTag(TargetCalorieTexts.AUTO_TAG, GTheme.colors.success)
        }
        GText(TargetCalorieTexts.kcal(target.targetKcal), style = GTheme.typography.display)
        if (uiState.appliesFromTomorrow) {
            GText(TargetCalorieTexts.APPLIES_FROM_TOMORROW, style = GTheme.typography.input, color = GTheme.colors.primaryInk)
        }
        if (target.manualTarget) {
            CoachingHint(TargetCalorieTexts.manualNotice(target.recommendedKcal))
        } else {
            CoachingHint(TargetCalorieTexts.nextAdjustment(today))
        }
    }
}

/**
 * 근거 카드(D2). 유지 사유를 먼저 안내하고, 값은 라벨·값 줄로 보인다. 화면 읽기는 표 대신 [basisLines] 요약을 한 번에 읽는다.
 * 마지막 줄은 추천 목표와 그 값이 하루 추정 소모와 얼마나 다른지다(S15P31E101-626 D1).
 * 체중 기록으로 가는 줄(D4)은 요약과 따로 눌러야 하므로 요약 밖에 둔다.
 */
@Composable
private fun BasisCard(
    basis: TargetBasis?,
    recommendedKcal: Int?,
    onOpenWeightRecords: (() -> Unit)?,
) {
    GCard(Modifier.fillMaxWidth()) {
        val summary = basisLines(basis, recommendedKcal).joinToString(". ")
        Column(
            Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = summary },
            verticalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
        ) {
            basis?.holdReason?.let { GCallout(TargetCalorieTexts.holdReason(it), Modifier.fillMaxWidth(), icon = "clock") }
            val rows = basisRows(basis, recommendedKcal)
            if (rows.isEmpty()) {
                GText(TargetCalorieTexts.NO_RECORDS_YET, style = GTheme.typography.input.wordWrap())
            } else {
                rows.forEachIndexed { index, row ->
                    if (index > 0) CoachingDivider()
                    CoachingInfoRow(row.label, row.value, sub = row.sub)
                }
                CoachingHint(TargetCalorieTexts.BASIS_NOTE)
            }
            if (basis?.goalCheckNeeded == true) GCallout(TargetCalorieTexts.GOAL_CHECK, Modifier.fillMaxWidth(), icon = "bell")
        }
        if (onOpenWeightRecords != null) {
            CoachingDivider()
            CoachingLinkRow(
                icon = "scale",
                title = TargetCalorieTexts.WEIGHT_LINK,
                description = TargetCalorieTexts.WEIGHT_LINK_HINT,
                onClick = onOpenWeightRecords,
            )
        }
    }
}

/**
 * 다시 계산 카드(D3). 무엇이 바뀌는지 먼저 읽고 누르게 설명을 버튼 앞에 둔다.
 * 맨 위 안내가 같은 다시 계산을 묻는 중이면 버튼을 한 번 더 두지 않고, 맨 위에서 묻고 있다고만 알린다.
 * 카드를 통째로 숨기면 아래에서 보던 회원이 다시 계산이 없어진 것으로 읽는다(S15P31E101-626 D6).
 */
@Composable
private fun RecalcCard(
    uiState: TargetCalorieUiState,
    target: TargetCalorie,
    actions: TargetCalorieActions,
) {
    GCard(Modifier.fillMaxWidth()) {
        GText(TargetCalorieTexts.RECALC_TITLE, style = GTheme.typography.button)
        if (target.recalcPending) {
            CoachingHint(TargetCalorieTexts.RECALC_ASKED_ABOVE)
            return@GCard
        }
        CoachingHint(if (target.basis.fromRecords()) TargetCalorieTexts.RECALC_HINT else TargetCalorieTexts.RECALC_HINT_NO_RECORDS)
        // 다시 계산은 직접 정한 목표도 바꾼다(REQ-COACH-14). 누르기 전에 알 수 있게 한다(리뷰 U3)
        if (target.manualTarget) CoachingHint(TargetCalorieTexts.RECALC_OVERRIDES_MANUAL, color = GTheme.colors.danger)
        Spacer(Modifier.height(GTheme.spacing.tiny))
        GButton(
            if (uiState.isRecalculating) TargetCalorieTexts.RECALCULATING else TargetCalorieTexts.RECALC,
            actions.onRecalculate,
            Modifier.fillMaxWidth(),
            enabled = uiState.canRecalculate,
            tone = GButtonTone.Outline,
        )
    }
}

/**
 * 직접 정하기 카드(D3). 범위 안내는 입력칸 아래에 두고, 그 아래에 범위가 왜 그 값인지 쓴다(S15P31E101-626 D4).
 * 입력칸을 눌러 키보드가 올라오면 입력칸부터 저장 버튼까지를 화면 안으로 끌어온다. 입력칸만 보이면 바로 아래 저장 버튼이 키보드에 가려지기 때문이다.
 * 카드 전체를 끌어오지 않는 까닭은, 작은 화면과 큰 글자에서는 카드가 키보드 위 영역보다 커서 저장 버튼이 다시 가려지기 때문이다(S15P31E101-626 리뷰 F7).
 */
@Composable
private fun EditCard(
    uiState: TargetCalorieUiState,
    target: TargetCalorie,
    actions: TargetCalorieActions,
) {
    val bringIntoView = remember { BringIntoViewRequester() }
    var focused by remember { mutableStateOf(false) }
    val imeBottom = WindowInsets.ime.getBottom(LocalDensity.current)
    // 키보드가 올라오는 동안 높이가 바뀔 때마다 다시 맞춘다
    LaunchedEffect(focused, imeBottom) { if (focused && imeBottom > 0) bringIntoView.bringIntoView() }
    GCard(Modifier.fillMaxWidth().onFocusChanged { focused = it.hasFocus }) {
        GText(TargetCalorieTexts.EDIT, style = GTheme.typography.button)
        val range = target.range
        if (range == null) {
            CoachingHint(TargetCalorieTexts.EDIT_UNAVAILABLE)
            return@GCard
        }
        CoachingHint(TargetCalorieTexts.EDIT_HINT)
        // 카드 안의 다른 줄과 같은 간격으로 둔다
        Column(
            Modifier.fillMaxWidth().bringIntoViewRequester(bringIntoView),
            verticalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
        ) {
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
            CoachingHint(TargetCalorieTexts.rangeReason(target.recommendedKcal))
            GButton(
                if (uiState.isSaving) TargetCalorieTexts.SAVING else TargetCalorieTexts.SAVE,
                actions.onSave,
                Modifier.fillMaxWidth(),
                enabled = uiState.canSave,
            )
        }
    }
}

/** 근거 표의 한 줄. [sub]는 값 아래의 작은 글자다 */
internal data class BasisRow(
    val label: String,
    val value: String,
    val sub: String? = null,
)

/** 기록에서 나온 근거가 있는가. 첫 목표처럼 하나도 없으면 공식으로 낸 추정 소모를 기록 근거로 오해하지 않게 보이지 않는다 */
private fun TargetBasis?.fromRecords(): Boolean = this != null && (holdReason != null || avgIntakeKcal != null || weightKgPerWeek != null)

/**
 * 근거 표 줄(D2). 값이 있는 줄만 만든다. 기록 근거가 없으면 빈 목록이다.
 * 추천 목표 줄은 [recommendedKcal]과 추정 소모가 둘 다 있을 때만 만든다. 없는 값을 계산해 채우지 않는다(S15P31E101-626 D1).
 */
internal fun basisRows(
    basis: TargetBasis?,
    recommendedKcal: Int?,
): List<BasisRow> {
    if (basis == null || !basis.fromRecords()) return emptyList()
    return buildList {
        basis.avgIntakeKcal?.let {
            add(
                BasisRow(
                    TargetCalorieTexts.BASIS_INTAKE,
                    TargetCalorieTexts.kcal(it),
                    basis.loggedDays?.let(TargetCalorieTexts::loggedDays),
                ),
            )
        }
        basis.weightKgPerWeek?.let { add(BasisRow(TargetCalorieTexts.BASIS_WEIGHT, TargetCalorieTexts.weightPerWeek(it))) }
        basis.estimatedTdeeKcal?.let { tdee ->
            add(BasisRow(TargetCalorieTexts.BASIS_TDEE, TargetCalorieTexts.kcal(tdee)))
            if (recommendedKcal != null) {
                add(
                    BasisRow(
                        TargetCalorieTexts.BASIS_RECOMMENDED,
                        TargetCalorieTexts.kcal(recommendedKcal),
                        TargetCalorieTexts.gapFromTdee(recommendedKcal, tdee),
                    ),
                )
            }
        }
    }
}

/**
 * 근거 줄. 값이 있는 줄만 만든다. 첫 목표처럼 기록에서 나온 값이 하나도 없으면 "아직 기록이 쌓이지 않았어요"로 시작하고,
 * 공식으로 낸 추정 소모는 보이지 않는다(기록 근거로 오해하지 않게). 화면 읽기가 근거 카드를 이 순서로 읽는다.
 */
internal fun basisLines(
    basis: TargetBasis?,
    recommendedKcal: Int?,
): List<String> =
    buildList {
        if (basis == null || !basis.fromRecords()) {
            add(TargetCalorieTexts.NO_RECORDS_YET)
        } else {
            basis.holdReason?.let { add(TargetCalorieTexts.holdReason(it)) }
            basis.avgIntakeKcal?.let { add(TargetCalorieTexts.avgIntake(it, basis.loggedDays)) }
            basis.weightKgPerWeek?.let { add(TargetCalorieTexts.weightChange(it)) }
            basis.estimatedTdeeKcal?.let { tdee ->
                add(TargetCalorieTexts.estimatedTdee(tdee))
                if (recommendedKcal != null) add(TargetCalorieTexts.recommended(recommendedKcal, tdee))
            }
        }
        if (basis?.goalCheckNeeded == true) add(TargetCalorieTexts.GOAL_CHECK)
    }
