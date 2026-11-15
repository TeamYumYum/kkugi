package com.nyamnyam.feature.home.data.model

import java.time.Instant

/**
 * 홈이 보여 주는 두 스트릭과 받은 배지 수(REQ-HOME-02). 성장 조회 API(`GET /api/v1/growth/me`, `GrowthSummaryResponse`)에서
 * 홈이 쓰는 값만 담는다. 이번 주 칸과 가장 긴 기록은 성장 탭(:feature:growth)의 몫이라 담지 않는다(ADR-0028).
 *
 * @property started 꾸기를 받았는지. 온보딩 전 회원은 false이고 두 스트릭이 0이다
 * @property dietDays 식단 스트릭 일수. 온보딩 직후는 0이다
 * @property workoutWeeks 운동 스트릭 주수. 온보딩 직후는 0이다
 * @property loadedAt 이 값을 서버에서 받은 시각. 오프라인 배너의 "HH:mm 기준"에 쓰고, 표시할 때 한국 시간으로 바꾼다(REQ-HOME-06, REQ-NF-06)
 * @property earnedBadgeCount 홈에는 개수만 필요하므로, 서버가 지급 시각을 준 배지 수만 담는다(ADR-0028).
 * @property recentBadge 받은 시각이 가장 늦은 배지. 요약 시트의 배지 카드가 쓴다. 받은 배지가 없으면 null이다(REQ-GROWTH-11, S15P31E101-601 D9)
 * @property nextDietBadge 다음에 받을 식단 스트릭 배지. 스트릭 시트가 쓴다. 더 받을 것이 없으면 null이다(S15P31E101-602 D2·D4)
 */
data class HomeStreaks(
    val started: Boolean,
    val dietDays: Int,
    val workoutWeeks: Int,
    val loadedAt: Instant,
    val earnedBadgeCount: Int = 0,
    val recentBadge: HomeBadge? = null,
    val nextDietBadge: HomeNextBadge? = null,
)

/** 받은 배지 하나. 이름은 서버가 준 그대로 쓴다 */
data class HomeBadge(
    val name: String,
    val earnedAt: Instant,
)

/**
 * 다음에 받을 식단 스트릭 배지(S15P31E101-602 D2·D3). 서버가 주지 않는 값이라 홈이 같은 성장 조회 응답으로 센다.
 *
 * @property name 서버가 준 배지 이름
 * @property remainingDays 배지까지 더 지켜야 하는 날. 문턱에 이미 닿아 서버의 지급을 기다리는 중이면 null이다
 */
data class HomeNextBadge(
    val name: String,
    val remainingDays: Int?,
)
