package com.nyamnyam.feature.workout.ui.airecommend

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GHero
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GProgressBar
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.AiGoal
import com.nyamnyam.feature.workout.data.model.AiStyle
import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.DiscomfortArea
import com.nyamnyam.feature.workout.data.model.Experience
import com.nyamnyam.feature.workout.data.model.SessionLength
import com.nyamnyam.feature.workout.data.model.isServerBlank
import com.nyamnyam.feature.workout.ui.routinerecommend.DANGER_INK
import com.nyamnyam.feature.workout.ui.routinerecommend.FChip
import com.nyamnyam.feature.workout.ui.routinerecommend.FOOT_SPACE
import com.nyamnyam.feature.workout.ui.routinerecommend.HintFoot
import com.nyamnyam.feature.workout.ui.routinerecommend.RecommendFailContent
import com.nyamnyam.feature.workout.ui.routinerecommend.bodyPartLabel
import com.nyamnyam.feature.workout.ui.routinerecommend.failTitleStyle
import com.nyamnyam.feature.workout.ui.routinerecommend.recCard
import com.nyamnyam.feature.workout.ui.routinerecommend.resetDateLabel
import com.nyamnyam.feature.workout.ui.routinerecommend.t3Style
import com.nyamnyam.feature.workout.ui.routinerecommend.t4Style
import com.nyamnyam.feature.workout.ui.routinerecommend.topicParticle

/** AI 설문 화면의 콜백. 기본값은 아무것도 하지 않는다 */
data class AiRoutineSurveyActions(
    val onBack: () -> Unit = {},
    val onTimesSelected: (Int) -> Unit = {},
    val onStyleSelected: (AiStyle) -> Unit = {},
    val onGoalSelected: (AiGoal) -> Unit = {},
    val onGoalNoteChanged: (String) -> Unit = {},
    val onPartToggled: (PartGroup, BodyPart) -> Unit = { _, _ -> },
    val onUpperBodyToggled: (PartGroup) -> Unit = {},
    val onPartsCleared: (PartGroup) -> Unit = {},
    val onDiscomfortToggled: (DiscomfortArea) -> Unit = {},
    val onDiscomfortCleared: () -> Unit = {},
    val onDiscomfortNoteChanged: (String) -> Unit = {},
    val onSessionLengthSelected: (SessionLength) -> Unit = {},
    val onExperienceSelected: (Experience) -> Unit = {},
    val onFreeTextChanged: (String) -> Unit = {},
    val onSubmit: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onFailureDismissed: () -> Unit = {},
    val onOpenRuleRecommend: () -> Unit = {},
    val onCreateRoutine: () -> Unit = {},
)

/**
 * AI 추천 설문·기다림·실패 화면(REQ-WORKOUT-01, 시안 화면 설계 2 W48a 안 A·W50·W51). 상태와 콜백만 받는다.
 * 설문 배치는 [layout]이 정한다([SurveyLayout]). 처음 값이 있는 항목은 미리 골라 두고, 고르지 않은 필수 항목이 있으면 단추를 막고 이유를 단추 위에 적는다.
 * 같은 회원이 다른 기기에서 추천을 받는 중이면(409) 실패 화면 대신 "이미 추천을 만들고 있어요"를 보인다.
 */
@Composable
fun GAiRoutineSurveyScreen(
    uiState: AiRoutineSurveyUiState,
    actions: AiRoutineSurveyActions,
    modifier: Modifier = Modifier,
    layout: SurveyLayout = SurveyLayout.FORM,
) {
    when (uiState.phase) {
        SurveyPhase.SUBMITTING -> Waiting(uiState.input, modifier)
        SurveyPhase.FAILED -> Failed(uiState, actions, modifier)
        SurveyPhase.EDITING -> Form(uiState, actions, layout, modifier)
    }
}

