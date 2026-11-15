package com.nyamnyam.feature.workout.ui.routinelist

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.nyamnyam.designsystem.component.KkugiBadge
import com.nyamnyam.designsystem.component.KkugiBadgeSize
import com.nyamnyam.designsystem.component.KkugiBadgeTone
import com.nyamnyam.designsystem.component.KkugiButton
import com.nyamnyam.designsystem.component.KkugiButtonSize
import com.nyamnyam.designsystem.component.KkugiButtonVariant
import com.nyamnyam.designsystem.component.KkugiCard
import com.nyamnyam.designsystem.component.KkugiProgressBar
import com.nyamnyam.designsystem.component.KkugiProgressBarHeight
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GSheet
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.SCHEDULE_ZONE
import com.nyamnyam.feature.workout.data.model.WeeklyGoal
import com.nyamnyam.feature.workout.ui.weeklyCountDescription
import com.nyamnyam.feature.workout.ui.weeklyCountText
import com.nyamnyam.feature.workout.ui.workouthome.CARD_RADIUS
import com.nyamnyam.feature.workout.ui.workouthome.FBTN_BORDER
import com.nyamnyam.feature.workout.ui.workouthome.SHEET_BOX
import com.nyamnyam.feature.workout.ui.workouthome.SheetTitle
import com.nyamnyam.feature.workout.ui.workouthome.t3
import com.nyamnyam.feature.workout.ui.workouthome.t4
import com.nyamnyam.feature.workout.ui.workouthome.tabText
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/**
 * 내 루틴 맨 위의 주간 목표 카드(시안 S15P31E101-358 2장). 숫자는 서버 값 그대로다.
 * 하단 "새 루틴 만들기"가 brandSolid라 카드 안 버튼은 neutralWeak·ghost다.
 */
@Composable
internal fun WeeklyGoalCard(
    card: GoalCard,
    onOpenSheet: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val goal =
        when (card) {
            GoalCard.Loading -> return
            GoalCard.Failed -> null
            is GoalCard.Loaded -> card.goal
        }
    KkugiCard(modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x2)) {
            when {
                goal == null -> {
                    Label(stringResource(R.string.weekly_goal_card_title))
                    Description(stringResource(R.string.weekly_goal_load_failed))
                    CardButton(stringResource(R.string.weekly_goal_retry), onRetry)
                }
                !goal.configured -> {
                    Label(stringResource(R.string.weekly_goal_card_title_unset))
                    Description(stringResource(R.string.weekly_goal_unset_description))
                    CardButton(stringResource(R.string.weekly_goal_set), onOpenSheet)
                }
                else -> ConfiguredGoal(goal, onOpenSheet)
            }
        }
    }
}

@Composable
private fun ConfiguredGoal(
    goal: WeeklyGoal,
    onOpenSheet: () -> Unit,
) {
    val target = goal.thisWeek?.targetCount ?: 0
    val progress = goal.progress
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Label(stringResource(R.string.weekly_goal_card_title), Modifier.weight(1f))
        KkugiButton(
            text = stringResource(R.string.weekly_goal_change),
            onClick = onOpenSheet,
            size = KkugiButtonSize.XSmall,
            variant = KkugiButtonVariant.Ghost,
        )
    }
    if (progress == null) {
        // 서버가 횟수를 일시적으로 세지 못했다. 0회로 그리지 않는다(시안 2-5). 횟수·막대·달성만 빼고 아래 목표 안내는 그대로 둔다(리뷰 F7)
        Number(stringResource(R.string.weekly_goal_target_only, target))
        Description(stringResource(R.string.weekly_goal_progress_unknown))
    } else {
        Number(weeklyCountText(progress.countedCount, target))
        val description = weeklyCountDescription(progress.countedCount, target)
        KkugiProgressBar(
            progress = if (target > 0) progress.countedCount.toFloat() / target else 0f,
            height = KkugiProgressBarHeight.Small,
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = description },
        )
        if (progress.achieved) {
            KkugiBadge(
                text = stringResource(R.string.weekly_goal_achieved),
                tone = KkugiBadgeTone.Positive,
                size = KkugiBadgeSize.Large,
                prefixIcon = KkugiIcons.checkmarkCircleFill,
            )
        } else if (goal.thisWeek?.firstWeek != true) {
            Description(stringResource(R.string.weekly_goal_remaining, target - progress.countedCount))
        }
    }
    if (goal.thisWeek?.firstWeek == true && progress?.achieved != true) Description(stringResource(R.string.weekly_goal_first_week))
    val next = goal.nextWeek?.targetCount
    if (next != null && next != target) Description(stringResource(R.string.weekly_goal_next_week, next))
}

/**
 * W17 주간 목표 시트(운동 탭 목표 카드의 "바꾸기 >", 내 루틴의 목표 카드). 1~7회 7칸만 있어 범위 밖 값은 고를 수 없다(W01, REQ-COACH-16).
 * 바꾼 목표는 다음 주 월요일부터 적용되므로 그 날짜를 안내와 단추에 적는다. 지금 값과 같은 칸을 고르면 단추가 꺼진다.
 *
 * @param current 지금 정해진 목표(다음 주부터 적용될 값). 고른 값이 이것과 같으면 저장 단추를 끈다
 * @param nextMonday 바꾼 목표가 적용되는 다음 주 월요일. 서버가 준 다음 주 시작일을 넘기고, 모르면 오늘(한국 날짜)로 계산한다
 */
