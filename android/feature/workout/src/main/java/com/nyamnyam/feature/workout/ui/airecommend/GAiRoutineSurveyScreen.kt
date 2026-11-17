package com.nyamnyam.feature.workout.ui.airecommend

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GHero
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GProgressBar
import com.nyamnyam.designsystem.g.GSheet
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
import com.nyamnyam.feature.workout.data.model.trimServerBlank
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
import kotlinx.coroutines.delay

/** AI 설문 화면의 콜백. 기본값은 아무것도 하지 않는다 */
data class AiRoutineSurveyActions(
    val onBack: () -> Unit = {},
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
    val onSubmit: (Int) -> Unit = {},
    val onRetry: () -> Unit = {},
    val onFailureDismissed: () -> Unit = {},
    val onOpenRuleRecommend: () -> Unit = {},
    val onCreateRoutine: () -> Unit = {},
)

/**
 * AI 추천 설문·기다림·실패 화면(REQ-WORKOUT-01, 시안 화면 설계 2 W48a 안 A·W50·W51). 상태와 콜백만 받는다.
 * 설문은 운동 경력·운동 일정·운동 목표·더 자세히 알려 주기 카드를 차례로 강조해 펼친다([GuidedCards]). 처음 값이 있는 항목은 미리 골라 두고, 고르지 않은 필수 항목이 있으면 단추를 막고 이유를 단추 위에 적는다.
 * 같은 회원이 다른 기기에서 추천을 받는 중이면(409) 실패 화면 대신 "이미 추천을 만들고 있어요"를 보인다.
 *
 * @param imeVisible 키보드가 떠 있다. 바닥 단추 영역을 숨겨 입력 칸을 가리지 않게 한다(S15P31E101-735)
 */
@Composable
fun GAiRoutineSurveyScreen(
    uiState: AiRoutineSurveyUiState,
    actions: AiRoutineSurveyActions,
    modifier: Modifier = Modifier,
    imeVisible: Boolean = false,
) {
    // 제출 중·실패 화면으로 바뀌어도 카드 진행 상태가 남도록 단계 전환 바깥에 둔다(리뷰 F1)
    val progress =
        rememberSaveable(saver = GuideProgress.Saver) {
            val first = firstGuideStep(uiState.input)
            GuideProgress(first, initialDoneSteps(uiState.input, first))
        }
    when (uiState.phase) {
        SurveyPhase.SUBMITTING -> Waiting(uiState.input, modifier)
        SurveyPhase.FAILED -> Failed(uiState, actions, modifier)
        SurveyPhase.EDITING -> Form(uiState, actions, progress, imeVisible, modifier)
    }
}

/** 안내 카드의 진행 상태: 펼친 카드와 지나간 카드. 화면 회전과 프로세스 복원에도 남는다 */
private class GuideProgress(
    active: GuideStep?,
    done: Set<GuideStep>,
) {
    var active by mutableStateOf(active)
    var done by mutableStateOf(done)

    companion object {
        val Saver: Saver<GuideProgress, Any> =
            listSaver(
                save = { listOf(it.active?.name.orEmpty()) + it.done.map { step -> step.name } },
                restore = { saved ->
                    GuideProgress(
                        active = saved.first().takeIf { it.isNotEmpty() }?.let { GuideStep.valueOf(it) },
                        done = saved.drop(1).map { GuideStep.valueOf(it) }.toSet(),
                    )
                },
            )
    }
}