/**
 * 설문 입력 화면의 배치. 사용자 검토용으로 넷을 두고 기본은 [FORM]이다.
 * - [FORM]: 아홉 항목을 한 화면에 쌓는다(시안 W48a 안 A).
 * - [ESSENTIALS_FIRST]: 필수 다섯 항목을 펼치고, 선택 네 항목은 "더 자세히 알려 주기" 아래에 접는다.
 * - [SUMMARY_FIRST]: 처음 값이 있는 필수 항목은 한 줄 요약으로 접고 누르면 펼친다. 비어 있는 운동 경력만 펼친다. 선택 항목은 접는다.
 * - [STEPS]: 1단계에 필수, 2단계에 선택 항목을 둔다.
 */
enum class SurveyLayout { FORM, ESSENTIALS_FIRST, SUMMARY_FIRST, STEPS }

@Composable
private fun Form(
    uiState: AiRoutineSurveyUiState,
    actions: AiRoutineSurveyActions,
    layout: SurveyLayout,
    modifier: Modifier,
) {
    var step by rememberSaveable { mutableIntStateOf(1) }
    val secondStep = layout == SurveyLayout.STEPS && step == 2
    BackHandler(enabled = secondStep) { step = 1 }
    val remaining = uiState.remainingCount?.takeIf { !uiState.limitReached }
    val lastStep = layout != SurveyLayout.STEPS || step == 2
    FormScaffold(
        uiState = uiState,
        onBack = if (secondStep) ({ step = 1 }) else actions.onBack,
        modifier = modifier,
        foot = { footModifier ->
            if (lastStep) {
                HintFoot(submitHint(uiState), footModifier) {
                    GButton(
                        if (uiState.canSubmit && remaining != null) {
                            stringResource(R.string.w_rec_submit_remaining, remaining)
                        } else {
                            stringResource(R.string.w_rec_submit)
                        },
                        actions.onSubmit,
                        Modifier.fillMaxWidth(),
                        enabled = uiState.canSubmit,
                    )
                }
            } else {
                val ready = uiState.input.requiredReady
                HintFoot(if (ready) null else submitHint(uiState), footModifier) {
                    GButton(stringResource(R.string.w_rec_next), { step = 2 }, Modifier.fillMaxWidth(), enabled = ready)
                }
            }
        },
    ) {
        when (layout) {
            SurveyLayout.FORM -> {
                GText(
                    stringResource(R.string.w_rec_survey_intro),
                    style = t4Style().copy(lineHeight = 1.45.em),
                    color = GTheme.colors.muted,
                )
                RequiredQuestions(uiState, actions)
                OptionalQuestions(uiState.input, actions)
            }
            SurveyLayout.ESSENTIALS_FIRST -> {
                RequiredQuestions(uiState, actions)
                MoreSection(uiState.input, actions)
            }
            SurveyLayout.SUMMARY_FIRST -> {
                SummaryCard(uiState, actions)
                ExperienceQuestion(uiState.input, actions)
                MoreSection(uiState.input, actions)
            }
            SurveyLayout.STEPS -> {
                StepLabel(step)
                if (step == 1) RequiredQuestions(uiState, actions) else OptionalQuestions(uiState.input, actions)
            }
        }
    }
}

/** 앱 바(남은 횟수), 스크롤되는 질문 열, 바닥 단추 */
@Composable
private fun FormScaffold(
    uiState: AiRoutineSurveyUiState,
    onBack: () -> Unit,
    modifier: Modifier,
    foot: @Composable (Modifier) -> Unit,
    content: @Composable () -> Unit,
) {
    val colors = GTheme.colors
    val gutter = GTheme.spacing.gutter
    val remaining = uiState.remainingCount?.takeIf { !uiState.limitReached }
    Box(modifier.fillMaxSize().background(colors.background)) {
        Column(Modifier.fillMaxSize()) {
            GAppBar(
                title = stringResource(R.string.w_rec_ai_title),
                onBack = onBack,
                action = {
                    if (remaining != null) {
                        GText(stringResource(R.string.w_rec_ai_remaining, remaining), style = t4Style(), color = colors.muted)
                    }
                },
                modifier = Modifier.padding(start = gutter, end = gutter, top = 6.dp),
            )
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = gutter, end = gutter, top = 7.dp, bottom = SURVEY_FOOT_SPACE.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) { content() }
        }
        foot(Modifier.align(Alignment.BottomCenter))
    }
}

