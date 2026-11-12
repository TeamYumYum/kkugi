package com.nyamnyam.feature.workout.ui.routinerecommend

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCallout
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GChip
import com.nyamnyam.designsystem.g.GFootBar
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GIconButton
import com.nyamnyam.designsystem.g.GLoadingState
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.HealthGoal
import com.nyamnyam.feature.workout.data.model.WorkoutStyle
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 상태와 콜백만 받는 루틴 추천 화면(규칙 screen-no-viewmodel-param, 시안 S15P31E101-490).
 * 외형은 시안 G의 W2를 따른다(S15P31E101-645). 꾸기와 한 줄 머리말, 키워드 칩, 번호 붙은 종목 목록, 아래 저장 버튼이다.
 * 추천에는 세트·횟수가 없어 종목 줄 아래에는 부위를 적고, 예상 시간 칩은 두지 않는다.
 */
@Composable
fun GRoutineRecommendScreen(
    uiState: RoutineRecommendUiState,
    onBack: () -> Unit,
    onStyleSelected: (WorkoutStyle) -> Unit,
    onExpand: (Int) -> Unit,
    onToggleRoutine: (Int) -> Unit,
    onSwapExercise: (Int, Int) -> Unit,
    onRemoveExercise: (Int, Int) -> Unit,
    onRestoreExercise: (Int, Int) -> Unit,
    onRetry: () -> Unit,
    onCreateRoutine: () -> Unit,
    onOpenRoutines: () -> Unit,
    onSave: () -> Unit,
    onOpenAiSurvey: () -> Unit,
    onAiRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = GTheme.spacing
    Column(modifier = modifier.fillMaxSize().background(GTheme.colors.background)) {
        GAppBar(title = stringResource(R.string.routine_recommend_title), onBack = onBack)
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(spacing.gap),
        ) {
            // 받지 못했으면 "골랐어요" 머리말 대신 오류 카드만 말한다(리뷰 F3)
            if (uiState.loadError == null) {
                item(key = "heading") { Heading(uiState, Modifier.padding(horizontal = spacing.gutter)) }
                uiState.healthGoal?.let { goal ->
                    item(key = "keywords") { Keywords(uiState.timesPerWeek, goal, Modifier.padding(horizontal = spacing.gutter)) }
                }
            }
            item(key = "style") {
                StyleToggle(uiState, onStyleSelected, Modifier.padding(horizontal = spacing.gutter))
            }
            uiState.notice?.let { notice ->
                item(key = "notice") { Notice(notice, onOpenRoutines, Modifier.padding(horizontal = spacing.gutter)) }
            }
            when {
                uiState.isLoading -> item(key = "loading") { GLoadingState(message = stringResource(R.string.routine_recommend_loading)) }
                uiState.loadError != null ->
                    item(key = "error") {
                        LoadError(uiState.loadError, onRetry, onCreateRoutine, Modifier.padding(horizontal = spacing.gutter))
                    }
                else -> {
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
                            modifier = Modifier.padding(horizontal = spacing.gutter),
                        )
                    }
                    item(key = "guide") {
                        GText(
                            stringResource(R.string.routine_recommend_note),
                            Modifier.padding(horizontal = spacing.gutter, vertical = spacing.small),
                            style = GTheme.typography.lbl,
                            color = GTheme.colors.muted,
                        )
                    }
                }
            }
            // 규칙 추천을 못 받아도 AI 추천으로 갈 수 있게 늘 둔다(S15P31E101-575 결정 6)
            item(key = "ai") { AiCard(uiState.aiCard, onOpenAiSurvey, onAiRetry, Modifier.padding(horizontal = spacing.gutter)) }
        }
        // 시안 W2의 "다시 추천"은 두지 않는다. 규칙 추천은 같은 횟수·방식이면 같은 묶음을 돌려주므로 다시 받아도 결과가 같고,
        // 고친 바꾸기·빼기만 지워진다(리뷰 F2). 결과가 달라지는 AI 재추천은 S15P31E101-575(!499)가 연결한다.
        // 버튼이 하나라 저장 문구가 폭 전체를 써서 360dp·큰 글씨에서도 잘리지 않는다(리뷰 F3)
        GFootBar {
            GButton(
                text =
                    when (uiState.selectedCount) {
                        0 -> stringResource(R.string.routine_recommend_save_none)
                        1 -> stringResource(R.string.routine_recommend_save_one)
                        else -> stringResource(R.string.routine_recommend_save_many, uiState.selectedCount)
                    },
                onClick = onSave,
                enabled = uiState.canSave,
                tone = GButtonTone.Dark,
            )
        }
    }
}

