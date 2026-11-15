package com.nyamnyam.feature.workout.ui.routinelist

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GProgressBar
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.ui.weeklyCountText

/** 목표 판정은 서버 값을 따르고, 횟수를 읽지 못했으면 진행 막대도 그리지 않는다. */
@Composable
internal fun GWeeklyGoalCard(
    card: GoalCard,
    onOpenSheet: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (card == GoalCard.Loading) return
    GCard(modifier) {
        GText(stringResource(R.string.weekly_goal_card_title), style = GTheme.typography.section)
        val goal = (card as? GoalCard.Loaded)?.goal
        when {
            goal == null -> {
                GText(stringResource(R.string.weekly_goal_load_failed))
                GButton(stringResource(R.string.weekly_goal_retry), onRetry, tone = GButtonTone.Outline)
            }
            !goal.configured -> {
                GText(stringResource(R.string.weekly_goal_unset_description))
                GButton(stringResource(R.string.weekly_goal_set), onOpenSheet, tone = GButtonTone.Outline)
            }
            else -> {
                val target = goal.thisWeek?.targetCount
                val progress = goal.progress
                if (target != null) {
                    if (progress != null) {
                        GText(
                            weeklyCountText(progress.countedCount, target),
                            style = GTheme.typography.number,
                        )
                        GProgressBar(if (target > 0) progress.countedCount.toFloat() / target else 0f, Modifier.fillMaxWidth())
                        if (progress.achieved) {
                            GText(stringResource(R.string.weekly_goal_achieved), color = GTheme.colors.primaryInk)
                        } else if (goal.thisWeek?.firstWeek != true) {
                            GText(stringResource(R.string.weekly_goal_remaining, (target - progress.countedCount).coerceAtLeast(0)))
                        }
                    } else {
                        GText(stringResource(R.string.weekly_goal_target_only, target))
                        GText(stringResource(R.string.weekly_goal_progress_unknown), color = GTheme.colors.muted)
                    }
                }
                if (goal.thisWeek?.firstWeek == true && progress?.achieved != true) {
                    GText(stringResource(R.string.weekly_goal_first_week))
                }
                goal.nextWeek?.targetCount?.takeIf { it != target }?.let {
                    GText(stringResource(R.string.weekly_goal_next_week, it))
                }
                GButton(stringResource(R.string.weekly_goal_change), onOpenSheet, tone = GButtonTone.Outline)
            }
        }
    }
}
