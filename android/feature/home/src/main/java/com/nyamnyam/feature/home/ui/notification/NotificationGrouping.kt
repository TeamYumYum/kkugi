package com.nyamnyam.feature.home.ui.notification

import com.nyamnyam.feature.home.data.model.HomeNotification
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** 알림함의 한 묶음. [title]은 "오늘", "이번 주", "이전" 중 하나다 */
data class NotificationSection(
    val title: String,
    val items: List<HomeNotification>,
)

/**
 * 알림을 받은 날로 묶고 시각을 적는 규칙(S15P31E101-615 D6). 날짜는 한국 시간으로 정한다(REQ-NF-06).
 * 이번 주는 이번 주 월요일부터 어제까지다. 그 전은 모두 "이전"이다.
 */
internal object NotificationGrouping {
    const val TODAY = "오늘"
    const val THIS_WEEK = "이번 주"
    const val EARLIER = "이전"

    val KOREA: ZoneId = ZoneId.of("Asia/Seoul")

    /** 들어온 순서(최신순)를 지키며 묶는다. 빈 묶음은 뺀다 */
    fun sections(
        items: List<HomeNotification>,
        today: LocalDate,
    ): List<NotificationSection> {
        val weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val byTitle = items.groupBy { sectionOf(it, today, weekStart) }
        return listOf(TODAY, THIS_WEEK, EARLIER).mapNotNull { title ->
            byTitle[title]?.let { NotificationSection(title, it) }
        }
    }

    /** 항목의 시각 표기. 오늘이면 "오후 5:05", 이번 주면 "월요일", 그 전이면 "11월 2일"이다. 해가 다르면 해를 붙인다 */
    fun timeLabel(
        item: HomeNotification,
        today: LocalDate,
    ): String {
        val sent = item.sentAt.atZoneSameInstant(KOREA)
        val date = sent.toLocalDate()
        val weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        return when {
            // 기기 시계가 늦어 미래로 보이는 알림도 "오늘" 묶음에 있으므로 시각으로 적는다(리뷰 F5)
            !date.isBefore(today) -> {
                val hour = sent.hour
                val half = if (hour < NOON) "오전" else "오후"
                val hour12 = if (hour % NOON == 0) NOON else hour % NOON
                "$half $hour12:${sent.minute.toString().padStart(2, '0')}"
            }
            !date.isBefore(weekStart) && date.isBefore(today) -> WEEKDAYS.getValue(date.dayOfWeek)
            date.year == today.year -> "${date.monthValue}월 ${date.dayOfMonth}일"
            else -> "${date.year}년 ${date.monthValue}월 ${date.dayOfMonth}일"
        }
    }

    private fun sectionOf(
        item: HomeNotification,
        today: LocalDate,
        weekStart: LocalDate,
    ): String {
        val date = item.sentAt.atZoneSameInstant(KOREA).toLocalDate()
        return when {
            !date.isBefore(today) -> TODAY
            !date.isBefore(weekStart) -> THIS_WEEK
            else -> EARLIER
        }
    }

    private const val NOON = 12

    private val WEEKDAYS =
        mapOf(
            DayOfWeek.MONDAY to "월요일",
            DayOfWeek.TUESDAY to "화요일",
            DayOfWeek.WEDNESDAY to "수요일",
            DayOfWeek.THURSDAY to "목요일",
            DayOfWeek.FRIDAY to "금요일",
            DayOfWeek.SATURDAY to "토요일",
            DayOfWeek.SUNDAY to "일요일",
        )
}
