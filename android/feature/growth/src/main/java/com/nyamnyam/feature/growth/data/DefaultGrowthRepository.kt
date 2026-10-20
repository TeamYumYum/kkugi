package com.nyamnyam.feature.growth.data

import com.nyamnyam.feature.growth.data.model.GrowthSamples
import com.nyamnyam.feature.growth.data.model.GrowthSummary
import javax.inject.Inject

/**
 * [GrowthRepository] 구현. 데이터 소스는 생성자로 받는다(Hilt). feature 모듈은 Room을 쓰지 않는다
 * (규칙 feature-no-room, ADR-03: 로컬 저장은 :core의 Workout 테이블만).
 *
 * 성장 조회 API(`GET /api/v1/growth/me`)는 있지만 :core의 생성 DTO가 아직 없어 목데이터([GrowthSamples.ongoing])를 돌려준다(ADR-0009).
 * 생성 DTO가 생기면 :core의 Retrofit 서비스를 생성자로 받아 그 응답을 [GrowthSummary]로 바꾸고, [GrowthSummary.today]는
 * 한국 시간 기기 시계로 채운다.
 */
class DefaultGrowthRepository
    @Inject
    constructor() : GrowthRepository {
        override suspend fun loadSummary(): GrowthSummary = GrowthSamples.ongoing
    }
