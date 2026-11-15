package com.nyamnyam.feature.workout.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.nyamnyam.feature.workout.R

/**
 * 이번 주 운동 횟수 문구. 운동 탭, 루틴 목록, 운동 기록이 같은 문구를 쓴다(S15P31E101-705).
 * 목표를 채우지 못했거나 딱 채웠으면 "2 / 3회", 넘었으면 "목표 1회 · 4회 했어요"처럼 분수 대신 문장으로 적는다
 */
@Composable
internal fun weeklyCountText(
    count: Int,
    target: Int,
): String =
    if (count > target) {
        stringResource(R.string.weekly_goal_progress_over, count, target)
    } else {
        stringResource(R.string.weekly_goal_progress, count, target)
    }

/** [weeklyCountText]를 보조기술이 읽는 문장으로 적는다 */
@Composable
internal fun weeklyCountDescription(
    count: Int,
    target: Int,
): String =
    if (count > target) {
        stringResource(R.string.weekly_goal_progress_over_description, count, target)
    } else {
        stringResource(R.string.weekly_goal_progress_description, count, target)
    }
