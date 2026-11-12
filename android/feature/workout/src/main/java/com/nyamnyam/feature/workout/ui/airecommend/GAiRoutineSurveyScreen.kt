package com.nyamnyam.feature.workout.ui.airecommend

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.component.KkugiBottomCta
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GCallout
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GChip
import com.nyamnyam.designsystem.g.GErrorState
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTextField
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.AiGoal
import com.nyamnyam.feature.workout.data.model.AiStyle
import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.DiscomfortArea
import com.nyamnyam.feature.workout.data.model.Experience
import com.nyamnyam.feature.workout.data.model.SessionLength
import com.nyamnyam.feature.workout.ui.routinerecommend.resetDateLabel

/** AI 추천 설문·만드는 중·실패 화면(시안 2·3·5, 결정 7·8·10). 상태와 콜백만 받는다 */
@Composable
fun GAiRoutineSurveyScreen(
    uiState: AiRoutineSurveyUiState,
    onBack: () -> Unit,
    onTimesSelected: (Int) -> Unit,
    onStyleSelected: (AiStyle) -> Unit,
    onGoalSelected: (AiGoal) -> Unit,
    onGoalNoteChanged: (String) -> Unit,
    onPartToggled: (PartGroup, BodyPart) -> Unit,
    onUpperBodyToggled: (PartGroup) -> Unit,
    onPartsCleared: (PartGroup) -> Unit,
    onDiscomfortToggled: (DiscomfortArea) -> Unit,
    onDiscomfortNoteChanged: (String) -> Unit,
    onSessionLengthSelected: (SessionLength) -> Unit,
    onExperienceSelected: (Experience) -> Unit,
    onFreeTextChanged: (String) -> Unit,
    onSubmit: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize().background(GTheme.colors.background)) {
        GAppBar(title = stringResource(R.string.ai_survey_title), onBack = onBack, navigationIcon = "x")
        when (uiState.phase) {
            SurveyPhase.SUBMITTING -> Making(Modifier.weight(1f))
            SurveyPhase.FAILED -> {
                val (title, message) =
                    when (uiState.failure) {
                        SurveyFailure.NOT_COUNTED -> R.string.ai_survey_failed_title to R.string.ai_survey_failed_message
                        SurveyFailure.UNCONFIRMED -> R.string.ai_survey_unconfirmed_title to R.string.ai_survey_unconfirmed_message
                        SurveyFailure.IN_PROGRESS -> R.string.ai_survey_in_progress_title to R.string.ai_survey_in_progress_message
                    }
                GErrorState(
                    onRetry = onRetry,
                    modifier = Modifier.weight(1f),
                    title = stringResource(title),
                    message = stringResource(message),
                    retryLabel =
                        stringResource(
                            if (uiState.failure ==
                                SurveyFailure.IN_PROGRESS
                            ) {
                                R.string.ai_survey_in_progress_retry
                            } else {
                                R.string.routine_recommend_retry
                            },
                        ),
                    secondaryLabel = stringResource(R.string.ai_survey_back_to_rule),
                    onSecondary = onBack,
                )
            }
            SurveyPhase.EDITING -> {
                Form(
                    uiState,
                    onTimesSelected,
                    onStyleSelected,
                    onGoalSelected,
                    onGoalNoteChanged,
                    onPartToggled,
                    onUpperBodyToggled,
                    onPartsCleared,
                    onDiscomfortToggled,
                    onDiscomfortNoteChanged,
                    onSessionLengthSelected,
                    onExperienceSelected,
                    onFreeTextChanged,
                    Modifier.weight(1f),
                )
                KkugiBottomCta {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        GButton(stringResource(R.string.ai_survey_submit), onSubmit, Modifier.fillMaxWidth(), enabled = uiState.canSubmit)
                        GText(
                            stringResource(R.string.ai_survey_submit_hint),
                            Modifier.fillMaxWidth(),
                            style = GTheme.typography.caption,
                            color = GTheme.colors.muted,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Form(
    uiState: AiRoutineSurveyUiState,
    onTimesSelected: (Int) -> Unit,
    onStyleSelected: (AiStyle) -> Unit,
    onGoalSelected: (AiGoal) -> Unit,
    onGoalNoteChanged: (String) -> Unit,
    onPartToggled: (PartGroup, BodyPart) -> Unit,
    onUpperBodyToggled: (PartGroup) -> Unit,
    onPartsCleared: (PartGroup) -> Unit,
    onDiscomfortToggled: (DiscomfortArea) -> Unit,
    onDiscomfortNoteChanged: (String) -> Unit,
    onSessionLengthSelected: (SessionLength) -> Unit,
    onExperienceSelected: (Experience) -> Unit,
    onFreeTextChanged: (String) -> Unit,
    modifier: Modifier,
) {
    val input = uiState.input
    val spacing = GTheme.spacing
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = spacing.gutter, vertical = spacing.small),
        verticalArrangement = Arrangement.spacedBy(spacing.gap),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GCharacter("laptop", Modifier.size(spacing.characterSmall), contentDescription = null)
            Column {
                GText(stringResource(R.string.ai_survey_heading), style = GTheme.typography.title)
                val hint = stringResource(R.string.ai_survey_heading_hint)
                val remaining = uiState.remainingCount?.takeIf { !uiState.limitReached }
                GText(
                    if (remaining == null) hint else "$hint ${stringResource(R.string.ai_survey_remaining, remaining)}",
                    color = GTheme.colors.muted,
                )
            }
        }
        if (uiState.limitReached) {
            GCard(Modifier.fillMaxWidth()) {
                GText(stringResource(R.string.ai_survey_limit_title), style = GTheme.typography.section)
                GText(
                    uiState.resetsOn?.let { stringResource(R.string.ai_survey_limit_message, resetDateLabel(it)) }
                        ?: stringResource(R.string.ai_survey_limit_message_no_date),
                    color = GTheme.colors.muted,
                )
            }
        }
        if (uiState.invalid) GCallout(stringResource(R.string.ai_survey_invalid), Modifier.fillMaxWidth())
        Group(stringResource(R.string.ai_survey_times), required = true, hint = stringResource(R.string.ai_survey_times_hint)) {
            (1..7).forEach { times ->
                GChip(stringResource(R.string.ai_survey_times_option, times), input.timesPerWeek == times, { onTimesSelected(times) })
            }
        }
        Group(stringResource(R.string.ai_survey_style), required = true) {
            AiStyle.entries.forEach { style -> GChip(styleLabel(style), input.style == style, { onStyleSelected(style) }) }
        }
        Group(stringResource(R.string.ai_survey_goal), required = true) {
            AiGoal.entries.forEach { goal -> GChip(goalLabel(goal), input.goal == goal, { onGoalSelected(goal) }) }
        }
        if (input.goal == AiGoal.CUSTOM) {
            NoteField(input.goalNote, onGoalNoteChanged, stringResource(R.string.ai_survey_goal_note), NOTE_MAX)
        }
        PartGroup.entries.forEach { group ->
            val parts = input.parts(group)
            Group(
                stringResource(if (group == PartGroup.FOCUS) R.string.ai_survey_focus else R.string.ai_survey_excluded),
                required = false,
                hint = stringResource(if (group == PartGroup.FOCUS) R.string.ai_survey_focus_hint else R.string.ai_survey_excluded_hint),
            ) {
                GChip(stringResource(R.string.ai_survey_parts_none), parts.isEmpty(), { onPartsCleared(group) })
                SurveyChip(
                    stringResource(R.string.ai_survey_parts_upper),
                    parts.containsAll(UPPER_BODY),
                    { onUpperBodyToggled(group) },
                    enabled = UPPER_BODY.all { input.isPartEnabled(group, it) },
                )
                PART_ORDER.forEach { part ->
                    SurveyChip(
                        bodyPartLabel(part),
                        part in parts,
                        { onPartToggled(group, part) },
                        enabled = input.isPartEnabled(group, part),
                    )
                }
            }
        }
        // 모든 부위를 빼면 후보가 없어 서버가 거절한다. 제출을 막고 이유를 보인다(리뷰 F5)
        if (input.excludesEverything) {
            GText(stringResource(R.string.ai_survey_excludes_everything), color = GTheme.colors.danger)
        }
        Group(
            stringResource(R.string.ai_survey_discomfort),
            required = false,
            hint = stringResource(R.string.ai_survey_discomfort_hint),
        ) {
            DiscomfortArea.entries.forEach { area ->
                GChip(discomfortLabel(area), area in input.discomfort, { onDiscomfortToggled(area) })
            }
        }
        if (DiscomfortArea.CUSTOM in input.discomfort) {
            NoteField(input.discomfortNote, onDiscomfortNoteChanged, stringResource(R.string.ai_survey_discomfort_note), NOTE_MAX)
        }
        Group(stringResource(R.string.ai_survey_session), required = true) {
            SessionLength.entries.forEach { length ->
                GChip(sessionLabel(length), input.sessionLength == length, { onSessionLengthSelected(length) })
            }
        }
        Group(stringResource(R.string.ai_survey_experience), required = true) {
            Experience.entries.forEach { experience ->
                GChip(experienceLabel(experience), input.experience == experience, { onExperienceSelected(experience) })
            }
        }
        GCard(Modifier.fillMaxWidth()) {
            GTextField(
                value = input.freeText,
                onValueChange = onFreeTextChanged,
                label = stringResource(R.string.ai_survey_free_text),
                placeholder = stringResource(R.string.ai_survey_free_text_placeholder),
                singleLine = false,
                supportingText = stringResource(R.string.ai_survey_count, input.freeText.length, FREE_TEXT_MAX),
            )
        }
    }
}

/** 비활성이면 G 비활성 색으로 그려 눌리지 않는 칩임을 보인다(리뷰 F7). `GChip`은 비활성 색을 바꾸지 않는다 */
@Composable
private fun SurveyChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    enabled: Boolean,
) {
    GChip(
        text,
        selected,
        onClick,
        enabled = enabled,
        containerColor = if (enabled) null else GTheme.colors.neutral,
        contentColor = if (enabled) null else GTheme.colors.disabled,
    )
}

/** 항목 하나. 필수면 제목 끝에 별표를 붙이고, 읽어 줄 때는 "필수"로 읽는다 */
@Composable
private fun Group(
    title: String,
    required: Boolean,
    hint: String? = null,
    chips: @Composable () -> Unit,
) {
    GCard(Modifier.fillMaxWidth()) {
        val description = stringResource(R.string.ai_survey_required_description, title)
        GText(
            if (required) stringResource(R.string.ai_survey_required, title) else title,
            Modifier.semantics {
                heading()
                if (required) contentDescription = description
            },
            style = GTheme.typography.section,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { chips() }
        if (hint != null) GText(hint, style = GTheme.typography.caption, color = GTheme.colors.muted)
    }
}

@Composable
private fun NoteField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    max: Int,
) {
    GTextField(
        value = value,
        onValueChange = onValueChange,
        label = label,
        modifier = Modifier.fillMaxWidth(),
        isError = value.isBlank(),
        supportingText = stringResource(R.string.ai_survey_count, value.length, max),
    )
}

/** 만드는 중(결정 8). 나가도 서버는 계속 만들고, 설문에 다시 들어오거나 다시 시도하면 먼저 그 추천을 찾는다 */
@Composable
private fun Making(modifier: Modifier) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        GCharacter("laptop", Modifier.size(160.dp), contentDescription = stringResource(R.string.ai_survey_loading_description))
        GText(stringResource(R.string.ai_survey_loading_title), style = GTheme.typography.title, textAlign = TextAlign.Center)
        GText(
            stringResource(R.string.ai_survey_loading_hint),
            style = GTheme.typography.caption,
            color = GTheme.colors.muted,
            textAlign = TextAlign.Center,
        )
    }
}