/** 필수 다섯 항목: 주당 횟수, 운동 방식, 목표, 한 번의 운동 시간, 운동 경력 */
@Composable
private fun RequiredQuestions(
    uiState: AiRoutineSurveyUiState,
    actions: AiRoutineSurveyActions,
) {
    val input = uiState.input
    Question(
        stringResource(R.string.w_rec_q_times),
        required = true,
        sub = if (input.timesPerWeek == uiState.weeklyTimes) stringResource(R.string.w_rec_q_times_from) else null,
    )
    TimesChips(input, actions)
    Question(stringResource(R.string.w_rec_q_style), required = true)
    StyleChips(input, actions)
    Question(
        stringResource(R.string.w_rec_q_goal),
        required = true,
        sub = if (input.goal != null && input.goal == uiState.profileGoal) stringResource(R.string.w_rec_q_goal_from) else null,
    )
    GoalChips(input, actions)
    Question(stringResource(R.string.w_rec_q_session), required = true)
    SessionChips(input, actions)
    ExperienceQuestion(input, actions)
}

/** 선택 네 항목: 집중할 부위, 빼고 싶은 부위, 통증이나 불편한 곳, 자유 입력 */
@Composable
private fun OptionalQuestions(
    input: AiSurveyInput,
    actions: AiRoutineSurveyActions,
) {
    val colors = GTheme.colors
    PartGroup.entries.forEach { group -> Parts(input, group, actions) }
    if (input.focus.isNotEmpty()) {
        val blocked = partsLabel(input.focus)
        GText(
            stringResource(R.string.w_rec_q_excluded_blocked, blocked, topicParticle(blocked)),
            style = t4Style(),
            color = colors.muted,
        )
    }
    Question(stringResource(R.string.w_rec_q_discomfort), required = false, sub = stringResource(R.string.w_rec_q_multi))
    Chips {
        SurveyChip(
            stringResource(R.string.w_rec_q_discomfort_none),
            input.discomfort.isEmpty(),
            actions.onDiscomfortCleared,
            check = false,
        )
        DiscomfortArea.entries.forEach { area ->
            SurveyChip(discomfortLabel(area), area in input.discomfort, { actions.onDiscomfortToggled(area) })
        }
    }
    if (DiscomfortArea.CUSTOM in input.discomfort) {
        NoteField(input.discomfortNote, actions.onDiscomfortNoteChanged, stringResource(R.string.ai_survey_discomfort_note))
    }
    Question(
        stringResource(R.string.w_rec_q_free),
        required = false,
        sub = stringResource(R.string.w_rec_q_count, input.freeText.length, FREE_TEXT_MAX),
    )
    SurveyField(
        value = input.freeText,
        onValueChange = actions.onFreeTextChanged,
        label = stringResource(R.string.w_rec_q_free),
        singleLine = false,
        modifier = Modifier.heightIn(min = 62.dp),
    )
    GText(stringResource(R.string.w_rec_q_free_hint), style = t4Style().copy(lineHeight = 1.45.em), color = colors.muted)
}

@Composable
private fun ExperienceQuestion(
    input: AiSurveyInput,
    actions: AiRoutineSurveyActions,
) {
    Question(stringResource(R.string.w_rec_q_experience), required = true)
    Chips {
        Experience.entries.forEach { experience ->
            SurveyChip(experienceLabel(experience), input.experience == experience, { actions.onExperienceSelected(experience) })
        }
    }
}

@Composable
private fun TimesChips(
    input: AiSurveyInput,
    actions: AiRoutineSurveyActions,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        (MIN_TIMES..MAX_TIMES).forEach { times ->
            FChip(
                stringResource(R.string.ai_survey_times_option, times),
                input.timesPerWeek == times,
                { actions.onTimesSelected(times) },
                Modifier.weight(1f),
                height = 32.dp,
                horizontalPadding = 0.dp,
            )
        }
    }
}

@Composable
private fun StyleChips(
    input: AiSurveyInput,
    actions: AiRoutineSurveyActions,
) {
    Chips {
        AiStyle.entries.forEach { style -> SurveyChip(styleLabel(style), input.style == style, { actions.onStyleSelected(style) }) }
    }
}

