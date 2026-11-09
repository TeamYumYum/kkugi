package com.nyamnyam.feature.growth.data

import com.nyamnyam.feature.growth.data.model.EntranceMemory
import com.nyamnyam.feature.growth.data.model.GrowthSummary
import java.time.LocalDate

/**
 * ViewModel이 의존하는 유일한 데이터 창구(ADR-04, 규칙 viewmodel-repository-only).
 * 원격(:core의 Retrofit 서비스)·로컬 데이터 소스와 DTO ↔ 모델 매핑은 구현([DefaultGrowthRepository])에 숨긴다.
 */
interface GrowthRepository {
    /** 성장 탭에 보여 줄 꾸기와 두 스트릭의 현재 값을 가져온다. 실패하면 예외를 던진다. */
    suspend fun loadSummary(): GrowthSummary

    /** 성장 탭에 들어올 때의 연출을 정하려고 기기에 기억해 둔 값(플랜 S15P31E101-253 설계 결정 15~17). */
    suspend fun entranceMemory(): EntranceMemory

    /**
     * 연출을 시작할 때 본 날과, 축하 컷신을 띄웠으면 그 주를 기억한다. [celebratedWeek]가 null이면 이전 축하 기록을 그대로 둔다.
     * 이번에 보여 준 식단 스트릭 일수와 최고 기록도 함께 기억한다. 다음에 들어올 때 새 소식을 띄울지 정하는 데 쓴다(플랜 S15P31E101-260 설계 결정 4).
     * @param workoutWeeks 이번에 본 운동 주수다. 이전 호출과의 호환을 위해 null이면 저장하지 않는다.
     * @param workoutLongestWeeks 이번에 본 운동 최고 주수다. null이면 저장하지 않는다.
     */
    suspend fun rememberEntrance(
        seenOn: LocalDate,
        celebratedWeek: LocalDate?,
        dietDays: Int,
        dietLongestDays: Int,
        workoutWeeks: Int? = null,
        workoutLongestWeeks: Int? = null,
    )

    /** 획득 시트로 띄워 준 뱃지 종류를 기존 기록에 더한다. 하나를 띄울 때마다 부른다(S15P31E101-301 설계 결정 5). */
    suspend fun rememberShownBadges(codes: Set<String>)
}