@Composable
private fun Heading(
    uiState: RoutineRecommendUiState,
    modifier: Modifier,
) {
    // W2: 70 크기 꾸기(laptop)와 18px 머리말. 루틴이 여럿이면 한 주에 나눠 하라고 덧붙인다
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        GCharacter("laptop", Modifier.size(70.dp), contentDescription = null)
        Column(Modifier.weight(1f)) {
            GText(
                if (uiState.healthGoal == null) {
                    stringResource(R.string.routine_recommend_heading_loading, uiState.timesPerWeek)
                } else {
                    stringResource(R.string.routine_recommend_heading_g, uiState.routines.size)
                },
                style = GTheme.typography.section,
            )
            if (uiState.routines.size > 1) {
                GText(stringResource(R.string.routine_recommend_week_hint), style = GTheme.typography.lbl, color = GTheme.colors.muted)
            }
        }
    }
}

/** W2 `.kw` 칩: 연한 파랑 바탕, 진한 파랑 12px 600. 추천 응답에 있는 값(주 횟수, 건강 목표)만 보인다 */
@Composable
private fun Keywords(
    timesPerWeek: Int,
    goal: HealthGoal,
    modifier: Modifier,
) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Keyword(stringResource(R.string.routine_recommend_times, timesPerWeek))
        Keyword(goalLabel(goal))
    }
}

@Composable
private fun Keyword(text: String) {
    GText(
        text,
        Modifier
            .background(GTheme.colors.primarySoft, RoundedCornerShape(GTheme.radius.chip))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        style = GTheme.typography.tag,
        color = GTheme.colors.primaryInk,
    )
}

@Composable
private fun StyleToggle(
    uiState: RoutineRecommendUiState,
    onStyleSelected: (WorkoutStyle) -> Unit,
    modifier: Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(GTheme.spacing.small)) {
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small)) {
            WorkoutStyle.entries.forEach { style ->
                GChip(
                    text =
                        stringResource(
                            if (style ==
                                WorkoutStyle.FULL_BODY
                            ) {
                                R.string.routine_recommend_style_full_body
                            } else {
                                R.string.routine_recommend_style_split
                            },
                        ),
                    selected = uiState.shownStyle == style,
                    onClick = { onStyleSelected(style) },
                    modifier = Modifier.weight(1f),
                    enabled = !uiState.isSaving,
                )
            }
        }
        if (uiState.styleChangedByServer) {
            GText(
                stringResource(R.string.routine_recommend_style_changed, uiState.timesPerWeek),
                style = GTheme.typography.caption,
                color = GTheme.colors.muted,
            )
        }
    }
}

@Composable
internal fun Notice(
    notice: RecommendNotice,
    onOpenRoutines: () -> Unit,
    modifier: Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(GTheme.spacing.small)) {
        GCallout(
            stringResource(
                when (notice) {
                    RecommendNotice.RELOADED -> R.string.routine_recommend_reloaded
                    RecommendNotice.SAVE_UNKNOWN -> R.string.routine_recommend_save_unknown
                    RecommendNotice.SAVE_FAILED -> R.string.routine_recommend_save_failed
                },
            ),
            Modifier.fillMaxWidth(),
        )
        if (notice == RecommendNotice.SAVE_UNKNOWN) {
            GButton(
                stringResource(R.string.routine_recommend_open_routines),
                onOpenRoutines,
                Modifier.fillMaxWidth(),
                tone = GButtonTone.Outline,
            )
        }
    }
}

@Composable
private fun LoadError(
    error: RecommendLoadError,
    onRetry: () -> Unit,
    onCreateRoutine: () -> Unit,
    modifier: Modifier,
) {
    GCard(modifier.fillMaxWidth()) {
        GText(
            stringResource(
                if (error ==
                    RecommendLoadError.FAILED
                ) {
                    R.string.routine_recommend_load_failed_title
                } else {
                    R.string.routine_recommend_empty_title
                },
            ),
            style = GTheme.typography.section,
        )
        GText(
            stringResource(
                if (error == RecommendLoadError.FAILED) {
                    R.string.routine_recommend_load_failed_message
                } else {
                    R.string.routine_recommend_empty_message
                },
            ),
            color = GTheme.colors.muted,
        )
        GButton(stringResource(R.string.routine_recommend_retry), onRetry, Modifier.fillMaxWidth(), tone = GButtonTone.Neutral)
        GButton(stringResource(R.string.routine_recommend_manual), onCreateRoutine, Modifier.fillMaxWidth(), tone = GButtonTone.Outline)
    }
}

