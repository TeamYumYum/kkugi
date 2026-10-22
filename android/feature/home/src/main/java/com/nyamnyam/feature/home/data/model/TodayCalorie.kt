package com.nyamnyam.feature.home.data.model

import java.time.Instant
import java.time.LocalDate

/**
 * 홈이 보여 주는 오늘 칼로리(REQ-HOME-03). 칼로리 요약 API(`GET /api/v1/daily-summaries/{date}`, `DailySummaryResponse`)의 값을
 * 정수 kcal로 담는다. 소수는 반올림한다(플랜 S15P31E101-208 D6).
 *
 * @property date 한국 시간 기준 날짜. 섭취가 늘었는지 비교할 때 같은 날인지 본다(D4)
 * @property goalReady 그날 목표가 준비되었는지. 온보딩 직후 잠깐 false일 수 있다(D5)
 * @property targetKcal 목표 칼로리. [goalReady]가 false면 null이다
 * @property intakeKcal 섭취 칼로리. 기록이 없으면 0이다
 * @property remainingKcal 남은 칼로리(목표 − 섭취). 더 먹으면 음수다. [goalReady]가 false면 null이다
 * @property loadedAt 이 값을 서버에서 받은 시각. 오프라인 배너의 기준 시각에 쓴다(REQ-HOME-06)
 */
data class TodayCalorie(
    val date: LocalDate,
    val goalReady: Boolean,
    val targetKcal: Int?,
    val intakeKcal: Int,
    val remainingKcal: Int?,
    val loadedAt: Instant,
)
