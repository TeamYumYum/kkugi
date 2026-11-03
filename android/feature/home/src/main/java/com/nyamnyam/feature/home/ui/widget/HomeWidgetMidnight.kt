package com.nyamnyam.feature.home.ui.widget

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * 위젯을 다시 그릴 다음 자정 시각(플랜 S15P31E101-456 D2·D8). 순수 함수라 단위 테스트한다.
 * 기기 시간대와 관계없이 한국 날짜로 계산한다. 위젯이 칼로리 날짜를 한국 날짜로 비교하기 때문이다(448 D8).
 */
object HomeWidgetMidnight {
    private val KOREA: ZoneId = ZoneId.of("Asia/Seoul")

    /** 자정 뒤 여유. 서버와 기기 시계 차이로 어제 날짜 값을 받는 일을 줄인다 */
    private val MARGIN: Duration = Duration.ofSeconds(30)

    /** 알람 창. Android 12 이상이 정확하지 않은 창 알람에 허용하는 가장 짧은 창이며, 자정 뒤 최대 지연이다(Q1) */
    val WINDOW: Duration = Duration.ofMinutes(10)

    /** [now]보다 뒤인 가장 가까운 한국 시간 00:00:30. [now]가 그 시각과 같으면 다음 날이다 */
    fun nextTrigger(now: Instant): Instant {
        val today = now.atZone(KOREA).toLocalDate()
        val todayTrigger = triggerOf(today)
        return if (now.isBefore(todayTrigger)) todayTrigger else triggerOf(today.plusDays(1))
    }

    private fun triggerOf(date: LocalDate): Instant = date.atStartOfDay(KOREA).plus(MARGIN).toInstant()
}
