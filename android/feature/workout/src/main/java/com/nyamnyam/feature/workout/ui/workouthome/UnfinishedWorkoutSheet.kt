package com.nyamnyam.feature.workout.ui.workouthome

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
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
import com.nyamnyam.feature.workout.data.model.SCHEDULE_ZONE
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * W29 "끝내지 않은 운동이 있어요". 운동은 저절로 끝나지 않으므로(REQ-WORKOUT-17) 오래 둔 운동이 있으면 운동 탭이 보일 때 띄운다.
 * 시작 시각과 마지막 세트 시각을 적어 언제 멈췄는지 알게 한다. 주 단추 "끝내고 저장하기"는 끝내기 전 확인(W31), 둘째 "이어 하기"는 운동 화면,
 * "기록 버리기"는 운동 취소 확인(W28)으로 간다. 고르면 시트를 닫은 뒤 콜백을 부른다.
 *
 * @param today 오늘(한국 날짜). "어제(10월 27일) 오후 7:02"처럼 날짜를 오늘 기준으로 적는다
 */
@Composable
internal fun UnfinishedWorkoutSheet(
    workout: UnfinishedWorkout,
    today: LocalDate,
    onResume: () -> Unit,
    onFinish: () -> Unit,
    onDiscard: () -> Unit,
    onDismiss: () -> Unit,
) {
    GSheet(onDismiss = onDismiss) {
        val close: () -> Unit = { dismiss() }
        SheetKkugiHeader(
            title = stringResource(R.string.w_tab_unfinished_title),
            subtitle = stringResource(R.string.w_tab_unfinished_body),
        )
        TabCard(color = SHEET_BOX, shadow = false, padding = 12.dp, verticalPadding = 0.dp, gap = 0.dp) {
            LvRow(divider = false) {
                GText(
                    workout.routineName ?: stringResource(R.string.workout_free_title),
                    Modifier.weight(1f),
                    style = tabText(13.5f, FontWeight.Bold),
                    maxLines = 1,
                )
                GText(stringResource(R.string.w_tab_unfinished_sets, workout.completedSets), style = t4(), color = GTheme.colors.muted)
            }
            LvRow(divider = true) {
                GText(stringResource(R.string.w_tab_unfinished_started), Modifier.weight(1f), style = t4(), color = GTheme.colors.muted)
                GText(dayTime(workout.startedAt, today, withDate = true), style = t3(), color = GTheme.colors.subtleText)
            }
            LvRow(divider = true) {
                GText(stringResource(R.string.w_tab_unfinished_last_set), Modifier.weight(1f), style = t4(), color = GTheme.colors.muted)
                val last = workout.lastSetAt
                GText(
                    if (last != null) dayTime(last, today, withDate = false) else stringResource(R.string.w_tab_unfinished_no_set),
                    style = t3(),
                    color = GTheme.colors.subtleText,
                )
            }
        }
        // 오래 둔 운동은 끝내는 쪽이 흔하므로 "끝내고 저장하기"를 주 단추로 둔다(S15P31E101-670 결정 6)
        GButton(
            stringResource(R.string.w_tab_unfinished_finish),
            {
                close()
                onFinish()
            },
            Modifier.fillMaxWidth(),
        )
        GButton(
            stringResource(R.string.schedule_resume),
            {
                close()
                onResume()
            },
            Modifier.fillMaxWidth(),
            tone = GButtonTone.Line,
        )
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            TextAction(
                stringResource(R.string.w_tab_unfinished_discard),
                {
                    close()
                    onDiscard()
                },
            )
        }
    }
}

/**
 * "오늘 오후 7:02", "어제 오후 7:51", "어제(10월 27일) 오후 7:02", 그보다 앞이면 "10월 25일 오후 7:02".
 * [withDate]면 어제에도 날짜를 함께 적는다(시안 W29의 시작 줄)
 */
@Composable
internal fun dayTime(
    instant: Instant,
    today: LocalDate,
    withDate: Boolean,
): String {
    val date = instant.atZone(SCHEDULE_ZONE).toLocalDate()
    val clock = instant.startClockText()
    val monthDay = MONTH_DAY.format(date)
    return when {
        date == today -> stringResource(R.string.w_tab_day_today, clock)
        date == today.minusDays(1) && withDate -> stringResource(R.string.w_tab_day_yesterday_full, monthDay, clock)
        date == today.minusDays(1) -> stringResource(R.string.w_tab_day_yesterday, clock)
        else -> stringResource(R.string.w_tab_day_other, monthDay, clock)
    }
}

private val MONTH_DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("M월 d일", Locale.KOREAN)
