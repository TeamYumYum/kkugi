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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.component.KkugiBottomCta
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCallout
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GChip
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GIconButton
import com.nyamnyam.designsystem.g.GLoadingState
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.HealthGoal
import com.nyamnyam.feature.workout.data.model.WorkoutStyle

/** 상태와 콜백만 받는 루틴 추천 화면(규칙 screen-no-viewmodel-param, 시안 S15P31E101-490) */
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
                            stringResource(R.string.routine_recommend_guide),
                            Modifier.padding(horizontal = spacing.gutter, vertical = spacing.small),
                            style = GTheme.typography.caption,
                            color = GTheme.colors.muted,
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
    uiState: RoutineRecommendUiState,
    modifier: Modifier,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        GCharacter("laptop", Modifier.size(GTheme.spacing.characterSmall), contentDescription = null)
        Column(Modifier.weight(1f)) {
            val goal = uiState.healthGoal
            GText(
                if (goal == null) {
                    stringResource(R.string.routine_recommend_heading_loading, uiState.timesPerWeek)
                } else {
                    stringResource(R.string.routine_recommend_heading, uiState.timesPerWeek, goalLabel(goal))
                },
                style = GTheme.typography.title,
            )
            if (goal != null) GText(stringResource(R.string.routine_recommend_week_hint), color = GTheme.colors.muted)
        }
    }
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
private fun Notice(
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
private fun RoutineCard(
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
    Row(Modifier.fillMaxWidth().heightIn(min = GTheme.spacing.touchTarget), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(24.dp).background(colors.primarySoft, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) {
            GText("${index + 1}", style = GTheme.typography.caption, color = colors.primaryInk)
        }
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            val muted = exercise.removed
            GText(
                exercise.nameKo,
                style = GTheme.typography.body,
                color = if (muted) colors.muted else colors.text,
            )
            val detail =
                buildList {
                    add(bodyPartLabel(exercise.bodyPart))
                    if (exercise.changed) add(stringResource(R.string.routine_recommend_swapped))
                }.joinToString(" · ")
            androidx.compose.material3.Text(
                detail,
                style = GTheme.typography.caption,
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
