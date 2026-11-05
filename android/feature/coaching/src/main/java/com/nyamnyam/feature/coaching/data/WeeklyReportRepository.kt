package com.nyamnyam.feature.coaching.data

import com.nyamnyam.feature.coaching.data.model.HealthGoal
import com.nyamnyam.feature.coaching.data.model.WeeklyReportLoad
import java.time.LocalDate

/**
 * 주간 리포트 화면과 성장 탭 카드가 의존하는 유일한 데이터 창구(ADR-04, 규칙 viewmodel-repository-only, 플랜 S15P31E101-461 D4).
 * 원격 조회는 [WeeklyReportSource]에, 열어 본 주의 기억은 [WeeklyReportSeenStore]에 숨긴다.
 */
interface WeeklyReportRepository {
    /** 가장 최근 리포트(`GET /api/v1/weekly-reports/me/latest`) */
    suspend fun latest(): WeeklyReportLoad

    /** [weekStartDate] 주의 리포트(`GET /api/v1/weekly-reports/me/{weekStartDate}`) */
    suspend fun ofWeek(weekStartDate: LocalDate): WeeklyReportLoad

    /** 지금 회원이 마지막으로 연 리포트의 주. 연 적이 없으면 null이다 */
    suspend fun lastOpenedWeek(): LocalDate?

    /** 리포트 화면을 열었다. 그 주를 기억해 성장 탭 카드를 숨긴다(설계 결정 D7·D8). 기억한 주보다 이른 주는 기억을 바꾸지 않는다(리뷰 W1) */
    suspend fun rememberOpened(weekStartDate: LocalDate)

    /** 지금 회원의 건강 목표. 읽지 못하면 null이다(체중 칩 색에만 쓴다) */
    suspend fun healthGoal(): HealthGoal?
}
