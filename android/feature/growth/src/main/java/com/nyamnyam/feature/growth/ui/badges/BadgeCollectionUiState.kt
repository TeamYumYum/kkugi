package com.nyamnyam.feature.growth.ui.badges

import com.nyamnyam.feature.growth.data.model.GrowthSummary

/**
 * 뱃지 모음 화면이 그리는 불변 상태(플랜 S15P31E101-260 설계 결정 8).
 *
 * @property badges 식단 마일스톤 뱃지 4칸. 처음 불러오기 전과 실패했을 때는 null이다
 * @property hasError 마지막 불러오기가 실패했으면 true
 */
data class BadgeCollectionUiState(
    val isLoading: Boolean = true,
    val badges: List<DietBadge>? = null,
    val hasError: Boolean = false,
)

/**
 * 성장 조회 결과를 뱃지 4칸으로 바꾼다. 새 API를 쓰지 않고 성장 탭과 같은 값을 쓴다.
 * 꾸기를 받기 전([GrowthSummary.started]가 false)은 서버가 보관해 둔 값이 있어도 0으로 본다. 스트릭 상세와 같은 규칙이다.
 */
internal fun GrowthSummary.toBadges(): List<DietBadge> =
    if (started) {
        dietBadges(days = dietStreak.days, longestDays = dietStreak.longestDays)
    } else {
        dietBadges(days = 0, longestDays = 0)
    }