@Composable
private fun Form(
    uiState: AiRoutineSurveyUiState,
    actions: AiRoutineSurveyActions,
    progress: GuideProgress,
    imeVisible: Boolean,
    modifier: Modifier,
) {
    val remaining = uiState.remainingCount?.takeIf { !uiState.limitReached }
    var pendingDays by rememberSaveable { mutableStateOf<Int?>(null) }
    FormScaffold(
        uiState = uiState,
        onBack = actions.onBack,
        imeVisible = imeVisible,
        modifier = modifier,
        foot = { footModifier ->
            HintFoot(submitHint(uiState), footModifier) {
                GButton(
                    if (uiState.canSubmit && remaining != null) {
                        stringResource(R.string.w_rec_submit_remaining, remaining)
                    } else {
                        stringResource(R.string.w_rec_submit)
                    },
                    { pendingDays = uiState.input.timesPerWeek },
                    Modifier.fillMaxWidth(),
                    enabled = uiState.canSubmit,
                )
            }
        },
    ) { GuidedCards(uiState, actions, progress) }

    pendingDays?.let { days ->
        WeeklyDaysSheet(
            days = days,
            fromWeeklyGoal = days == uiState.weeklyTimes,
            onDaysSelected = { pendingDays = it },
            onDismiss = { pendingDays = null },
            onConfirm = {
                pendingDays?.let { confirmedDays ->
                    pendingDays = null
                    actions.onSubmit(confirmedDays)
                }
            },
        )
    }
}

/**
 * 앱 바(남은 횟수), 스크롤되는 질문 열, 바닥 단추.
 * 키보드가 뜨면 앱 루트가 화면을 키보드 위까지 줄이므로, 겹쳐 그린 바닥 단추가 키보드 바로 위로 올라와 입력 칸을 가린다.
 * 그래서 키보드가 떠 있는 동안은 바닥 단추를 그리지 않고 스크롤 아래 여백도 줄인다(S15P31E101-735)
 */
@Composable
private fun FormScaffold(
    uiState: AiRoutineSurveyUiState,
    onBack: () -> Unit,
    imeVisible: Boolean,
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
            )
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(
                        start = gutter,
                        end = gutter,
                        top = 7.dp,
                        bottom = if (imeVisible) KEYBOARD_BOTTOM_SPACE.dp else SURVEY_FOOT_SPACE.dp,
                    ),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) { content() }
        }
        if (!imeVisible) foot(Modifier.align(Alignment.BottomCenter))
    }
}

/** 집중할 부위로 고른 부위는 뺄 수 없다는 한 줄. 집중할 부위가 없으면 그리지 않는다 */
@Composable
private fun BlockedNote(input: AiSurveyInput) {
    if (input.focus.isEmpty()) return
    val blocked = partsLabel(input.focus)
    GText(
        stringResource(R.string.w_rec_q_excluded_blocked, blocked, topicParticle(blocked)),
        style = t4Style(),
        color = GTheme.colors.muted,
    )
}