/** 시안 순서. 상체 넷 다음 하체·코어·유산소 */
private val PART_ORDER =
    listOf(BodyPart.CHEST, BodyPart.BACK, BodyPart.SHOULDER, BodyPart.ARM, BodyPart.LOWER_BODY, BodyPart.CORE, BodyPart.CARDIO)

@Composable
private fun styleLabel(style: AiStyle) =
    stringResource(
        when (style) {
            AiStyle.FULL_BODY -> R.string.ai_survey_style_full_body
            AiStyle.SPLIT -> R.string.ai_survey_style_split
            AiStyle.ANY -> R.string.ai_survey_style_any
        },
    )

@Composable
private fun goalLabel(goal: AiGoal) =
    stringResource(
        when (goal) {
            AiGoal.STRENGTH -> R.string.ai_survey_goal_strength
            AiGoal.WEIGHT_LOSS -> R.string.ai_survey_goal_weight_loss
            AiGoal.ENDURANCE -> R.string.ai_survey_goal_endurance
            AiGoal.HEALTH -> R.string.ai_survey_goal_health
            AiGoal.CUSTOM -> R.string.ai_survey_custom
        },
    )

@Composable
private fun discomfortLabel(area: DiscomfortArea) =
    stringResource(
        when (area) {
            DiscomfortArea.NECK -> R.string.ai_survey_discomfort_neck
            DiscomfortArea.SHOULDER -> R.string.ai_survey_discomfort_shoulder
            DiscomfortArea.ELBOW -> R.string.ai_survey_discomfort_elbow
            DiscomfortArea.WRIST -> R.string.ai_survey_discomfort_wrist
            DiscomfortArea.LOWER_BACK -> R.string.ai_survey_discomfort_lower_back
            DiscomfortArea.KNEE -> R.string.ai_survey_discomfort_knee
            DiscomfortArea.ANKLE -> R.string.ai_survey_discomfort_ankle
            DiscomfortArea.CUSTOM -> R.string.ai_survey_custom
        },
    )

@Composable
private fun sessionLabel(length: SessionLength) =
    stringResource(
        when (length) {
            SessionLength.UP_TO_30 -> R.string.ai_survey_session_up_to_30
            SessionLength.FROM_30_TO_45 -> R.string.ai_survey_session_30_45
            SessionLength.FROM_45_TO_60 -> R.string.ai_survey_session_45_60
            SessionLength.OVER_60 -> R.string.ai_survey_session_over_60
        },
    )

@Composable
private fun experienceLabel(experience: Experience) =
    stringResource(
        when (experience) {
            Experience.NONE -> R.string.ai_survey_experience_none
            Experience.UNDER_6_MONTHS -> R.string.ai_survey_experience_under_6_months
            Experience.FROM_6_MONTHS_TO_2_YEARS -> R.string.ai_survey_experience_6_months_2_years
            Experience.OVER_2_YEARS -> R.string.ai_survey_experience_over_2_years
        },
    )

@Composable
private fun bodyPartLabel(bodyPart: BodyPart) =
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