@Composable
internal fun RoutineCard(
    routine: RoutineChoiceUi,
    expanded: Boolean,
    enabled: Boolean,
    onExpand: () -> Unit,
    onToggle: () -> Unit,
    onSwap: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onRestore: (Int) -> Unit,
    modifier: Modifier,
) {
    val colors = GTheme.colors
    GCard(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val selectLabel = stringResource(R.string.routine_recommend_select, routine.name)
            Box(
                Modifier
                    .size(GTheme.spacing.touchTarget)
                    .toggleable(
                        value = routine.isSelected,
                        enabled = enabled && routine.canSelect,
                        role = Role.Checkbox,
                        onValueChange = { onToggle() },
                    ).semantics { contentDescription = selectLabel },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(22.dp)
                        .background(if (routine.isSelected) colors.ink else colors.neutral, RoundedCornerShape(7.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (routine.isSelected) GIcon("check", null, Modifier.size(14.dp), tint = colors.surface)
                }
            }
            Row(
                Modifier
                    .weight(1f)
                    .heightIn(min = GTheme.spacing.touchTarget)
                    .clickable(
                        role = Role.Button,
                        onClickLabel =
                            stringResource(
                                if (expanded) R.string.routine_recommend_collapse else R.string.routine_recommend_expand,
                            ),
                        onClick = onExpand,
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        GText(routine.name, style = GTheme.typography.section)
                        Tag(stringResource(R.string.routine_recommend_times, routine.timesPerWeek))
                        if (routine.nameTaken) Tag(stringResource(R.string.routine_recommend_name_taken), warning = true)
                    }
                    Summary(routine)
                }
                GIcon("down", null, Modifier.rotate(if (expanded) 180f else 0f), tint = colors.muted)
            }
        }
        if (expanded) {
            routine.exercises.forEachIndexed { index, exercise ->
                ExerciseRow(index, exercise, enabled, { onSwap(index) }, { onRemove(index) }, { onRestore(index) })
            }
        }
    }
}

@Composable
private fun Summary(routine: RoutineChoiceUi) {
    val parts =
        routine.remaining
            .map { it.bodyPart }
            .distinct()
            .map { bodyPartLabel(it) }
            .joinToString(" · ")
    val summary = stringResource(R.string.routine_recommend_summary, routine.remaining.size, parts)
    val changed = routine.changedCount
    GText(
        if (changed > 0) "$summary · ${stringResource(R.string.routine_recommend_changed, changed)}" else summary,
        style = GTheme.typography.caption,
        color = GTheme.colors.muted,
    )
}