@Composable
private fun WeeklyDaysSheet(
    days: Int,
    fromWeeklyGoal: Boolean,
    onDaysSelected: (Int) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    GSheet(onDismiss = onDismiss, title = stringResource(R.string.w_rec_q_times)) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (fromWeeklyGoal) {
                GText(stringResource(R.string.w_rec_q_times_from), style = t4Style(), color = GTheme.colors.muted)
            }
            Chips {
                (MIN_TIMES..MAX_TIMES).forEach { option ->
                    FChip(
                        stringResource(R.string.ai_survey_times_option, option),
                        days == option,
                        { onDaysSelected(option) },
                        height = 48.dp,
                        horizontalPadding = 11.dp,
                        check = true,
                    )
                }
            }
            GButton(stringResource(R.string.w_rec_submit_with_days, days), onConfirm, Modifier.fillMaxWidth())
            GButton(stringResource(R.string.w_rec_days_cancel), { this@GSheet.dismiss() }, Modifier.fillMaxWidth(), tone = GButtonTone.Line)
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
        NoteField(
            input.goalNote,
            actions.onGoalNoteChanged,
            stringResource(R.string.ai_survey_goal_note),
            stringResource(R.string.w_rec_q_goal_note_hint),
        )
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

@Composable
private fun ExperienceChips(
    input: AiSurveyInput,
    actions: AiRoutineSurveyActions,
) {
    Chips {
        Experience.entries.forEach { experience ->
            SurveyChip(experienceLabel(experience), input.experience == experience, { actions.onExperienceSelected(experience) })
        }
    }
}

/** 안내 카드의 단계. 이 순서로 강조가 넘어간다 */
enum class GuideStep { EXPERIENCE, SCHEDULE, GOAL, MORE }

/**
 * 안내 카드: 운동 경력 → 운동 일정(시간) → 운동 목표(방식·목표) → 더 자세히 알려 주기(선택) 카드를 쌓는다.
 * 한 번에 한 카드만 진한 테두리로 펼친다. 경력은 고르면, 나머지는 카드 안 "다음"·"완료"를 누르면 체크와 값만 있는 한 줄로 접히고
 * 강조가 아직 지나가지 않은 다음 필수 카드로 넘어간다. 선택 카드로는 넘어가지 않아, 목표까지 마치면 모두 접히고 추천받기만 남는다. 접힌 카드를 누르면 그 카드를 다시 펼친다.
 * 더 자세히 알려 주기 카드는 항목 네 줄을 두고 누른 줄 아래에만 칩을 펼친다([MoreRows]).
 * 단계는 안내일 뿐이라, 필수 값이 다 있으면 단계를 다 지나지 않아도 추천받기를 누를 수 있다
 */
@Composable
private fun GuidedCards(
    uiState: AiRoutineSurveyUiState,
    actions: AiRoutineSurveyActions,
    progress: GuideProgress,
) {
    val input = uiState.input
    // 강조는 필수 카드로만 넘어간다. 선택 카드는 회원이 눌렀을 때만 펼쳐, 목표까지 마치면 바로 추천받기로 이어지게 한다
    val complete: (GuideStep) -> Unit = { step ->
        progress.done += step
        val required = GuideStep.entries.filter { it != GuideStep.MORE && it !in progress.done }
        progress.active = required.firstOrNull { it.ordinal > step.ordinal } ?: required.firstOrNull()
    }
    // 다른 카드를 눌러 지금 카드를 접을 때 입력이 맞지 않으면 지난 카드로 두지 않는다(체크 대신 빈 원, 리뷰 F2)
    val open: (GuideStep) -> Unit = { step ->
        progress.active?.let { current -> if (current != step && !input.isGuideValid(current)) progress.done -= current }
        progress.active = step
    }
    GuideStep.entries.forEach { step ->
        GuideCard(
            step = step,
            active = progress.active == step,
            done = step in progress.done,
            uiState = uiState,
            actions = actions,
            onComplete = { complete(step) },
            onOpen = { open(step) },
        )
    }
}

/** 이 카드의 입력이 맞는가. 맞지 않으면 "다음"·"완료"를 막는다 */
private fun AiSurveyInput.isGuideValid(step: GuideStep): Boolean =
    when (step) {
        GuideStep.EXPERIENCE -> experience != null
        GuideStep.SCHEDULE -> true
        GuideStep.GOAL -> goal != null && !(goal == AiGoal.CUSTOM && goalNote.isServerBlank())
        GuideStep.MORE -> !excludesEverything && !(DiscomfortArea.CUSTOM in discomfort && discomfortNote.isServerBlank())
    }

/** 처음 강조할 카드: 비어 있는 필수 항목이 있는 첫 카드. 다 채워져 있으면 처음부터 모두 접는다 */
private fun firstGuideStep(input: AiSurveyInput): GuideStep? =
    when {
        input.experience == null -> GuideStep.EXPERIENCE
        input.goal == null -> GuideStep.GOAL
        else -> null
    }

/**
 * 처음 펼칠 카드 앞에서 이미 채워진 필수 카드. 다시 연 설문(초안, S15P31E101-735)이 채운 카드를 체크로 보인다.
 * 처음 여는 설문은 경력 카드부터 펼치므로 비어 있다
 */
private fun initialDoneSteps(
    input: AiSurveyInput,
    first: GuideStep?,
): Set<GuideStep> =
    listOf(GuideStep.EXPERIENCE, GuideStep.SCHEDULE, GuideStep.GOAL)
        .takeWhile { it != first }
        .filter { input.isGuideValid(it) }
        .toSet()

@Composable
private fun GuideCard(
    step: GuideStep,
    active: Boolean,
    done: Boolean,
    uiState: AiRoutineSurveyUiState,
    actions: AiRoutineSurveyActions,
    onComplete: () -> Unit,
    onOpen: () -> Unit,
) {
    val colors = GTheme.colors
    val shape = RoundedCornerShape(FOCUS_CARD_RADIUS)
    val borderWidth by animateDpAsState(if (active) 2.dp else 1.dp, tween(FOCUS_ANIMATION_MS), label = "guideBorderWidth")
    val borderColor by animateColorAsState(if (active) colors.ink else colors.line, tween(FOCUS_ANIMATION_MS), label = "guideBorderColor")
    val requester = remember { BringIntoViewRequester() }
    var cardSize by remember { mutableStateOf(IntSize.Zero) }
    val footPx = with(LocalDensity.current) { SURVEY_FOOT_SPACE.dp.toPx() }
    // 강조가 넘어오면 펼쳐지는 동안 기다렸다가 카드가 화면 안에 들어오게 한다. 바닥 단추 영역에 가리지 않게 그 높이만큼 더 올린다(리뷰 F4)
    LaunchedEffect(active) {
        if (active) {
            delay(FOCUS_ANIMATION_MS.toLong())
            requester.bringIntoView(Rect(0f, 0f, cardSize.width.toFloat(), cardSize.height + footPx))
        }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .onSizeChanged { cardSize = it }
            .bringIntoViewRequester(requester)
            .recCard()
            .border(borderWidth, borderColor, shape)
            .animateContentSize(tween(FOCUS_ANIMATION_MS, easing = FastOutSlowInEasing)),
    ) {
        if (active) {
            Column(
                Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                ActiveGuideBody(step, uiState, actions, onComplete)
            }
        } else {
            GuideRow(
                title = guideTitle(step),
                tag = if (step == GuideStep.MORE) stringResource(R.string.w_rec_q_optional) else null,
                value = guideValue(step, uiState.input),
                done = done,
                onClick = onOpen,
            )
        }
    }
}

/** 펼친 카드의 내용. 경력은 고르면 끝나고, 나머지는 아래 "다음"(마지막은 "완료")으로 끝낸다 */
@Composable
private fun ActiveGuideBody(
    step: GuideStep,
    uiState: AiRoutineSurveyUiState,
    actions: AiRoutineSurveyActions,
    onComplete: () -> Unit,
) {
    val input = uiState.input
    when (step) {
        GuideStep.EXPERIENCE -> {
            var picks by rememberSaveable { mutableIntStateOf(0) }
            Question(stringResource(R.string.w_rec_q_experience), required = true)
            ExperienceChips(
                input,
                actions.copy(
                    onExperienceSelected = {
                        actions.onExperienceSelected(it)
                        picks++
                    },
                ),
            )
            // 고른 칩을 잠깐 보인 뒤 접는다
            LaunchedEffect(picks) {
                if (picks > 0) {
                    delay(FOCUS_COLLAPSE_DELAY_MS)
                    onComplete()
                }
            }
        }
        GuideStep.SCHEDULE -> {
            GuideHeading(guideTitle(step))
            Question(stringResource(R.string.w_rec_q_session), required = true)
            SessionChips(input, actions)
            NextPill(stringResource(R.string.w_rec_next), enabled = true, onClick = onComplete)
        }
        GuideStep.GOAL -> {
            GuideHeading(guideTitle(step))
            Question(stringResource(R.string.w_rec_q_style), required = true)
            StyleChips(input, actions)
            Question(
                stringResource(R.string.w_rec_q_goal),
                required = true,
                sub = if (input.goal != null && input.goal == uiState.profileGoal) stringResource(R.string.w_rec_q_goal_from) else null,
            )
            GoalChips(input, actions)
            val ready = input.isGuideValid(step)
            NextPill(stringResource(R.string.w_rec_next), enabled = ready, onClick = onComplete)
        }
        GuideStep.MORE -> {
            GuideHeading(guideTitle(step), tag = stringResource(R.string.w_rec_q_optional))
            MoreRows(input, actions)
            val ready = input.isGuideValid(step)
            NextPill(stringResource(R.string.w_rec_done), enabled = ready, onClick = onComplete)
        }
    }
}

/** 묶음 카드의 제목(15px 700)과 흐린 꼬리표 */
@Composable
private fun GuideHeading(
    title: String,
    tag: String? = null,
) {
    Row(
        Modifier.padding(top = 6.dp, bottom = 2.dp).semantics(mergeDescendants = true) { heading() },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GText(title, style = GTheme.typography.body.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold))
        if (tag != null) GText(tag, style = t4Style(), color = GTheme.colors.muted)
    }
}

