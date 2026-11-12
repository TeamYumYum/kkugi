package com.nyamnyam.feature.home.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GFlame
import com.nyamnyam.designsystem.g.GSheet
import com.nyamnyam.designsystem.g.GStreakDays
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.home.data.model.HomeDietWeek
import com.nyamnyam.feature.home.data.model.HomeStreaks
import java.time.DayOfWeek
import java.time.temporal.TemporalAdjusters

/**
 * 시안 G H3 스트릭 시트(S15P31E101-602). 상단 "N일 연속"을 누르면 홈 위에 뜬다.
 * 불꽃과 식단 일수, 이번 주 요일 칸, 운동 스트릭과 다음 식단 뱃지를 보인다. 서버가 주지 않은 값은 그 줄을 그리지 않는다(ADR-0033).
 * 덮개 탭·뒤로 가기·아래로 끌기·닫기 버튼이 모두 닫는다([GSheet]).
 *
 * @param week 이번 주 식단 판정. null이면 요일 칸을 그리지 않는다(D7)
 */
@Composable
internal fun GHomeStreakSheet(
    streaks: HomeStreaks,
    week: HomeDietWeek?,
    onDismiss: () -> Unit,
) {
    GSheet(onDismiss = onDismiss) {
        Box(
            Modifier.align(Alignment.CenterHorizontally).padding(top = GTheme.spacing.small),
            contentAlignment = Alignment.BottomCenter,
        ) {
            GFlame(Modifier.padding(bottom = FLAME_NUMBER_OVERLAP), GTheme.colors.primary, size = FLAME_SIZE)
            GText(streaks.dietDays.toString(), style = GTheme.typography.streak)
        }
        GText(
            HomeTexts.streakSheetHeadline(streaks.dietDays),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        week?.let {
            // GStreakDays는 빈 칸을 모두 "미완료"로 읽는다. 판정 없는 날과 앞날을 미달성으로 낭독하지 않게 낭독만 바꾼다(리뷰 F1)
            val description = it.daysDescription()
            GStreakDays(it.marks(), Modifier.clearAndSetSemantics { contentDescription = description }, color = GTheme.colors.primary)
        }
        Column(
            Modifier
                .fillMaxWidth()
                .background(GTheme.colors.background, RoundedCornerShape(GTheme.radius.card))
                .padding(horizontal = BOX_PADDING),
        ) {
            StreakSheetRow(HomeTexts.STREAK_SHEET_WORKOUT, divided = false) {
                GText(HomeTexts.streakSheetWeeks(streaks.workoutWeeks), style = GTheme.typography.label)
            }
            streaks.nextDietBadge?.let { badge ->
                StreakSheetRow(HomeTexts.STREAK_SHEET_NEXT_BADGE, divided = true) {
                    GText(badge.name, style = GTheme.typography.label)
                    badge.remainingDays?.let {
                        GText(HomeTexts.streakSheetRemaining(it), style = GTheme.typography.caption, color = GTheme.colors.muted)
                    }
                }
            }
        }
        GButton(HomeTexts.STREAK_SHEET_CLOSE, onClick = { dismiss() }, modifier = Modifier.fillMaxWidth())
    }
}

/** 회색 상자의 한 줄. 왼쪽 이름, 오른쪽 값. 낭독은 한 줄로 묶는다 */
@Composable
private fun StreakSheetRow(
    label: String,
    divided: Boolean,
    value: @Composable () -> Unit,
) {
    val line = GTheme.colors.line
    val border = GTheme.spacing.hairline
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = GTheme.spacing.touchTarget)
            .then(
                if (divided) Modifier.drawBehind { drawRect(line, Offset.Zero, Size(size.width, border.toPx())) } else Modifier,
            ).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
    ) {
        GText(label)
        Spacer(Modifier.weight(1f))
        value()
    }
}

/**
 * 월~일 칸. 달성으로 판정된 날만 체크하고, 오늘은 아직 판정 전이면 "오늘" 고리로 그린다.
 * 미달성과 판정 없음은 빈 칸으로 둔다. 판정이 없는 날을 미달성으로 추정하지 않는다
 */
private fun HomeDietWeek.marks(): List<Boolean?> {
    val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    return (0L until DAYS_IN_WEEK).map { offset ->
        val date = monday.plusDays(offset)
        when {
            judgments[date] == true -> true
            date == today -> null
            else -> false
        }
    }
}

/**
 * 요일 칸의 낭독 문구. 판정된 달성·미달성, 판정 전 오늘, 지난 판정 없음, 앞날을 구분한다.
 * 예: "이번 주 식단, 월 달성, 화 미달성, 수 오늘, 목 예정, 금 예정, 토 예정, 일 예정"
 */
internal fun HomeDietWeek.daysDescription(): String {
    val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val days =
        DAY_LABELS.mapIndexed { index, label ->
            val date = monday.plusDays(index.toLong())
            val state =
                when {
                    judgments[date] == true -> "달성"
                    judgments[date] == false -> "미달성"
                    date == today -> "오늘"
                    date > today -> "예정"
                    else -> "판정 없음"
                }
            "$label $state"
        }
    return (listOf("이번 주 식단") + days).joinToString(", ")
}

private val DAY_LABELS = listOf("월", "화", "수", "목", "금", "토", "일")
private const val DAYS_IN_WEEK = 7L
private val FLAME_SIZE = 84.dp
private val FLAME_NUMBER_OVERLAP = 12.dp
private val BOX_PADDING = 14.dp
