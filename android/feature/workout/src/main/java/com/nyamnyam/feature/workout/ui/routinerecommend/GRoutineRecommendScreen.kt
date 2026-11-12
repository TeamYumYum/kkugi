package com.nyamnyam.feature.workout.ui.routinerecommend

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCallout
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GFootBar
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GLoadingState
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.WorkoutStyle

/** 규칙 추천 화면의 콜백. 기본값은 아무것도 하지 않는다(미리보기와 테스트용) */
data class RoutineRecommendActions(
    val onBack: () -> Unit = {},
    val onStyleSelected: (WorkoutStyle) -> Unit = {},
    val onToggleRoutine: (Int) -> Unit = {},
    val onExerciseClick: (Int, Int) -> Unit = { _, _ -> },
    val onSheetDismissed: () -> Unit = {},
    val onSwapExercise: (Int, Int) -> Unit = { _, _ -> },
    val onRemoveExercise: (Int, Int) -> Unit = { _, _ -> },
    val onRetry: () -> Unit = {},
    val onCreateRoutine: () -> Unit = {},
    val onOpenRoutines: () -> Unit = {},
    val onOpenRoutine: (Long) -> Unit = {},
    val onOpenSchedule: () -> Unit = {},
    val onSave: () -> Unit = {},
    val onOpenAiSurvey: () -> Unit = {},
    val onAiRetry: () -> Unit = {},
)

/**
 * 상태와 콜백만 받는 규칙 추천 화면(REQ-WORKOUT-32, 시안 화면 설계 2 W43·W44·W46·W47·W49).
 * 꾸기와 "주 N회에 맞춘 루틴 N개예요", 전신·분할 칩, AI 추천 줄, 체크로 고르는 루틴 카드(종목 이름 칩만), 아래 "고른 루틴 N개 저장".
 * 종목 칩을 누르면 바꾸기·빼기 시트(W44)가 뜬다. 저장하면 저장 뒤 화면(W46), 받지 못하거나 저장하지 못하면 실패 화면(W47)이다.
 */
@Composable
fun GRoutineRecommendScreen(
    uiState: RoutineRecommendUiState,
    actions: RoutineRecommendActions,
    modifier: Modifier = Modifier,
) {
    val saved = uiState.saved
    when {
        saved != null ->
            RecommendSavedContent(
                saved = saved,
                onBack = actions.onBack,
                onOpenRoutine = actions.onOpenRoutine,
                onOpenSchedule = actions.onOpenSchedule,
                onOpenRoutines = actions.onOpenRoutines,
                modifier = modifier,
            )
        uiState.loadError != null -> {
            val failed = uiState.loadError == RecommendLoadError.FAILED
            RecommendFailContent(
                title = stringResource(if (failed) R.string.w_rec_fail_title else R.string.w_rec_empty_title),
                body = stringResource(if (failed) R.string.w_rec_fail_body else R.string.w_rec_empty_body),
                primaryLabel = stringResource(R.string.w_rec_retry),
                onPrimary = actions.onRetry,
                onBack = actions.onBack,
                secondaryLabel = stringResource(R.string.w_rec_manual),
                onSecondary = actions.onCreateRoutine,
                // 규칙 추천을 못 받아도 AI 추천으로 갈 수 있게 남긴다(S15P31E101-575 결정 6)
                linkLabel = if (uiState.aiCard is AiCardState.Available) stringResource(R.string.w_rec_ai_open) else null,
                onLink = actions.onOpenAiSurvey,
                modifier = modifier,
            )
        }
        // 저장 실패도 W47과 같은 배치이고 제목만 바꾼다. 고른 루틴은 하나도 저장되지 않았다(저장은 전부 아니면 전무)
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
        // 저장됐는지 모르면 다시 저장하지 않게 내 루틴에서 먼저 확인하게 한다(플랜 결정 9)
        uiState.notice == RecommendNotice.SAVE_UNKNOWN ->
            RecommendFailContent(
                title = stringResource(R.string.w_rec_save_unknown_title),
                body = stringResource(R.string.w_rec_save_unknown_body),
                primaryLabel = stringResource(R.string.w_rec_open_routines),
                onPrimary = actions.onOpenRoutines,
                onBack = actions.onBack,
                modifier = modifier,
            )
        else -> Picker(uiState, actions, modifier)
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
}

@Composable
private fun Picker(
    uiState: RoutineRecommendUiState,
    actions: RoutineRecommendActions,
    modifier: Modifier,
) {
    val gutter = GTheme.spacing.gutter
    Box(modifier.fillMaxSize().background(GTheme.colors.background)) {
        Column(Modifier.fillMaxSize()) {
            GAppBar(
                title = stringResource(R.string.routine_recommend_title),
                onBack = actions.onBack,
                modifier = Modifier.padding(start = gutter, end = gutter, top = 6.dp),
            )
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = gutter, end = gutter, top = 9.dp, bottom = FOOT_SPACE.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                item(key = "heading") { Heading(uiState) }
                item(key = "style") { StyleRow(uiState, actions.onStyleSelected) }
                item(key = "ai") { AiRow(uiState.aiCard, actions.onOpenAiSurvey, actions.onAiRetry) }
                if (uiState.notice == RecommendNotice.RELOADED) {
                    item(key = "notice") { GCallout(stringResource(R.string.routine_recommend_reloaded), Modifier.fillMaxWidth()) }
                }
                item(key = "section") { RoutineSectionHeader() }
                if (uiState.isLoading) {
                    item(key = "loading") { GLoadingState(message = stringResource(R.string.routine_recommend_loading)) }
                } else {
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
        GFootBar(Modifier.align(Alignment.BottomCenter)) {
            GButton(
                text =
                    if (uiState.selectedCount > 0) {
                        stringResource(R.string.w_rec_save, uiState.selectedCount)
                    } else {
                        stringResource(R.string.routine_recommend_save_none)
                    },
                onClick = actions.onSave,
                enabled = uiState.canSave,
                tone = GButtonTone.Dark,
            )
        }
    }
}

/** `recTop` 머리: 꾸기 `laptop` 56, 17px 700 두 줄, 아래 `.t4` "한 주에 하나씩 나눠서 해요" */
@Composable
private fun Heading(uiState: RoutineRecommendUiState) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        GCharacter("laptop", Modifier.size(56.dp), contentDescription = null)
        Column(Modifier.weight(1f)) {
            GText(
                if (uiState.isLoading) {
                    stringResource(R.string.w_rec_heading_loading, uiState.timesPerWeek)
                } else {
                    stringResource(R.string.w_rec_heading, uiState.timesPerWeek, uiState.routines.size)
                },
                style = GTheme.typography.body.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold, lineHeight = 1.35.em),
            )
            if (uiState.routines.size > 1) {
                GText(
                    stringResource(R.string.w_rec_heading_hint),
                    Modifier.padding(top = 2.dp),
                    style = t4Style().copy(lineHeight = 1.35.em),
                    color = GTheme.colors.muted,
                )
            }
        }
    }
}

