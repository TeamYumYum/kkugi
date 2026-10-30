package com.nyamnyam.feature.workout.ui.routinelist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.nyamnyam.designsystem.component.KkugiBadge
import com.nyamnyam.designsystem.component.KkugiBadgeSize
import com.nyamnyam.designsystem.component.KkugiBadgeTone
import com.nyamnyam.designsystem.component.KkugiBottomSheet
import com.nyamnyam.designsystem.component.KkugiButton
import com.nyamnyam.designsystem.component.KkugiButtonSize
import com.nyamnyam.designsystem.component.KkugiButtonVariant
import com.nyamnyam.designsystem.component.KkugiCallout
import com.nyamnyam.designsystem.component.KkugiCalloutTone
import com.nyamnyam.designsystem.component.KkugiCard
import com.nyamnyam.designsystem.component.KkugiChip
import com.nyamnyam.designsystem.component.KkugiProgressBar
import com.nyamnyam.designsystem.component.KkugiProgressBarHeight
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.WeeklyGoal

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
        Number(stringResource(R.string.weekly_goal_progress, progress.countedCount, target))
        val description = stringResource(R.string.weekly_goal_progress_description, progress.countedCount, target)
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

/** 목표 선택 시트(시안 1장). 1-7회 칩만 있어 범위 밖 값은 고를 수 없다(W01) */
@Composable
internal fun WeeklyGoalSheet(
    sheet: GoalSheet,
    onSelect: (Int) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    KkugiBottomSheet(
        onDismissRequest = onDismiss,
        title = stringResource(if (sheet.isChange) R.string.weekly_goal_sheet_change_title else R.string.weekly_goal_sheet_title),
        description =
            if (sheet.isChange) {
                stringResource(R.string.weekly_goal_sheet_change_description, sheet.thisWeekTarget ?: 0)
            } else {
                stringResource(R.string.weekly_goal_sheet_description)
            },
        // 저장 중에는 어느 방법으로도 닫히지 않게 해 실제 표시와 상태를 맞춘다(리뷰 F2)
        dismissible = !sheet.isSaving,
        footer = {
            KkugiButton(
                text = stringResource(R.string.weekly_goal_save),
                onClick = onSave,
                enabled = sheet.selected != null,
                loading = sheet.isSaving,
                modifier = Modifier.fillMaxWidth(),
            )
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.componentDefault)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x2),
                verticalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x2),
            ) {
                (MIN_GOAL..MAX_GOAL).forEach { count ->
                    KkugiChip(
                        text = stringResource(R.string.weekly_goal_count_option, count),
                        selected = sheet.selected == count,
                        onClick = { onSelect(count) },
                        enabled = !sheet.isSaving,
                        role = Role.RadioButton,
                    )
                }
            }
            if (!sheet.isChange) Description(stringResource(R.string.weekly_goal_sheet_first_week))
            sheet.error?.let { error ->
                KkugiCallout(
                    text =
                        stringResource(
                            when (error) {
                                GoalSaveError.CONNECTION -> R.string.weekly_goal_save_offline
                                GoalSaveError.OUT_OF_RANGE -> R.string.weekly_goal_save_out_of_range
                                GoalSaveError.FAILED -> R.string.weekly_goal_save_failed
                            },
                        ),
                    tone = KkugiCalloutTone.Warning,
                )
            }
        }
    }
}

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