/** 카드 오른쪽 아래의 잉크 알약 단추(보이는 높이 36, 13px 700). 누르는 영역은 위아래로 늘려 48이다 */
@Composable
private fun NextPill(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = GTheme.colors
    Box(Modifier.fillMaxWidth().padding(top = 2.dp), contentAlignment = Alignment.CenterEnd) {
        Box(
            Modifier
                .clickable(enabled = enabled, role = Role.Button, interactionSource = null, indication = null, onClick = onClick)
                .heightIn(min = 48.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (enabled) colors.ink else colors.disabled)
                    .heightIn(min = 36.dp)
                    .padding(horizontal = 18.dp),
                contentAlignment = Alignment.Center,
            ) {
                GText(text, style = GTheme.typography.body.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold), color = colors.surface)
            }
        }
    }
}

/**
 * 접힌 카드 한 줄. 지나간 카드는 파란 원 안의 흰 체크(작게 시작해 튀며 커진다), 아직 지나가지 않은 카드는 빈 원이다.
 * 오른쪽에 지금 값(지나간 카드는 진한 파랑, 아니면 흐림)과 아래 꺾쇠
 */
@Composable
private fun GuideRow(
    title: String,
    tag: String?,
    value: String,
    done: Boolean,
    onClick: () -> Unit,
) {
    val colors = GTheme.colors
    // 낭독기가 지난 카드와 남은 카드, 선택 카드를 구분하게 한다(리뷰 F3)
    val state =
        stringResource(
            when {
                done -> R.string.w_rec_state_done
                tag != null -> R.string.w_rec_q_optional
                else -> R.string.w_rec_state_todo
            },
        )
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 52.dp)
            .padding(horizontal = 14.dp)
            .semantics(mergeDescendants = true) { stateDescription = state },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            done -> PopCheck()
            // 선택 카드는 할 일 표시(빈 원) 대신 더할 수 있다는 +를 둔다
            tag != null ->
                Box(
                    Modifier.size(20.dp),
                    contentAlignment = Alignment.Center,
                ) { GIcon("plus", null, tint = colors.muted, size = 16.dp) }
            else -> Box(Modifier.size(20.dp).border(1.5.dp, colors.line, CircleShape))
        }
        GText(title, style = GTheme.typography.body.copy(fontWeight = FontWeight.Bold), maxLines = 1)
        if (tag != null) GText(tag, style = t4Style(), color = colors.muted)
        GText(
            value,
            Modifier.weight(1f),
            style = GTheme.typography.body.copy(fontWeight = FontWeight.Bold),
            color = if (done) colors.primaryInk else colors.muted,
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        GIcon("chev", null, Modifier.rotate(90f), tint = colors.disabled, size = 13.dp)
    }
}

