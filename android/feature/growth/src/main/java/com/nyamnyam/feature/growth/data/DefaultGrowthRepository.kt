package com.nyamnyam.feature.growth.data

import com.nyamnyam.feature.growth.data.model.GrowthSamples
import com.nyamnyam.feature.growth.data.model.GrowthSummary
import javax.inject.Inject

/**
 * [GrowthRepository] 구현. 데이터 소스는 생성자로 받는다(Hilt). feature 모듈은 Room을 쓰지 않는다
 * (규칙 feature-no-room, ADR-03: 로컬 저장은 :core의 Workout 테이블만).
 *
 * Growth 서버 API가 아직 없어 목데이터([GrowthSamples.ongoing])를 돌려준다.
 * 서버 API가 생기면 :core의 Retrofit 서비스를 생성자로 받아 그 응답을 [GrowthSummary]로 바꾼다.
 */
class DefaultGrowthRepository
    @Inject
    constructor() : GrowthRepository {
        override suspend fun loadSummary(): GrowthSummary = GrowthSamples.ongoing
    }
