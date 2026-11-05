package com.nyamnyam

import com.nyamnyam.feature.coaching.ui.weeklyreport.WeeklyReportNavigation
import java.time.LocalDate
import java.time.format.DateTimeParseException

/**
 * 알림을 눌러 열 때의 목적지(플랜 S15P31E101-461 D10·D11). 알림 게시가 실행 Intent에 extra를 싣고, [MainActivity]가 이 객체로 경로를 얻는다.
 * 경로는 위젯 목적지와 같은 대기 방식([PendingWidgetDestination])으로 시작 흐름이 끝난 뒤에 연다.
 */
internal object PushDestination {
    /** 실행 Intent의 목적지 이름 extra */
    const val EXTRA_DESTINATION = "push_destination"

    /** 주간 리포트 목적지 이름 */
    const val WEEKLY_REPORT = "weekly_report"

    /** 주간 리포트의 주(ISO 날짜) extra. 서버 알림 데이터의 이름과 같다(S15P31E101-460 D8) */
    const val EXTRA_WEEK_START_DATE = "weekStartDate"

    /** 주간 리포트 알림 키의 앞부분(S15P31E101-460 D8) */
    const val WEEKLY_REPORT_KEY_PREFIX = "WEEKLY_REPORT:"

    /** 목적지 이름과 주로 경로를 만든다. 모르는 목적지이거나 날짜가 잘못되면 null이고, 그때는 앱만 연다 */
    fun routeOf(
        destination: String?,
        weekStartDate: String?,
    ): String? {
        if (destination != WEEKLY_REPORT || weekStartDate == null) return null
        val week =
            try {
                LocalDate.parse(weekStartDate)
            } catch (e: DateTimeParseException) {
                return null
            }
        return WeeklyReportNavigation.route(week.toString())
    }

    /**
     * 화면을 만들 때 알림에서 받을 경로를 고른다(리뷰 W3, 위젯의 `WidgetDestination.initialValue`와 같은 규칙).
     * 화면 재생성 때는 저장해 둔 주간 리포트 경로만 복원한다. 최근 앱 화면에서 다시 열 때는 이전 알림 Intent를 쓰지 않는다.
     * 그 밖에는 Intent의 목적지로 경로를 만든다
     */
    fun initialRoute(
        savedRoute: String?,
        restored: Boolean,
        fromHistory: Boolean,
        destination: String?,
        weekStartDate: String?,
    ): String? =
        when {
            restored -> savedRoute?.takeIf(::isRoute)
            fromHistory -> null
            else -> routeOf(destination, weekStartDate)
        }

    /** 화면 재생성 때 복원할 경로인지. 위젯 목적지 이름과 달리 이미 경로로 저장되어 있다 */
    fun isRoute(route: String?): Boolean = route?.startsWith(WeeklyReportNavigation.route("")) == true
}
