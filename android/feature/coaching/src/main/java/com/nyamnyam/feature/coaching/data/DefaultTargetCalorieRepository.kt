package com.nyamnyam.feature.coaching.data

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.apiCall
import com.nyamnyam.core.network.apiCallUnit
import com.nyamnyam.core.network.generated.model.BasisResponse
import com.nyamnyam.core.network.generated.model.CoachingPlanResponse
import com.nyamnyam.core.network.generated.model.RecalcChoiceRequest
import com.nyamnyam.core.network.generated.model.TargetChangeRequest
import com.nyamnyam.core.network.service.CoachingService
import com.nyamnyam.feature.coaching.data.model.HoldReason
import com.nyamnyam.feature.coaching.data.model.RecalcResult
import com.nyamnyam.feature.coaching.data.model.TargetBasis
import com.nyamnyam.feature.coaching.data.model.TargetCalorie
import com.nyamnyam.feature.coaching.data.model.TargetCalorieLoad
import com.nyamnyam.feature.coaching.data.model.TargetChangeResult
import java.math.BigDecimal
import java.math.RoundingMode
import javax.inject.Inject
import kotlin.math.roundToInt

/**
 * [TargetCalorieRepository] 구현. 계획 조회·직접 수정·다시 계산 API(`/api/v1/coaching-plan/me`, S15P31E101-499)를 부른다.
 * 실패는 [ApiException]의 코드로 결과 타입에 담는다. ViewModel은 네트워크 타입을 모른다.
 */
class DefaultTargetCalorieRepository
    @Inject
    constructor(
        private val service: CoachingService,
    ) : TargetCalorieRepository {
        override suspend fun load(): TargetCalorieLoad =
            try {
                TargetCalorieLoad.Loaded(apiCall({ service.getCoachingPlan() }) { it.data }.toTargetCalorie())
            } catch (e: ApiException) {
                when (e.code) {
                    in TOKEN_REJECTED -> TargetCalorieLoad.LoginRequired
                    MEMBER_NOT_ONBOARDED -> TargetCalorieLoad.OnboardingRequired
                    ApiException.NETWORK -> TargetCalorieLoad.Network
                    else -> TargetCalorieLoad.Failure
                }
            }

        override suspend fun changeTarget(targetKcal: Int): TargetChangeResult =
            try {
                val saved = apiCall({ service.changeCoachingPlanTarget(TargetChangeRequest(targetKcal = targetKcal)) }) { it.data }
                TargetChangeResult.Saved(saved.toTargetCalorie())
            } catch (e: ApiException) {
                when (e.code) {
                    TARGET_OUT_OF_RANGE -> TargetChangeResult.OutOfRange
                    in TOKEN_REJECTED -> TargetChangeResult.LoginRequired
                    MEMBER_NOT_ONBOARDED -> TargetChangeResult.OnboardingRequired
                    ApiException.NETWORK -> TargetChangeResult.Network
                    else -> TargetChangeResult.Failure
                }
            }

        override suspend fun recalculate(): RecalcResult = choose(recalculate = true)

        override suspend fun dismissRecalc(): RecalcResult = choose(recalculate = false)

        private suspend fun choose(recalculate: Boolean): RecalcResult =
            try {
                apiCallUnit { service.chooseCoachingPlanRecalc(RecalcChoiceRequest(recalculate = recalculate)) }
                RecalcResult.Done
            } catch (e: ApiException) {
                when (e.code) {
                    RECALC_UNAVAILABLE -> RecalcResult.Unavailable
                    CONFLICT -> RecalcResult.Conflict
                    in TOKEN_REJECTED -> RecalcResult.LoginRequired
                    MEMBER_NOT_ONBOARDED -> RecalcResult.OnboardingRequired
                    ApiException.NETWORK -> RecalcResult.Network
                    else -> RecalcResult.Failure
                }
            }

        private companion object {
            const val TARGET_OUT_OF_RANGE = "COACHING_TARGET_OUT_OF_RANGE"
            const val RECALC_UNAVAILABLE = "COACHING_RECALC_UNAVAILABLE"
            const val CONFLICT = "CONFLICT"
            const val MEMBER_NOT_ONBOARDED = "MEMBER_NOT_ONBOARDED"

            /** 다시 시도해도 풀리지 않는 토큰 오류. 다시 로그인한다(체중 기록과 같다) */
            val TOKEN_REJECTED = setOf("UNAUTHORIZED", "AUTH_TOKEN_EXPIRED")
        }
    }

/** 생성 DTO를 화면 모델로 바꾼다. 새 필드가 없는 옛 서버 응답은 근거와 범위 없이 목표만 담는다. */
internal fun CoachingPlanResponse.toTargetCalorie(): TargetCalorie {
    val min = manualRange?.minKcal
    val max = manualRange?.maxKcal
    return TargetCalorie(
        targetKcal = targetKcal.kcal(),
        recommendedKcal = recommendedKcal?.kcal(),
        manualTarget = manualTarget == true,
        range = if (min != null && max != null && min <= max) min..max else null,
        basis = basis?.toBasis(),
        recalcPending = recalcPending,
    )
}

private fun BasisResponse.toBasis(): TargetBasis =
    TargetBasis(
        avgIntakeKcal = avgIntakeKcal,
        loggedDays = loggedDays,
        weighIns = weighIns,
        weightKgPerWeek = weightKgPerWeek,
        estimatedTdeeKcal = estimatedTdeeKcal?.roundToInt(),
        holdReason =
            when (holdReason) {
                BasisResponse.HoldReason.NOT_ENOUGH_RECORDS -> HoldReason.NOT_ENOUGH_RECORDS
                BasisResponse.HoldReason.IMPLAUSIBLE_RECORDS -> HoldReason.IMPLAUSIBLE_RECORDS
                null -> null
            },
        goalCheckNeeded = goalCheckNeeded == true,
    )

/** 목표는 소수 첫째 자리까지 온다. 화면은 정수로 보인다(홈 칼로리와 같은 반올림). */
private fun BigDecimal.kcal(): Int = setScale(0, RoundingMode.HALF_UP).toInt()