@Composable
private fun GoalChips(
    input: AiSurveyInput,
    actions: AiRoutineSurveyActions,
) {
    Chips {
        AiGoal.entries.forEach { goal -> SurveyChip(goalLabel(goal), input.goal == goal, { actions.onGoalSelected(goal) }) }
    }
    if (input.goal == AiGoal.CUSTOM) {
        NoteField(input.goalNote, actions.onGoalNoteChanged, stringResource(R.string.ai_survey_goal_note))
    }
}

@Composable
private fun SessionChips(
    input: AiSurveyInput,
    actions: AiRoutineSurveyActions,
) {
    Chips {
        SessionLength.entries.forEach { length ->
            SurveyChip(sessionLabel(length), input.sessionLength == length, { actions.onSessionLengthSelected(length) })
        }
    }
}

/**
 * "더 자세히 알려 주기 · 선택" 접는 줄. 고른 선택 항목이 있으면 그 수를 오른쪽에 적는다.
 * 처음에는 접혀 있고, 고른 것이 있으면 펼친 채로 시작해 무엇을 골랐는지 보인다
 */
@Composable
private fun MoreSection(
    input: AiSurveyInput,
    actions: AiRoutineSurveyActions,
) {
    val picked = input.optionalCount
    var open by rememberSaveable { mutableStateOf(picked > 0) }
    ExpandRow(
        title = stringResource(R.string.w_rec_more_title),
        tag = stringResource(R.string.w_rec_q_optional),
        value = if (picked > 0) stringResource(R.string.w_rec_more_count, picked) else null,
        open = open,
        onClick = { open = !open },
        modifier = Modifier.padding(top = 10.dp),
    )
    if (open) OptionalQuestions(input, actions)
}

/** 처음 값이 있는 필수 항목의 요약 카드. 한 줄에 항목 이름과 지금 값을 적고, 누르면 그 줄 아래에 칩을 펼친다. 한 번에 한 줄만 펼친다 */
@Composable
private fun SummaryCard(
    uiState: AiRoutineSurveyUiState,
    actions: AiRoutineSurveyActions,
) {
    val input = uiState.input
    var openRow by rememberSaveable { mutableStateOf<String?>(null) }
    val rows =
        listOf(
            SummaryItem(
                SUMMARY_TIMES,
                stringResource(R.string.w_rec_q_times),
                stringResource(R.string.ai_survey_times_option, input.timesPerWeek),
            ),
            SummaryItem(SUMMARY_STYLE, stringResource(R.string.w_rec_q_style), styleLabel(input.style)),
            SummaryItem(SUMMARY_GOAL, stringResource(R.string.w_rec_q_goal), input.goal?.let { goalLabel(it) }.orEmpty()),
            SummaryItem(SUMMARY_SESSION, stringResource(R.string.w_rec_q_session), sessionLabel(input.sessionLength)),
        )
    Column(Modifier.fillMaxWidth().recCard().padding(horizontal = 14.dp, vertical = 2.dp)) {
        rows.forEachIndexed { index, item ->
            val open = openRow == item.key
            SummaryRow(item.title, item.value, open, divided = index > 0, onClick = { openRow = if (open) null else item.key })
            if (open) {
                Column(Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    when (item.key) {
                        SUMMARY_TIMES -> TimesChips(input, actions)
                        SUMMARY_STYLE -> StyleChips(input, actions)
                        SUMMARY_GOAL -> GoalChips(input, actions)
                        else -> SessionChips(input, actions)
                    }
                }
            }
        }
    }
}

private data class SummaryItem(
    val key: String,
    val title: String,
    val value: String,
)

