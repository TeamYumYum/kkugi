package com.nyamnyam.feature.coaching.data.model

/**
 * 목표 칼로리 화면의 지금 계획(REQ-COACH-14, S15P31E101-499 계획 조회).
 *
 * @property targetKcal 지금 목표(kcal, 정수로 반올림)
 * @property recommendedKcal 추천 목표. 직접 정한 목표면 [targetKcal]과 다를 수 있다. 옛 서버면 null
 * @property manualTarget 회원이 직접 정한 목표인가. 주간 재조정이 바꾸지 않는다
 * @property range 직접 고칠 수 있는 범위(양 끝 포함). 옛 서버면 null이고 그때는 고칠 수 없다
 * @property basis 조정 근거. 근거가 없는 옛 계획이면 null
 * @property recalcPending 프로필이 바뀌어 다시 계산할지 묻는 중이다(REQ-COACH-17)
 */
data class TargetCalorie(
    val targetKcal: Int,
    val recommendedKcal: Int?,
    val manualTarget: Boolean,
    val range: IntRange?,
    val basis: TargetBasis?,
    val recalcPending: Boolean = false,
)

/**
 * 조정 근거. 첫 목표는 기록 관련 값이 비어 있다.
 *
 * @property avgIntakeKcal 지난 14일 중 기록한 날의 평균 섭취
 * @property weightKgPerWeek 체중 변화 속도(kg/주)
 * @property estimatedTdeeKcal 추정 소모 칼로리(kcal/일, 정수로 반올림)
 * @property holdReason 목표를 바꾸지 않은 이유. 조정했으면 null
 * @property goalCheckNeeded BMI 경계 때문에 유지 속도로 계산했다. 건강 목표를 바꿀지 확인을 권한다
 */
data class TargetBasis(
    val avgIntakeKcal: Int?,
    val loggedDays: Int?,
    val weighIns: Int?,
    val weightKgPerWeek: Double?,
    val estimatedTdeeKcal: Int?,
    val holdReason: HoldReason?,
    val goalCheckNeeded: Boolean,
)

/** 목표를 바꾸지 않은 이유(서버 `holdReason`). */
enum class HoldReason {
    NOT_ENOUGH_RECORDS,
    IMPLAUSIBLE_RECORDS,
}

/** 계획 조회 결과. */
sealed interface TargetCalorieLoad {
    data class Loaded(
        val target: TargetCalorie,
    ) : TargetCalorieLoad

    data object LoginRequired : TargetCalorieLoad

    data object OnboardingRequired : TargetCalorieLoad

    data object Network : TargetCalorieLoad

    data object Failure : TargetCalorieLoad
}

/** 직접 수정 결과. */
sealed interface TargetChangeResult {
    data class Saved(
        val target: TargetCalorie,
    ) : TargetChangeResult

    /** 추천값 80~120% 밖이거나 성별 하한 미만(`COACHING_TARGET_OUT_OF_RANGE`) */
    data object OutOfRange : TargetChangeResult

    data object LoginRequired : TargetChangeResult

    data object OnboardingRequired : TargetChangeResult

    data object Network : TargetChangeResult

    data object Failure : TargetChangeResult
}

/** 다시 계산 결과. */
sealed interface RecalcResult {
    data object Done : RecalcResult

    /** 계산 서버 실패(`COACHING_RECALC_UNAVAILABLE`). 목표는 그대로다 */
    data object Unavailable : RecalcResult

    /** 계산하는 사이 계획이 바뀌었다(`CONFLICT`) */
    data object Conflict : RecalcResult

    data object LoginRequired : RecalcResult

    data object OnboardingRequired : RecalcResult

    data object Network : RecalcResult

    data object Failure : RecalcResult
}
