package com.nyamnyam.feature.growth.ui.badges

import com.nyamnyam.feature.growth.data.model.GrowthSummary

/**
 * 배지 모음 화면이 그리는 불변 상태(플랜 S15P31E101-260 설계 결정 8).
 *
 * @property badges 서버가 준 배지 칸. 처음 불러오기 전과 실패했을 때는 null이다. 서버가 배지를 하나도 주지 않으면 빈 목록이다
 * @property hasError 마지막 불러오기가 실패했으면 true
 */
data class BadgeCollectionUiState(
    val isLoading: Boolean = true,
    val badges: List<BadgeItem>? = null,
    val hasError: Boolean = false,
)

/**
 * 성장 조회 결과를 배지 칸으로 바꾼다. 새 API를 쓰지 않고 성장 탭과 같은 값을 쓴다.
 *
 * 화면에서 획득 여부를 추정하지 않도록 서버의 획득 상태와 날짜를 그대로 쓴다.
 * 꾸기를 받기 전에는 저장된 스트릭을 표시하지 않으므로 두 스트릭 모두 0부터 센다.
 */
internal fun GrowthSummary.toBadges(): List<BadgeItem> =
    badges.toItems(
        dietStreakDays = if (started) dietStreak.days else 0,
        workoutStreakWeeks = if (started) workoutStreak.weeks else 0,
    )