/** 요약 카드의 한 줄: 흐린 항목 이름, 오른쪽 진한 값과 꺾쇠(펼치면 위, 접으면 아래) */
@Composable
private fun SummaryRow(
    title: String,
    value: String,
    open: Boolean,
    divided: Boolean,
    onClick: () -> Unit,
) {
    val colors = GTheme.colors
    val line = colors.line
    val state = stringResource(if (open) R.string.w_rec_expanded else R.string.w_rec_collapsed)
    Row(
        Modifier
            .fillMaxWidth()
            .drawBehind { if (divided) drawRect(line, Offset.Zero, Size(size.width, 1.dp.toPx())) }
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .semantics { stateDescription = state },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GText(title, Modifier.weight(1f), style = GTheme.typography.body, color = colors.muted)
        GText(value, style = GTheme.typography.body.copy(fontWeight = FontWeight.Bold))
        Chevron(open)
    }
}

/** 접는 줄: 제목(700), 흐린 꼬리표, 오른쪽 파란 값과 꺾쇠 */
@Composable
private fun ExpandRow(
    title: String,
    tag: String,
    value: String?,
    open: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = GTheme.colors
    val state = stringResource(if (open) R.string.w_rec_expanded else R.string.w_rec_collapsed)
    Row(
        modifier
            .fillMaxWidth()
            .recCard()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 52.dp)
            .padding(horizontal = 14.dp)
            .semantics { stateDescription = state },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GText(title, style = GTheme.typography.body.copy(fontWeight = FontWeight.Bold))
        GText(tag, style = t4Style(), color = colors.muted)
        Box(Modifier.weight(1f))
        if (value != null) GText(value, style = t4Style(), color = colors.primaryInk)
        Chevron(open)
    }
}

/** 오른쪽 꺾쇠를 돌려 펼침(위)과 접힘(아래)을 보인다 */
@Composable
private fun Chevron(open: Boolean) {
    GIcon("chev", null, Modifier.rotate(if (open) -90f else 90f), tint = GTheme.colors.disabled, size = 13.dp)
}

/** 단계 배치의 위쪽 "1 / 2", 2단계는 "2 / 2 · 선택" */
@Composable
private fun StepLabel(step: Int) {
    val text = if (step == 1) stringResource(R.string.w_rec_step, 1, 2) else stringResource(R.string.w_rec_step_optional, 2, 2)
    GText(text, style = t4Style(), color = GTheme.colors.muted)
}

/** 선택 항목 가운데 고른 것의 수. 집중할 부위·빼고 싶은 부위·통증·자유 입력을 하나씩 센다 */
private val AiSurveyInput.optionalCount: Int
    get() = listOf(focus.isNotEmpty(), excluded.isNotEmpty(), discomfort.isNotEmpty(), freeText.isNotBlank()).count { it }

/** 필수 항목만 다 채웠는가. 단계 배치의 "다음" 단추가 쓴다 */
private val AiSurveyInput.requiredReady: Boolean
    get() = goal != null && experience != null && !(goal == AiGoal.CUSTOM && goalNote.isServerBlank())

private const val SUMMARY_TIMES = "times"
private const val SUMMARY_STYLE = "style"
private const val SUMMARY_GOAL = "goal"
private const val SUMMARY_SESSION = "session"

/** 단추 위 한 줄. 막힌 이유가 있으면 그것을, 없으면 받으면 횟수가 1번 준다는 것을 적는다 */
@Composable
private fun submitHint(uiState: AiRoutineSurveyUiState): String {
    val input = uiState.input
    return when {
        uiState.limitReached ->
            uiState.resetsOn?.let { stringResource(R.string.w_rec_submit_limit, resetDateLabel(it)) }
                ?: stringResource(R.string.w_rec_submit_limit_no_date)
        uiState.invalid -> stringResource(R.string.ai_survey_invalid)
        input.goal == null -> stringResource(R.string.w_rec_submit_need_goal)
        input.goal == AiGoal.CUSTOM && input.goalNote.isServerBlank() -> stringResource(R.string.w_rec_submit_need_goal_note)
        input.excludesEverything -> stringResource(R.string.ai_survey_excludes_everything)
        DiscomfortArea.CUSTOM in input.discomfort && input.discomfortNote.isServerBlank() ->
            stringResource(R.string.w_rec_submit_need_discomfort_note)
        input.experience == null -> stringResource(R.string.w_rec_submit_need_experience)
        else -> stringResource(R.string.w_rec_submit_hint)
    }
}

