package com.nyamnyam.feature.home.data

import com.nyamnyam.core.network.apiCall
import com.nyamnyam.core.network.service.GrowthService
import com.nyamnyam.feature.home.data.model.HomeStreaks
import java.time.Clock
import javax.inject.Inject

/**
 * [HomeRepository] 구현. 성장 조회 API(`GET /api/v1/growth/me`)를 불러 홈이 쓰는 스트릭 값만 [HomeStreaks]로 옮긴다.
 * 같은 응답을 성장 탭(`DefaultGrowthRepository`)도 따로 매핑한다. 계약이 바뀌면 두 곳을 함께 고친다(ADR-0028 결과).
 * feature 모듈은 Room을 쓰지 않으며, 마지막 값은 ViewModel 메모리에만 둔다(ADR-0023, 플랜 S15P31E101-194 D5).
 *
 * 실패는 모두 `ApiException`으로 던진다. 연결 실패는 `apiCall`이 `ApiException.NETWORK`로 바꾼다.
 *
 * @param clock 받은 시각([HomeStreaks.loadedAt])을 정한다. 테스트가 고정한다
 */
class DefaultHomeRepository internal constructor(
    private val service: GrowthService,
    private val clock: Clock,
) : HomeRepository {
    @Inject
    constructor(service: GrowthService) : this(service, Clock.systemUTC())

    override suspend fun loadStreaks(): HomeStreaks {
        val response = apiCall({ service.me() }) { it.data }
        return HomeStreaks(
            started = response.started,
            dietDays = response.diet.currentDays,
            workoutWeeks = response.workout.currentWeeks,
            loadedAt = clock.instant(),
        )
    }
}