/** 파란 원(20) 안의 흰 체크. 처음 그려질 때 작게 시작해 살짝 튀며 커진다 */
@Composable
private fun PopCheck() {
    val colors = GTheme.colors
    val pop = remember { Animatable(CHECK_POP_START) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy)) }
    Box(
        Modifier
            .size(20.dp)
            .graphicsLayer {
                scaleX = pop.value
                scaleY = pop.value
            }.background(colors.primary, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        GIcon("check", null, tint = colors.surface, size = 12.dp)
    }
}

@Composable
private fun guideTitle(step: GuideStep): String =
    stringResource(
        when (step) {
            GuideStep.EXPERIENCE -> R.string.w_rec_q_experience
            GuideStep.SCHEDULE -> R.string.w_rec_card_schedule
            GuideStep.GOAL -> R.string.w_rec_card_goal
            GuideStep.MORE -> R.string.w_rec_more_title
        },
    )

/** 접힌 줄의 값. 일정은 "주 3회 · 45~60분", 목표는 "방식 상관없음 · 근력 키우기", 선택은 "N개 골랐어요" 또는 "없음" */
@Composable
private fun guideValue(
    step: GuideStep,
    input: AiSurveyInput,
): String =
    when (step) {
        GuideStep.EXPERIENCE -> input.experience?.let { experienceLabel(it) } ?: stringResource(R.string.w_rec_pick)
        GuideStep.SCHEDULE -> sessionLabel(input.sessionLength)
        GuideStep.GOAL ->
            listOf(
                stringResource(R.string.w_rec_pill_style, styleLabel(input.style)),
                input.goal?.let { goal ->
                    if (goal == AiGoal.CUSTOM &&
                        !input.goalNote.isServerBlank()
                    ) {
                        input.goalNote.trimServerBlank()
                    } else {
                        goalLabel(goal)
                    }
                }
                    ?: stringResource(R.string.w_rec_pick),
            ).joinToString(" · ")
        GuideStep.MORE ->
            input.optionalCount.let { count ->
                if (count > 0) stringResource(R.string.w_rec_more_count, count) else stringResource(R.string.w_rec_q_discomfort_none)
            }
    }

