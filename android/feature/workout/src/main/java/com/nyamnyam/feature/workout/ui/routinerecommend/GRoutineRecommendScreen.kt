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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GCallout
import com.nyamnyam.designsystem.g.GFootBar
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GLoadingState
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.GToastHost
import com.nyamnyam.designsystem.g.rememberGToastState
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.WorkoutStyle

/** 규칙 추천 화면의 콜백. 기본값은 아무것도 하지 않는다(미리보기와 테스트용) */
data class RoutineRecommendActions(
    val onBack: () -> Unit = {},
    val onToggleRoutine: (Int) -> Unit = {},
    val onExerciseClick: (Int, Int) -> Unit = { _, _ -> },
    val onSheetDismissed: () -> Unit = {},
    val onSwapExercise: (Int, Int) -> Unit = { _, _ -> },
    val onRemoveExercise: (Int, Int) -> Unit = { _, _ -> },
    val onRetry: () -> Unit = {},
    val onRetrySection: (WorkoutStyle) -> Unit = {},
    val onCreateRoutine: () -> Unit = {},
    val onOpenRoutines: () -> Unit = {},
    val onSave: () -> Unit = {},
    val onOpenAiSurvey: () -> Unit = {},
    val onAiRetry: () -> Unit = {},
    val onShuffle: () -> Unit = {},
    val onShuffleNoticeShown: () -> Unit = {},
)

/**
 * 상태와 콜백만 받는 규칙 추천 화면(REQ-WORKOUT-32, 시안 화면 설계 2 W43·W44·W47·W49).
 * "가져올 루틴을 골라요" 아래에 AI 추천 줄, 전신·분할 두 묶음을 나란히 둔다. 주 횟수에 맞는 묶음이 앞이고 "추천" 표시가 붙는다.
 * 카드 전체를 눌러 고르고, 종목 칩을 누르면 바꾸기·빼기 시트(W44)가 뜬다. 아래 단추는 고른 수만큼 "루틴 N개 가져오기"다.
 * 가져오면 이 화면을 닫고 연 화면이 알림을 띄운다. 받지 못하거나 저장하지 못하면 실패 화면(W47)이다.
 * 위 막대 오른쪽 "다른 종목 보기"는 모든 루틴의 종목을 같은 부위의 다른 종목으로 바꾸고 결과를 짧은 알림으로 띄운다(S15P31E101-738).
 */
