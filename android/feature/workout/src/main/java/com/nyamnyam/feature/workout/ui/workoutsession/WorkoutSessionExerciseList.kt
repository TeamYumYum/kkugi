package com.nyamnyam.feature.workout.ui.workoutsession

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GSheet
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.gNum
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.SessionExercise
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.completedCount

/**
 * 종목 목록 시트(시안 W5′b, 안 B). 제목 "종목 5개"와 끝낸 세트 수, 옅은 회색 판 위의 종목 줄(번호 01·이름·"N / M세트 · 지금"),
 * 지금 종목의 "건너뛰기", 다른 종목의 꺾쇠. 다른 종목을 누르면 그 종목으로 옮겨 가고, 건너뛴 종목은 "되돌리기"로 되돌린다.
 * 순서 바꾸기는 요구사항에 없어 두지 않는다. 아래 "+ 종목 추가"와, 구분선 아래 작은 빨간 "운동 취소 · 기록 버리기"(W28)를 둔다
 */
@Composable
internal fun ExerciseListSheet(
    uiState: WorkoutSessionUiState,
    session: WorkoutSession,
    actions: WorkoutSessionActions,
) {
    val colors = GTheme.colors
    GSheet(onDismiss = { actions.onExerciseList(false) }) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                GText(
                    stringResource(R.string.session_list_title, session.performedExercises.size),
                    Modifier.weight(1f),
                    style = GTheme.typography.body.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold),
                )
                GText(
                    stringResource(R.string.session_done_sets, session.completedCount(), session.totalSetCount()),
                    style =
                        GTheme.typography.small
                            .copy(fontSize = 11.5.sp)
                            .gNum(),
                    color = colors.muted,
                )
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(colors.background, RoundedCornerShape(GTheme.radius.card))
                    .padding(horizontal = 12.dp),
            ) {
                session.performedExercises.forEachIndexed { index, exercise ->
                    if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
                    ExerciseListRow(index, exercise, exercise.sortOrder == uiState.position?.exerciseOrder, actions)
                }
            }
            Row(
                Modifier
                    .padding(top = 0.dp)
                    .heightIn(min = 34.dp)
                    .clickable(role = Role.Button) {
                        actions.onExerciseList(false)
                        actions.onAddExercise()
                    }.padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                GIcon("plus", null, tint = colors.primaryInk, size = 14.dp)
                GText(stringResource(R.string.routine_add_exercise), style = GTheme.typography.chip, color = colors.primaryInk)
            }
            Column {
                Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
                Box(Modifier.fillMaxWidth().padding(top = 2.dp), contentAlignment = Alignment.Center) {
                    GText(
                        stringResource(R.string.session_list_cancel),
                        Modifier
                            .clickable(role = Role.Button, onClick = actions.onDiscardRequest)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        style = GTheme.typography.chip,
                        color = colors.danger,
                    )
                }
            }
        }
    }
}

/** `.lv`(높이 46): `.no` "01"(11px 800 파랑, 폭 18), 이름 13.5px, "N / M세트 · 지금", 오른쪽에 건너뛰기(지금 종목)·되돌리기(건너뛴 종목)·꺾쇠 */
@Composable
private fun ExerciseListRow(
    index: Int,
    exercise: SessionExercise,
    current: Boolean,
    actions: WorkoutSessionActions,
) {
    val colors = GTheme.colors
    val completed = exercise.sets.count { it.status == SetStatus.COMPLETED }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 46.dp)
            .clickable(role = Role.Button) { actions.onViewExercise(exercise.sortOrder) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        GText(
            "%02d".format(index + 1),
            Modifier.width(18.dp),
            style =
                GTheme.typography.small
                    .copy(fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                    .gNum(),
            color = colors.primaryInk,
        )
        Column(Modifier.weight(1f)) {
            GText(
                exercise.exerciseName,
                style =
                    GTheme.typography.body.copy(
                        fontSize = 13.5.sp,
                        lineHeight = 17.5.sp,
                        fontWeight = if (current) FontWeight.Bold else FontWeight.Medium,
                    ),
                color = if (exercise.skipped) colors.muted else colors.text,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                val small = GTheme.typography.small.copy(fontSize = 11.5.sp, lineHeight = 15.sp)
                GText(
                    stringResource(R.string.session_list_progress, completed, exercise.listSetCount()),
                    style = small.gNum(),
                    color = colors.muted,
                )
                val status =
                    when {
                        current -> R.string.session_list_now
                        exercise.skipped && completed > 0 -> R.string.session_exercise_partial
                        exercise.skipped -> R.string.session_exercise_skipped
                        else -> null
                    }
                status?.let {
                    GText(
                        "· ${stringResource(it)}",
                        style = small.copy(fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal),
                        color = if (current) colors.primaryInk else colors.muted,
                    )
                }
            }
        }
        when {
            current ->
                OutlinePillButton(
                    stringResource(R.string.session_list_skip),
                    SessionIcons.skip,
                    { actions.onSkipExercise(exercise.sortOrder) },
                    height = 30.dp,
                    horizontalPadding = 10.dp,
                    iconSize = 13.dp,
                    gap = 3.dp,
                )
            exercise.skipped -> TextAction(stringResource(R.string.session_list_unskip)) { actions.onUnskipExercise(exercise.sortOrder) }
            else -> GIcon("chev", null, tint = colors.disabled, size = 16.dp)
        }
    }
}

/** 목록과 확인 화면의 "N / M세트"의 M. 건너뛴 종목은 건너뛴 세트까지, 아니면 지운 세트를 뺀 세트 수다 */
internal fun SessionExercise.listSetCount(): Int = if (skipped) sets.size else sets.count { it.status != SetStatus.SKIPPED }

/** "끝낸 세트 N / M"의 M */
internal fun WorkoutSession.totalSetCount(): Int = performedExercises.sumOf { it.listSetCount() }
