package com.nyamnyam.feature.growth.data

import com.nyamnyam.feature.growth.data.model.GrowthSummary

/**
 * ViewModel이 의존하는 유일한 데이터 창구(ADR-04, 규칙 viewmodel-repository-only).
 * 원격(:core의 Retrofit 서비스)·로컬 데이터 소스와 DTO ↔ 모델 매핑은 구현([DefaultGrowthRepository])에 숨긴다.
 */
interface GrowthRepository {
    /** 성장 탭에 보여 줄 꾸기와 두 스트릭의 현재 값을 가져온다. 실패하면 예외를 던진다. */
    suspend fun loadSummary(): GrowthSummary
}