@Composable
fun GRoutineRecommendScreen(
    uiState: RoutineRecommendUiState,
    actions: RoutineRecommendActions,
    modifier: Modifier = Modifier,
) {
    val loadError = uiState.loadError
    when {
        loadError != null -> {
            val failed = loadError == RecommendLoadError.FAILED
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
    val toast = rememberGToastState()
    val shuffleNotice = uiState.shuffleNotice
    val shuffleText =
        shuffleNotice?.let {
            stringResource(
                when (it) {
                    ShuffleNotice.SHUFFLED -> R.string.w_rec_shuffle_done
                    ShuffleNotice.NO_ALTERNATIVE -> R.string.w_rec_shuffle_none
                    ShuffleNotice.CATALOG_FAILED -> R.string.w_rec_shuffle_failed
                },
            )
        }
    val onShuffleNoticeShown by rememberUpdatedState(actions.onShuffleNoticeShown)
    LaunchedEffect(shuffleNotice) {
        if (shuffleText != null) {
            toast.show(shuffleText)
            onShuffleNoticeShown()
        }
    }
    Box(modifier.fillMaxSize().background(GTheme.colors.background)) {
        Column(Modifier.fillMaxSize()) {
            GAppBar(
                title = stringResource(R.string.routine_recommend_title),
                onBack = actions.onBack,
                action = { ShuffleLink(enabled = uiState.canShuffle, onClick = actions.onShuffle) },
            )
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = gutter, end = gutter, top = 4.dp, bottom = FOOT_SPACE.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                item(key = "ai") { AiRow(uiState.aiCard, actions.onOpenAiSurvey, actions.onAiRetry) }
                item(key = "heading") { PickHeading(Modifier.padding(top = 8.dp)) }
                if (uiState.notice == RecommendNotice.RELOADED) {
                    item(key = "notice") { GCallout(stringResource(R.string.routine_recommend_reloaded), Modifier.fillMaxWidth()) }
                }
                if (uiState.isLoading) {
                    item(key = "loading") { GLoadingState(message = stringResource(R.string.routine_recommend_loading)) }
                } else {
                    uiState.sections.forEach { section -> section(uiState, section, actions) }
                }
            }
        }
        GFootBar(Modifier.align(Alignment.BottomCenter)) {
            ImportButton(uiState.selectedCount, uiState.canSave, actions.onSave)
        }
        // 아래 고정 단추 위에 띄운다(GToastHost 안내의 96)
        GToastHost(
            toast,
            Modifier.align(Alignment.BottomCenter).padding(start = gutter, end = gutter, bottom = FOOT_SPACE.dp),
        )
    }
}

/**
 * 위 오른쪽 글자 단추 "다른 종목 보기"(S15P31E101-738). AI 추천 결과의 "다시 받기"와 같은 `.tbtn` 글자이고, 누르는 영역은 높이 48이다.
 * 막혔으면 흐린 색이다. 읽어 주기에는 무엇이 바뀌는지 풀어 쓴 설명을 준다
 */
@Composable
private fun ShuffleLink(
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val description = stringResource(R.string.w_rec_shuffle_description)
    Box(
        Modifier
            .heightIn(min = 48.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        GText(
            stringResource(R.string.w_rec_shuffle),
            style = GTheme.typography.chip,
            color = if (enabled) GTheme.colors.primaryInk else GTheme.colors.disabled,
            maxLines = 1,
        )
    }
}

/**
 * 묶음 하나: 이름("전신 루틴")과 추천 표시, 그 아래 카드. 불러오는 중이거나 실패했으면 카드 대신 한 줄을 둔다.
 * 보일 루틴이 없으면(서버가 같은 묶음을 줬거나 앞 묶음과 모두 겹침) 묶음째 숨긴다.
 */
private fun LazyListScope.section(
    uiState: RoutineRecommendUiState,
    section: RecommendSection,
    actions: RoutineRecommendActions,
) {
    val style = section.style
    val indexed = uiState.routines.withIndex().filter { it.value.style == style }
    if (section.status == SectionStatus.LOADED && indexed.isEmpty()) return
    item(key = "section-$style") {
        SectionTitle(
            title = stringResource(if (style == WorkoutStyle.FULL_BODY) R.string.w_rec_section_full else R.string.w_rec_section_split),
            recommended = style == uiState.recommendedStyle,
            modifier = Modifier.padding(top = 10.dp),
        )
    }
    when (section.status) {
        SectionStatus.LOADING ->
            item(key = "loading-$style") { SectionStatusRow(stringResource(R.string.routine_recommend_loading), null) }
        SectionStatus.FAILED ->
            item(key = "failed-$style") {
                SectionStatusRow(stringResource(R.string.w_rec_section_failed)) { actions.onRetrySection(style) }
            }
        SectionStatus.LOADED ->
            indexed.forEach { (index, routine) ->
                item(key = routine.key) {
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

/** 묶음 안의 한 줄 상태: 불러오는 중, 또는 실패와 "다시 시도" */
@Composable
private fun SectionStatusRow(
    text: String,
    onRetry: (() -> Unit)?,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 46.dp)
            .recCard(color = GTheme.colors.neutral, shadow = false)
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GText(text, Modifier.weight(1f), style = t3Style(), color = GTheme.colors.subtleText)
        if (onRetry != null) TextLink(stringResource(R.string.w_rec_retry), onRetry, Modifier.heightIn(min = 32.dp))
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

/** 다 쓴 AI 줄 바탕 #EDF0F4와 번개 원 #E2E6EB */
private val EXHAUSTED_CARD = Color(0xFFEDF0F4)
private val EXHAUSTED_CIRCLE = Color(0xFFE2E6EB)