@Composable
internal fun WeeklyGoalSheet(
    sheet: GoalSheet,
    onSelect: (Int) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
    current: Int? = null,
    nextMonday: LocalDate? = null,
) {
    val monday = nextMonday ?: LocalDate.now(SCHEDULE_ZONE).with(TemporalAdjusters.next(DayOfWeek.MONDAY))
    // 저장 중에는 어느 방법으로도 닫히지 않게 해 실제 표시와 상태를 맞춘다(리뷰 F2)
    GSheet(onDismiss = onDismiss, dismissible = !sheet.isSaving) {
        val close: () -> Unit = { dismiss() }
        SheetTitle(stringResource(R.string.w_tab_goal_sheet_title))
        GText(
            if (sheet.isChange && sheet.thisWeekTarget != null) {
                stringResource(R.string.w_tab_goal_sheet_question_now, sheet.thisWeekTarget)
            } else {
                stringResource(R.string.w_tab_goal_sheet_question)
            },
            Modifier.offset(y = (-6).dp),
            style = t3(FontWeight.Normal),
            color = GTheme.colors.subtleText,
        )
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            (MIN_GOAL..MAX_GOAL).forEach { count ->
                GoalCountChip(
                    count = count,
                    selected = sheet.selected == count,
                    enabled = !sheet.isSaving,
                    onClick = { onSelect(count) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(CARD_RADIUS))
                .background(SHEET_BOX)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(30.dp).clip(RoundedCornerShape(10.dp)).background(GTheme.colors.primarySoft),
                contentAlignment = Alignment.Center,
            ) {
                GIcon("cal", null, tint = GTheme.colors.primaryInk, size = 16.dp)
            }
            Text(
                if (sheet.isChange) {
                    applyNotice(
                        stringResource(R.string.w_tab_goal_sheet_apply_prefix),
                        stringResource(R.string.w_tab_goal_sheet_apply_date, MONDAY_FORMAT.format(monday)),
                        stringResource(R.string.w_tab_goal_sheet_apply_suffix, sheet.thisWeekTarget ?: 0),
                    )
                } else {
                    AnnotatedString(stringResource(R.string.weekly_goal_sheet_first_week))
                },
                Modifier.weight(1f),
                style = t3(FontWeight.Normal),
                color = GTheme.colors.subtleText,
            )
        }
        sheet.error?.let { error ->
            GText(
                stringResource(
                    when (error) {
                        GoalSaveError.CONNECTION -> R.string.weekly_goal_save_offline
                        GoalSaveError.OUT_OF_RANGE -> R.string.weekly_goal_save_out_of_range
                        GoalSaveError.FAILED -> R.string.weekly_goal_save_failed
                    },
                ),
                style = t4(),
                color = GTheme.colors.danger,
            )
        }
        val selected = sheet.selected
        Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GButton(
                stringResource(R.string.schedule_cancel),
                { close() },
                Modifier.weight(1f),
                enabled = !sheet.isSaving,
                tone = GButtonTone.Line,
            )
            GButton(
                when {
                    selected == null -> stringResource(R.string.weekly_goal_save)
                    sheet.isChange -> stringResource(R.string.weekly_goal_next_week, selected)
                    else -> stringResource(R.string.w_tab_goal_sheet_set, selected)
                },
                onSave,
                Modifier.weight(SAVE_WEIGHT),
                enabled = selected != null && selected != current && !sheet.isSaving,
            )
        }
    }
}

/** 7칸 목표 칩: 높이 44, 위 숫자 16px 700, 아래 "회" 10px. 고른 칸은 잉크 바탕 흰 글자, 나머지는 `.fchip` 테두리다 */
@Composable
private fun GoalCountChip(
    count: Int,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(R.string.weekly_goal_count_option, count)
    Column(
        modifier
            .heightIn(min = 44.dp)
            .clip(CircleShape)
            .then(if (selected) Modifier.background(GTheme.colors.ink) else Modifier.border(1.dp, FBTN_BORDER, CircleShape))
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = description
                this.selected = selected
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        val color = if (selected) GTheme.colors.surface else GTheme.colors.subtleText
        GText(count.toString(), style = tabText(16f, FontWeight.Bold).copy(lineHeight = 1.1.em), color = color)
        GText(
            stringResource(R.string.w_tab_goal_unit),
            style = tabText(10f, FontWeight.Medium).copy(lineHeight = 1.1.em),
            color = color,
        )
    }
}

private fun applyNotice(
    prefix: String,
    date: String,
    suffix: String,
): AnnotatedString =
    buildAnnotatedString {
        append(prefix)
        append(' ')
        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(date) }
        append(suffix)
    }

private val MONDAY_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("M월 d일", Locale.KOREAN)
private const val SAVE_WEIGHT = 1.6f

@Composable
private fun Label(
    text: String,
    modifier: Modifier = Modifier,
) = Text(text, modifier = modifier, style = KkugiTheme.typography.t4.copy(fontWeight = FontWeight.Bold))

@Composable
private fun Number(text: String) =
    Text(text, style = KkugiTheme.typography.t7.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"))

@Composable
private fun Description(text: String) = Text(text, style = KkugiTheme.typography.t3, color = KkugiTheme.colors.fgNeutralMuted)

@Composable
private fun CardButton(
    text: String,
    onClick: () -> Unit,
) = KkugiButton(
    text = text,
    onClick = onClick,
    size = KkugiButtonSize.Medium,
    variant = KkugiButtonVariant.NeutralWeak,
    modifier = Modifier.fillMaxWidth(),
)

private const val MIN_GOAL = 1
private const val MAX_GOAL = 7