/**
 * "더 자세히 알려 주기" 카드 안: 집중할 부위·제외하고 싶은 부위·통증이나 불편한 곳·자유 입력을 구분선으로 나눈 네 줄로 두고,
 * 누른 줄 아래에만 그 항목의 칩(또는 입력칸)을 펼친다. 한 번에 한 줄만 열린다. 아무것도 고르지 않으면 값은 "없음"이다
 */
@Composable
private fun MoreRows(
    input: AiSurveyInput,
    actions: AiRoutineSurveyActions,
) {
    var openKey by rememberSaveable { mutableStateOf<OptionalKey?>(null) }
    Column(Modifier.fillMaxWidth().animateContentSize(tween(FOCUS_ANIMATION_MS, easing = FastOutSlowInEasing))) {
        OptionalKey.entries.forEachIndexed { index, key ->
            val open = openKey == key
            MoreRow(
                title = optionalTitle(key),
                value = optionalValue(key, input),
                picked = input.hasOptional(key),
                error = input.hasOptionalError(key),
                open = open,
                divided = index > 0,
                onClick = { openKey = if (open) null else key },
            )
            if (open) {
                Column(Modifier.fillMaxWidth().padding(bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    when (key) {
                        OptionalKey.FOCUS -> PartChips(input, PartGroup.FOCUS, actions)
                        OptionalKey.EXCLUDED -> {
                            PartChips(input, PartGroup.EXCLUDED, actions)
                            BlockedNote(input)
                        }
                        OptionalKey.DISCOMFORT -> DiscomfortChips(input, actions)
                        OptionalKey.FREE -> FreeTextField(input, actions)
                    }
                }
            }
        }
    }
}

/** 선택 항목 한 줄: 항목 이름, 오른쪽에 지금 값(고른 것이 있으면 진한 파랑, 없으면 흐린 "없음")과 꺾쇠(펼치면 위) */
@Composable
private fun MoreRow(
    title: String,
    value: String,
    picked: Boolean,
    error: Boolean,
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
            .heightIn(min = 52.dp)
            .semantics(mergeDescendants = true) { stateDescription = state },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GText(title, style = GTheme.typography.body.copy(fontWeight = if (open) FontWeight.Bold else FontWeight.Normal), maxLines = 1)
        GText(
            value,
            Modifier.weight(1f),
            style = GTheme.typography.body.copy(fontWeight = FontWeight.Bold),
            color =
                if (error) {
                    DANGER_INK
                } else if (picked) {
                    colors.primaryInk
                } else {
                    colors.muted
                },
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        GIcon("chev", null, Modifier.rotate(if (open) -90f else 90f), tint = colors.disabled, size = 13.dp)
    }
}

/** 부위 칩: 상체 전체와 부위들. 반대쪽에서 고른 부위는 막는다. "선택 안 함" 칩은 두지 않는다(아무것도 안 고르면 없음) */
@Composable
private fun PartChips(
    input: AiSurveyInput,
    group: PartGroup,
    actions: AiRoutineSurveyActions,
) {
    val parts = input.parts(group)
    Chips {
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

/** 통증 칩. "직접 입력"을 고르면 아래에 30자 입력칸을 연다 */
@Composable
private fun DiscomfortChips(
    input: AiSurveyInput,
    actions: AiRoutineSurveyActions,
) {
    Chips {
        DiscomfortArea.entries.forEach { area ->
            SurveyChip(discomfortLabel(area), area in input.discomfort, { actions.onDiscomfortToggled(area) })
        }
    }
    if (DiscomfortArea.CUSTOM in input.discomfort) {
        NoteField(
            input.discomfortNote,
            actions.onDiscomfortNoteChanged,
            stringResource(R.string.ai_survey_discomfort_note),
            stringResource(R.string.w_rec_q_discomfort_note_hint),
        )
    }
}

/** 자유 입력칸, 오른쪽 아래 글자 수, 흐린 예시 한 줄 */
@Composable
private fun FreeTextField(
    input: AiSurveyInput,
    actions: AiRoutineSurveyActions,
) {
    SurveyField(
        value = input.freeText,
        onValueChange = actions.onFreeTextChanged,
        label = stringResource(R.string.w_rec_q_free),
        singleLine = false,
        modifier = Modifier.heightIn(min = 62.dp),
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        GText(stringResource(R.string.w_rec_q_free_hint), Modifier.weight(1f), style = t4Style(), color = GTheme.colors.muted)
        GText(stringResource(R.string.w_rec_q_count, input.freeText.length, FREE_TEXT_MAX), style = t4Style(), color = GTheme.colors.muted)
    }
}

/** 이 선택 항목에 고쳐야 할 것이 있는가: 모든 부위를 뺐거나, 통증 "직접 입력"을 골랐는데 메모가 비었다. 줄을 접어도 값이 빨갛게 보인다 */
private fun AiSurveyInput.hasOptionalError(key: OptionalKey): Boolean =
    when (key) {
        OptionalKey.EXCLUDED -> excludesEverything
        OptionalKey.DISCOMFORT -> DiscomfortArea.CUSTOM in discomfort && discomfortNote.isServerBlank()
        else -> false
    }

/** 이 선택 항목에 고른 것이 있는가 */
private fun AiSurveyInput.hasOptional(key: OptionalKey): Boolean =
    when (key) {
        OptionalKey.FOCUS -> focus.isNotEmpty()
        OptionalKey.EXCLUDED -> excluded.isNotEmpty()
        OptionalKey.DISCOMFORT -> discomfort.isNotEmpty()
        OptionalKey.FREE -> freeText.isNotBlank()
    }

/** 선택 항목 */
enum class OptionalKey { FOCUS, EXCLUDED, DISCOMFORT, FREE }

@Composable
private fun optionalTitle(key: OptionalKey): String =
    stringResource(
        when (key) {
            OptionalKey.FOCUS -> R.string.w_rec_q_focus
            OptionalKey.EXCLUDED -> R.string.w_rec_q_excluded
            OptionalKey.DISCOMFORT -> R.string.w_rec_q_discomfort
            OptionalKey.FREE -> R.string.w_rec_q_free
        },
    )

@Composable
private fun optionalValue(
    key: OptionalKey,
    input: AiSurveyInput,
): String {
    val none = stringResource(R.string.w_rec_q_discomfort_none)
    return when (key) {
        OptionalKey.FOCUS -> input.focus.takeIf { it.isNotEmpty() }?.let { partsLabel(it) } ?: none
        OptionalKey.EXCLUDED -> input.excluded.takeIf { it.isNotEmpty() }?.let { partsLabel(it) } ?: none
        OptionalKey.DISCOMFORT ->
            if (input.discomfort.isEmpty()) {
                none
            } else {
                // "직접 입력"은 목표 줄처럼 적은 글을 보이고, 글이 비면 이름을 보인다
                DiscomfortArea.entries
                    .filter {
                        it in input.discomfort
                    }.map {
                        if (it == DiscomfortArea.CUSTOM && !input.discomfortNote.isServerBlank()) {
                            input.discomfortNote.trimServerBlank()
                        } else {
                            discomfortLabel(it)
                        }
                    }.joinToString(", ")
            }
        OptionalKey.FREE -> input.freeText.ifBlank { none }
    }
}

/** 선택 항목 가운데 고른 것의 수. 집중할 부위·제외하고 싶은 부위·통증·자유 입력을 하나씩 센다 */
private val AiSurveyInput.optionalCount: Int
    get() = listOf(focus.isNotEmpty(), excluded.isNotEmpty(), discomfort.isNotEmpty(), freeText.isNotBlank()).count { it }

private val FOCUS_CARD_RADIUS = 18.dp
private const val FOCUS_COLLAPSE_DELAY_MS = 350L
private const val FOCUS_ANIMATION_MS = 300
private const val CHECK_POP_START = 0.3f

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

/**
 * "직접 입력"을 고르면 칩 아래에 여는 30자 입력칸. 아래 줄은 자유 입력칸과 같게 왼쪽에 흐린 예시, 오른쪽에 글자 수를 둔다.
 * 비어 있으면 글자 수를 빨갛게 둬 적어야 한다는 것을 알린다
 */
@Composable
private fun NoteField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    hint: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SurveyField(value, onValueChange, label, singleLine = true)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GText(hint, Modifier.weight(1f), style = t4Style(), color = GTheme.colors.muted)
            GText(
                stringResource(R.string.w_rec_q_count, value.length, NOTE_MAX),
                style = t4Style(),
                color = if (value.isServerBlank()) DANGER_INK else GTheme.colors.muted,
            )
        }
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
            .padding(start = GTheme.spacing.gutter, end = GTheme.spacing.gutter, bottom = FOOT_SPACE.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        GAppBar(title = stringResource(R.string.w_rec_ai_title), padHorizontal = false)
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
    input.goal?.let { goal -> parts += if (goal == AiGoal.CUSTOM) input.goalNote.trimServerBlank() else goalLabel(goal) }
    parts += sessionLabel(input.sessionLength)
    if (input.focus.isNotEmpty()) parts += stringResource(R.string.w_rec_pick_focus, partsLabel(input.focus))
    if (input.excluded.isNotEmpty()) parts += stringResource(R.string.w_rec_pick_excluded, partsLabel(input.excluded))
    if (input.discomfort.isNotEmpty()) {
        val areas =
            DiscomfortArea.entries
                .filter { it in input.discomfort }
                .map { if (it == DiscomfortArea.CUSTOM) input.discomfortNote.trimServerBlank() else discomfortLabel(it) }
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

/** 키보드가 떠 있을 때 질문 열 아래 여백. 바닥 단추를 숨기므로 카드 아래 숨 쉴 자리만 둔다(S15P31E101-735) */
private const val KEYBOARD_BOTTOM_SPACE = 16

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