@Composable
private fun ExerciseRow(
    index: Int,
    exercise: ExerciseChoiceUi,
    enabled: Boolean,
    onSwap: () -> Unit,
    onRemove: () -> Unit,
    onRestore: () -> Unit,
) {
    val colors = GTheme.colors
    val line = colors.line
    // W2 `.gl .it`: 위 구분선, 24 크기 번호 상자(연한 파랑, 모서리 8, 12px 700), 이름 14px 700, 아래 12px 흐림
    Row(
        Modifier
            .fillMaxWidth()
            .drawBehind { drawRect(line, Offset.Zero, Size(size.width, 1.dp.toPx())) }
            .heightIn(min = GTheme.spacing.touchTarget)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(24.dp).background(colors.primarySoft, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) {
            GText("${index + 1}", style = GTheme.typography.lbl.copy(fontWeight = FontWeight.Bold), color = colors.primaryInk)
        }
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            val muted = exercise.removed
            GText(
                exercise.nameKo,
                style = GTheme.typography.option.copy(fontWeight = FontWeight.Bold),
                color = if (muted) colors.muted else colors.text,
            )
            val detail =
                buildList {
                    add(bodyPartLabel(exercise.bodyPart))
                    if (exercise.changed) add(stringResource(R.string.routine_recommend_swapped))
                }.joinToString(" · ")
            androidx.compose.material3.Text(
                detail,
                style = GTheme.typography.lbl,
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (exercise.removed) {
            val description = stringResource(R.string.routine_recommend_restore_description, exercise.nameKo)
            TextButton(onClick = onRestore, enabled = enabled, modifier = Modifier.semantics { contentDescription = description }) {
                GText(stringResource(R.string.routine_recommend_restore), color = colors.primaryInk)
            }
        } else {
            if (exercise.isCardioSlot) Tag(bodyPartLabel(BodyPart.CARDIO))
            if (enabled) {
                GIconButton("sync", stringResource(R.string.routine_recommend_swap, exercise.nameKo), onSwap, tint = colors.muted)
                GIconButton("x", stringResource(R.string.routine_recommend_remove, exercise.nameKo), onRemove, tint = colors.muted)
            }
        }
    }
}

@Composable
private fun Tag(
    text: String,
    warning: Boolean = false,
) {
    val colors = GTheme.colors
    GText(
        text,
        Modifier
            .background(if (warning) colors.trophySoft else colors.primarySoft, RoundedCornerShape(GTheme.radius.chip))
            .padding(horizontal = 8.dp, vertical = 2.dp),
        style = GTheme.typography.caption,
        color = if (warning) colors.trophyInk else colors.primaryInk,
    )
}

/** 안내 문구 아래의 AI 추천 카드(S15P31E101-575 결정 6, 시안 1·5) */
@Composable
private fun AiCard(
    state: AiCardState,
    onOpen: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier,
) {
    val exhausted = state is AiCardState.Exhausted
    GCard(modifier.fillMaxWidth(), color = if (exhausted) GTheme.colors.surface else GTheme.colors.primarySoft, shadow = exhausted) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GCharacter(if (exhausted) "heart" else "wave", Modifier.size(48.dp), contentDescription = null)
            Column(Modifier.weight(1f)) {
                GText(
                    stringResource(if (exhausted) R.string.ai_card_exhausted_title else R.string.ai_card_title),
                    style = GTheme.typography.section,
                )
                GText(
                    stringResource(if (exhausted) R.string.ai_card_exhausted_body else R.string.ai_card_body),
                    color = GTheme.colors.muted,
                )
            }
        }
        when (state) {
            AiCardState.Failed -> {
                GText(stringResource(R.string.ai_card_usage_failed), style = GTheme.typography.caption, color = GTheme.colors.muted)
                GButton(stringResource(R.string.routine_recommend_retry), onRetry, Modifier.fillMaxWidth(), tone = GButtonTone.Outline)
            }
            is AiCardState.Exhausted ->
                GButton(
                    stringResource(R.string.ai_card_resets_on, resetDateLabel(state.resetsOn)),
                    {},
                    Modifier.fillMaxWidth(),
                    enabled = false,
                )
            else -> {
                GButton(
                    stringResource(R.string.ai_card_open),
                    onOpen,
                    Modifier.fillMaxWidth(),
                    enabled = state is AiCardState.Available,
                    tone = GButtonTone.Outline,
                )
                if (state is AiCardState.Available) {
                    GText(
                        stringResource(R.string.ai_card_remaining, state.remainingCount),
                        Modifier.fillMaxWidth(),
                        style = GTheme.typography.caption,
                        color = GTheme.colors.primaryInk,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

/** "11월 16일(월)". 서버가 준 +09:00 날짜 그대로다. 앱이 한국어만 내므로 요일도 한국어로 쓴다 */
@Composable
internal fun resetDateLabel(date: LocalDate): String =
    date.format(DateTimeFormatter.ofPattern(stringResource(R.string.ai_reset_date_pattern), Locale.KOREAN))

@Composable
private fun goalLabel(goal: HealthGoal): String =
    stringResource(
        when (goal) {
            HealthGoal.LOSE -> R.string.routine_recommend_goal_lose
            HealthGoal.MAINTAIN -> R.string.routine_recommend_goal_maintain
            HealthGoal.GAIN -> R.string.routine_recommend_goal_gain
        },
    )

@Composable
private fun bodyPartLabel(bodyPart: BodyPart): String =
    stringResource(
        when (bodyPart) {
            BodyPart.LOWER_BODY -> R.string.exercise_body_lower
            BodyPart.BACK -> R.string.exercise_body_back
            BodyPart.CHEST -> R.string.exercise_body_chest
            BodyPart.SHOULDER -> R.string.exercise_body_shoulder
            BodyPart.ARM -> R.string.exercise_body_arm
            BodyPart.CORE -> R.string.exercise_body_core
            BodyPart.CARDIO -> R.string.exercise_body_cardio
        },
    )
