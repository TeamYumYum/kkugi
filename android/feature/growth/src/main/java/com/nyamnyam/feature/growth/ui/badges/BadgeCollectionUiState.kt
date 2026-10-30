package com.nyamnyam.feature.growth.ui.badges

import com.nyamnyam.feature.growth.data.model.GrowthSummary

/**
 * 뱃지 모음 화면이 그리는 불변 상태(플랜 S15P31E101-260 설계 결정 8).
 *
 * @property badges 서버가 준 뱃지 칸. 처음 불러오기 전과 실패했을 때는 null이다. 서버가 뱃지를 하나도 주지 않으면 빈 목록이다
 * @property hasError 마지막 불러오기가 실패했으면 true
 */
data class BadgeCollectionUiState(
    val isLoading: Boolean = true,
    val badges: List<BadgeItem>? = null,
    val hasError: Boolean = false,
)

/**
 * 성장 조회 결과를 뱃지 칸으로 바꾼다. 새 API를 쓰지 않고 성장 탭과 같은 값을 쓴다.
 *
 * 받았는지와 받은 날짜는 서버 값을 그대로 쓴다. 꾸기를 받기 전([GrowthSummary.started]가 false)이면 남은 일수를
 * 지금 스트릭이 아니라 0일 기준으로 센다. 스트릭 상세와 같은 규칙이다.
 */
internal fun GrowthSummary.toBadges(): List<BadgeItem> = badges.toItems(dietStreakDays = if (started) dietStreak.days else 0)