/** 집중할 부위·빼고 싶은 부위. 반대쪽에서 고른 부위는 줄을 그어 막는다 */
@Composable
private fun Parts(
    input: AiSurveyInput,
    group: PartGroup,
    actions: AiRoutineSurveyActions,
) {
    val parts = input.parts(group)
    Question(
        stringResource(if (group == PartGroup.FOCUS) R.string.w_rec_q_focus else R.string.w_rec_q_excluded),
        required = false,
        sub = stringResource(R.string.w_rec_q_multi),
    )
    Chips {
        SurveyChip(stringResource(R.string.ai_survey_parts_none), parts.isEmpty(), { actions.onPartsCleared(group) }, check = false)
        SurveyChip(
            stringResource(R.string.ai_survey_parts_upper),
            parts.containsAll(UPPER_BODY),
            { actions.onUpperBodyToggled(group) },
            enabled = UPPER_BODY.all { input.isPartEnabled(group, it) },
        )
        PART_ORDER.forEach { part ->
            SurveyChip(
                bodyPartLabel(part),
                part in parts,
                { actions.onPartToggled(group, part) },
                enabled = input.isPartEnabled(group, part),
            )
        }
    }
}

/** 고른 부위 이름. 상체 넷을 다 골랐으면 "상체 전체"로 묶는다 */
@Composable
private fun partsLabel(parts: Set<BodyPart>): String {
    val upper = parts.containsAll(UPPER_BODY)
    val labels = mutableListOf<String>()
    if (upper) labels += stringResource(R.string.ai_survey_parts_upper)
    PART_ORDER.filter { it in parts && !(upper && it in UPPER_BODY) }.forEach { labels += bodyPartLabel(it) }
    return labels.joinToString(", ")
}

/** `qh`: 높이 20, 13px 700 제목, 분홍 "필수" 또는 흐린 "선택", 오른쪽 `.t4` 설명. 낭독기는 "목표, 필수"로 읽는다 */
@Composable
private fun Question(
    title: String,
    required: Boolean,
    sub: String? = null,
) {
    val colors = GTheme.colors
    val description = stringResource(R.string.ai_survey_required_description, title)
    Row(
        Modifier.fillMaxWidth().padding(top = 4.dp).heightIn(min = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GText(
            title,
            Modifier.semantics {
                heading()
                if (required) contentDescription = description
            },
            style = GTheme.typography.body.copy(fontWeight = FontWeight.Bold),
        )
        GText(
            stringResource(if (required) R.string.w_rec_q_required else R.string.w_rec_q_optional),
            style = t4Style(),
            color = if (required) DANGER_INK else colors.muted,
        )
        Box(Modifier.weight(1f))
        if (sub != null) GText(sub, style = t4Style(), color = colors.muted)
    }
}

/** `chs`: 간격 5로 줄을 바꿔 쌓는다 */
@Composable
private fun Chips(content: @Composable () -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) { content() }
}

/** `chs`의 칩: 높이 30, 좌우 11, 12.5px. 고르면 체크(12)를 붙인다. "선택 안 함"·"없음"은 체크가 없다 */
@Composable
private fun SurveyChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
    check: Boolean = true,
) {
    FChip(
        text,
        selected,
        onClick,
        enabled = enabled,
        height = 30.dp,
        horizontalPadding = 11.dp,
        fontSize = 12.5f,
        check = check,
    )
}

/** "직접 입력"을 고르면 칩 아래에 여는 30자 입력칸. 글자 수를 아래에 적는다 */
@Composable
private fun NoteField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SurveyField(value, onValueChange, label, singleLine = true)
        GText(
            stringResource(R.string.w_rec_q_count, value.length, NOTE_MAX),
            style = t4Style(),
            color = if (value.isServerBlank()) DANGER_INK else GTheme.colors.muted,
        )
    }
}

