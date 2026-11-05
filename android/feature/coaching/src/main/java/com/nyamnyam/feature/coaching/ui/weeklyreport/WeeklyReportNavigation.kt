package com.nyamnyam.feature.coaching.ui.weeklyreport

/** 리포트 화면 경로. :app의 내비게이션 그래프, 성장 탭 카드, 알림 탭이 이 경로로 연다(플랜 S15P31E101-461 D3) */
object WeeklyReportNavigation {
    const val ARG_WEEK_START_DATE = "weekStartDate"
    const val ROUTE = "weekly-report/{$ARG_WEEK_START_DATE}"

    fun route(weekStartDate: String) = "weekly-report/$weekStartDate"
}