/** `seg2`: 전신·분할 `.fchip`(높이 32, 좌우 16)과 기본값 안내. 서버가 방식을 바꿨으면(주 1회 분할) 그 이유를 적는다 */
@Composable
private fun StyleRow(
    uiState: RoutineRecommendUiState,
    onStyleSelected: (WorkoutStyle) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            WorkoutStyle.entries.forEach { style ->
                FChip(
                    text =
                        stringResource(
                            if (style == WorkoutStyle.FULL_BODY) {
                                R.string.routine_recommend_style_full_body
                            } else {
                                R.string.routine_recommend_style_split
                            },
                        ),
                    selected = uiState.shownStyle == style,
                    onClick = { onStyleSelected(style) },
                    enabled = !uiState.isSaving,
                    height = 32.dp,
                    horizontalPadding = 16.dp,
                    role = Role.RadioButton,
                )
            }
        }
        GText(
            when {
                uiState.styleChangedByServer -> stringResource(R.string.w_rec_style_changed, uiState.timesPerWeek)
                uiState.timesPerWeek >= SPLIT_FROM -> stringResource(R.string.w_rec_style_default_split)
                else -> stringResource(R.string.w_rec_style_default_full)
            },
            Modifier.padding(start = 2.dp),
            style = t4Style().copy(lineHeight = 1.35.em),
            color = GTheme.colors.muted,
        )
    }
}

/**
 * `aiRow`: 남은 횟수가 있으면 흰 카드(높이 46)에 번개 원, "AI로 추천받기", "이번 주 N번 남음", `chev`.
 * 다 썼으면(W49) 회색 카드에 흐린 번개 원과 "AI 추천을 이번 주에 다 받았어요", 다시 받을 수 있는 날을 적고 누를 수 없다.
 * 횟수를 못 읽었으면 같은 흰 줄에 "남은 횟수 다시 확인"을 두고 누르면 다시 읽는다.
 */
@Composable
private fun AiRow(
    state: AiCardState,
    onOpen: () -> Unit,
    onRetry: () -> Unit,
) {
    val colors = GTheme.colors
    if (state is AiCardState.Exhausted) {
        Row(
            Modifier
                .fillMaxWidth()
                .recCard(color = EXHAUSTED_CARD, shadow = false)
                .padding(horizontal = 12.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BoltCircle(EXHAUSTED_CIRCLE, colors.disabled)
            Column(Modifier.weight(1f)) {
                GText(
                    stringResource(R.string.w_rec_ai_exhausted_title),
                    style = GTheme.typography.body.copy(fontWeight = FontWeight.Bold, lineHeight = 1.35.em),
                    color = colors.muted,
                )
                GText(
                    stringResource(R.string.w_rec_ai_exhausted_body, resetDateLabel(state.resetsOn)),
                    style = t4Style().copy(lineHeight = 1.35.em),
                    color = colors.muted,
                )
            }
        }
        return
    }
    val onClick =
        when (state) {
            is AiCardState.Available -> onOpen
            AiCardState.Failed -> onRetry
            else -> null
        }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 46.dp)
            .recCard()
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BoltCircle(colors.primarySoft, colors.primaryInk)
        GText(
            stringResource(R.string.w_rec_ai_open),
            Modifier.weight(1f),
            style = GTheme.typography.body.copy(fontWeight = FontWeight.Bold),
        )
        when (state) {
            is AiCardState.Available ->
                GText(stringResource(R.string.w_rec_ai_remaining, state.remainingCount), style = t4Style(), color = colors.muted)
            AiCardState.Failed -> GText(stringResource(R.string.w_rec_ai_usage_retry), style = t4Style(), color = colors.primaryInk)
            else -> Unit
        }
        GIcon("chev", null, tint = colors.disabled, size = 13.dp)
    }
}

/** `.rb.sm`: 30 크기 원 안의 15 크기 번개 */
@Composable
private fun BoltCircle(
    background: Color,
    tint: Color,
) {
    Box(Modifier.size(30.dp).background(background, CircleShape), contentAlignment = Alignment.Center) {
        GIcon("bolt", null, tint = tint, size = 15.dp)
    }
}

/** 주 4회부터 분할이 기본이다(REQ-WORKOUT-32) */
private const val SPLIT_FROM = 4

/** 다 쓴 AI 줄 바탕 #EDF0F4와 번개 원 #E2E6EB */
private val EXHAUSTED_CARD = Color(0xFFEDF0F4)
private val EXHAUSTED_CIRCLE = Color(0xFFE2E6EB)