/** `.field`: 흰 바탕, 모서리 14, 안쪽 1.5 테두리(#E9ECEF, 입력 중 #5AA5F0), 안쪽 10·12, 13px */
@Composable
private fun SurveyField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    singleLine: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = GTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(14.dp)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier =
            modifier
                .fillMaxWidth()
                .background(colors.surface, shape)
                .border(1.5.dp, if (focused) colors.primary else colors.line, shape)
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .semantics { contentDescription = label },
        textStyle = GTheme.typography.body.copy(color = colors.text),
        singleLine = singleLine,
        interactionSource = interaction,
        cursorBrush = SolidColor(colors.primaryInk),
    )
}

/**
 * W50 `waitScr`: 뒤로 아이콘 없는 "AI 추천", 하늘색 모눈 상자(높이 210) 안의 꾸기 `laptop` 160, "꾸기가 루틴을 짜고 있어요",
 * 70% 폭 진행 막대, "길면 1분쯤 걸려요", 고른 내용 요약 카드, 받았을 때만 횟수가 준다는 안내.
 * 진행 막대는 기다린 시간(최대 55초, D54)만큼 차오른다. 서버의 실제 진행률이 아니다.
 */
@Composable
private fun Waiting(
    input: AiSurveyInput,
    modifier: Modifier,
) {
    val colors = GTheme.colors
    val progress = remember { Animatable(WAIT_START) }
    LaunchedEffect(Unit) { progress.animateTo(WAIT_END, tween(WAIT_MILLIS, easing = LinearEasing)) }
    Column(
        modifier
            .fillMaxSize()
            .background(colors.background)
            .verticalScroll(rememberScrollState())
            .padding(start = GTheme.spacing.gutter, end = GTheme.spacing.gutter, top = 6.dp, bottom = FOOT_SPACE.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        GAppBar(title = stringResource(R.string.w_rec_ai_title))
        GHero(Modifier.padding(top = 6.dp).fillMaxWidth().height(210.dp), contentAlignment = Alignment.Center) {
            // GHero의 안쪽 상자는 내용 크기라서, 영역을 채운 상자 안에서 가운데에 둔다(시안 W50은 그림이 가운데다)
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                GCharacter(
                    "laptop",
                    Modifier.size(160.dp),
                    contentDescription = stringResource(R.string.ai_survey_loading_description),
                )
            }
        }
        GText(stringResource(R.string.w_rec_wait_title), style = failTitleStyle(), textAlign = TextAlign.Center)
        GProgressBar(progress.value, Modifier.fillMaxWidth(WAIT_BAR_WIDTH))
        GText(
            stringResource(R.string.w_rec_wait_time),
            style = GTheme.typography.body.copy(fontSize = 12.5.sp),
            color = colors.muted,
        )
        Column(
            Modifier
                .fillMaxWidth()
                .recCard()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            GText(stringResource(R.string.w_rec_wait_picked), style = t4Style(), color = colors.muted)
            // 한글은 공백과 상관없이 글자 단위로 줄이 바뀐다. 항목을 따로 그려 "무릎 불/편"처럼 항목 안에서 갈리지 않게 한다
            val parts = pickedSummary(input)
            FlowRow {
                parts.forEachIndexed { index, part ->
                    GText(
                        if (index < parts.lastIndex) "$part · " else part,
                        style = t3Style().copy(fontSize = 12.5.sp),
                        color = colors.subtleText,
                    )
                }
            }
        }
        GText(
            stringResource(R.string.w_rec_wait_note),
            style = t4Style().copy(lineHeight = 1.5.em),
            color = colors.muted,
            textAlign = TextAlign.Center,
        )
    }
}

/** "주 3회 · 체중 감량 · 45~60분 · 집중 가슴 · 무릎 불편". 방식은 상관없음이면 뺀다. 직접 입력은 적은 글을 쓴다 */
@Composable
private fun pickedSummary(input: AiSurveyInput): List<String> {
    val parts = mutableListOf(stringResource(R.string.w_rec_pick_times, input.timesPerWeek))
    if (input.style != AiStyle.ANY) parts += styleLabel(input.style)
    input.goal?.let { goal -> parts += if (goal == AiGoal.CUSTOM) input.goalNote.trim() else goalLabel(goal) }
    parts += sessionLabel(input.sessionLength)
    if (input.focus.isNotEmpty()) parts += stringResource(R.string.w_rec_pick_focus, partsLabel(input.focus))
    if (input.excluded.isNotEmpty()) parts += stringResource(R.string.w_rec_pick_excluded, partsLabel(input.excluded))
    if (input.discomfort.isNotEmpty()) {
        val areas =
            DiscomfortArea.entries
                .filter { it in input.discomfort }
                .map { if (it == DiscomfortArea.CUSTOM) input.discomfortNote.trim() else discomfortLabel(it) }
        parts += stringResource(R.string.w_rec_pick_discomfort, areas.joinToString("·"))
    }
    return parts.filter { it.isNotBlank() }
}

