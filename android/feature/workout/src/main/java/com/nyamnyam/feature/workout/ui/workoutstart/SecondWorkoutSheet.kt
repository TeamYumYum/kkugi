package com.nyamnyam.feature.workout.ui.workoutstart

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GSheet
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.ui.workouthome.CLOSE_TEXT
import com.nyamnyam.feature.workout.ui.workouthome.SHEET_BOX
import com.nyamnyam.feature.workout.ui.workouthome.SheetKkugiHeader
import com.nyamnyam.feature.workout.ui.workouthome.TabCard
import com.nyamnyam.feature.workout.ui.workouthome.TextAction
import com.nyamnyam.feature.workout.ui.workouthome.TodayTile
import com.nyamnyam.feature.workout.ui.workouthome.elapsedMinutes
import com.nyamnyam.feature.workout.ui.workouthome.startClockText
import com.nyamnyam.feature.workout.ui.workouthome.t4
import com.nyamnyam.feature.workout.ui.workouthome.tabText
import java.time.Instant

/**
 * W27 "진행 중인 운동이 있어요". 진행 중 운동이 있는데 다른 운동을 시작하려 할 때 뜬다(한 폰에 진행 중 운동 하나, D48).
 * 돌아가기, 저장하고 새 운동 시작(끝내기 확인 W31을 거친다), 버리고 새 운동 시작(운동 취소 확인 W28을 거친다), 닫기 중에서 고른다.
 * 단추마다 결과(저장/버림)를 문구에 적는다. 고르면 시트를 닫은 뒤 콜백을 부른다.
 *
 * @param newName 새로 시작하려는 운동 이름. 빈 운동이면 "빈 운동"이다
 */
@Composable
internal fun SecondWorkoutSheet(
    active: TodayTile.Active,
    newName: String,
    now: Instant,
    onResume: () -> Unit,
    onSaveAndStart: () -> Unit,
    onDiscardAndStart: () -> Unit,
    onDismiss: () -> Unit,
) {
    val activeName = active.routineName ?: stringResource(R.string.workout_free_title)
    GSheet(onDismiss = onDismiss) {
        val close: () -> Unit = { dismiss() }
        SheetKkugiHeader(
            title = stringResource(R.string.workout_start_active_title),
            subtitle = stringResource(R.string.workout_start_active_body),
        )
        TabCard(color = SHEET_BOX, shadow = false, padding = 12.dp, verticalPadding = 10.dp, gap = 0.dp) {
            GText(activeName, style = tabText(14f, FontWeight.Bold))
            GText(
                stringResource(
                    R.string.workout_start_active_detail,
                    active.startedAt.startClockText(),
                    elapsedMinutes(active.startedAt, now),
                    active.completedSets,
                ),
                style = t4(),
                color = GTheme.colors.muted,
            )
        }
        GButton(
            stringResource(R.string.w_tab_second_resume, withRo(activeName)),
            {
                close()
                onResume()
            },
            Modifier.fillMaxWidth(),
        )
        GButton(
            stringResource(R.string.w_tab_second_save, activeName, newName),
            {
                close()
                onSaveAndStart()
            },
            Modifier.fillMaxWidth(),
            tone = GButtonTone.Line,
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                TextAction(
                    stringResource(R.string.w_tab_second_discard, activeName, newName),
                    {
                        close()
                        onDiscardAndStart()
                    },
                )
            }
            Spacer(Modifier.padding(horizontal = 4.dp))
            TextAction(stringResource(R.string.w_tab_close), { close() }, color = CLOSE_TEXT)
        }
    }
}

/** 이름 뒤에 "로/으로"를 붙인다. 받침이 없거나 ㄹ 받침이면 "로"다(푸시 데이로, 하체 운동으로) */
internal fun withRo(name: String): String {
    val last = name.trimEnd().lastOrNull() ?: return name
    if (last !in '가'..'힣') return "${name}로"
    val jong = (last - '가') % JONG_COUNT
    return if (jong == 0 || jong == RIEUL) "${name}로" else "${name}으로"
}

private const val JONG_COUNT = 28
private const val RIEUL = 8