/**
 * W51 `failScr`: "이번엔 루틴을 짜지 못했어요". 횟수가 줄지 않았다는 것을 숫자로 먼저 알리고, 다시 시도·규칙 추천 보기·루틴 직접 만들기를 둔다.
 * 만들어졌는지 모르면 횟수 이야기를 하지 않는다(리뷰 F1). 409면 "이미 추천을 만들고 있어요"와 "다시 확인"이다.
 */
@Composable
private fun Failed(
    uiState: AiRoutineSurveyUiState,
    actions: AiRoutineSurveyActions,
    modifier: Modifier,
) {
    val inProgress = uiState.failure == SurveyFailure.IN_PROGRESS
    val count = uiState.remainingCount
    RecommendFailContent(
        title =
            stringResource(
                when (uiState.failure) {
                    SurveyFailure.NOT_COUNTED -> R.string.w_rec_ai_fail_title
                    SurveyFailure.UNCONFIRMED -> R.string.w_rec_ai_unconfirmed_title
                    SurveyFailure.IN_PROGRESS -> R.string.w_rec_ai_in_progress_title
                },
            ),
        body =
            when (uiState.failure) {
                SurveyFailure.NOT_COUNTED ->
                    if (count != null) {
                        stringResource(R.string.w_rec_ai_fail_body, count)
                    } else {
                        stringResource(R.string.w_rec_ai_fail_body_no_count)
                    }
                SurveyFailure.UNCONFIRMED -> stringResource(R.string.w_rec_ai_unconfirmed_body)
                SurveyFailure.IN_PROGRESS -> stringResource(R.string.w_rec_ai_in_progress_body)
            },
        primaryLabel = stringResource(if (inProgress) R.string.w_rec_ai_in_progress_retry else R.string.w_rec_retry),
        onPrimary = actions.onRetry,
        onBack = actions.onFailureDismissed,
        secondaryLabel = stringResource(R.string.w_rec_ai_to_rule),
        onSecondary = actions.onOpenRuleRecommend,
        linkLabel = if (inProgress) null else stringResource(R.string.w_rec_manual),
        onLink = actions.onCreateRoutine,
        pose = if (inProgress) "laptop" else "f-q",
        modifier = modifier,
    )
}

/** 시안 순서. 상체 넷 다음 하체·코어·유산소 */
private val PART_ORDER =
    listOf(BodyPart.CHEST, BodyPart.BACK, BodyPart.SHOULDER, BodyPart.ARM, BodyPart.LOWER_BODY, BodyPart.CORE, BodyPart.CARDIO)

private const val MIN_TIMES = 1
private const val MAX_TIMES = 7

/** 아래 고정 영역(위 26 + 안내 한 줄 + 6 + 단추 52 + 26)에 가리지 않는 여백 */
private const val SURVEY_FOOT_SPACE = 130

/** 기다림 막대: 5%에서 55초(D54) 동안 95%까지 */
private const val WAIT_START = 0.05f
private const val WAIT_END = 0.95f
private const val WAIT_MILLIS = 55_000
private const val WAIT_BAR_WIDTH = 0.7f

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
            Experience.NONE -> R.string.w_rec_q_experience_none
            Experience.UNDER_6_MONTHS -> R.string.ai_survey_experience_under_6_months
            Experience.FROM_6_MONTHS_TO_2_YEARS -> R.string.ai_survey_experience_6_months_2_years
            Experience.OVER_2_YEARS -> R.string.ai_survey_experience_over_2_years
        },
    )
