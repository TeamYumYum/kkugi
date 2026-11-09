package com.nyamnyam.feature.coaching.ui.targetcalorie

import com.nyamnyam.feature.coaching.data.model.TargetCalorie

/** 계획을 서버에서 읽은 상태. */
enum class TargetCalorieStatus {
    LOADING,

    /** 처음 읽지 못했다. 안내와 다시 시도 버튼을 둔다 */
    LOAD_FAILED,
    LOADED,
}

/** 화면을 떠나야 하는 이유. 화면 회전에도 남도록 상태로 든다(체중 기록과 같다). */
enum class TargetCalorieExit {
    LOGIN,
    ONBOARDING,
}

/** 직접 수정 입력 아래에 보이는 안내. */
enum class TargetInputError {
    EMPTY,

    /** 범위 밖. 보내기 전에 막았거나 서버가 거절했다 */
    OUT_OF_RANGE,
}

/**
 * 목표 칼로리 화면의 불변 상태.
 *
 * @property target 지금 계획. 읽기 전에는 null
 * @property input 직접 수정 입력(숫자만). 화면 회전에도 남는다
 * @property appliesFromTomorrow 이번에 직접 정한 값이라 오늘이 아니라 내일부터 적용된다. 큰 숫자 아래에 안내한다(리뷰 U12)
 */
data class TargetCalorieUiState(
    val status: TargetCalorieStatus = TargetCalorieStatus.LOADING,
    val target: TargetCalorie? = null,
    val input: String = "",
    val inputError: TargetInputError? = null,
    val isSaving: Boolean = false,
    val isRecalculating: Boolean = false,
    val exit: TargetCalorieExit? = null,
    val appliesFromTomorrow: Boolean = false,
) {
    private val busy: Boolean get() = isSaving || isRecalculating || exit != null

    /** 범위가 없으면(옛 서버) 직접 고칠 수 없다 */
    val canEdit: Boolean get() = target?.range != null

    /**
     * 빈 입력에서도 누를 수 있다. 누르면 "숫자를 입력해 주세요"를 보인다. 지금 목표와 같은 값은 저장하지 않는다. 미리 채운 값을 그대로 저장하면
     * 자동 목표가 직접 정한 목표로 바뀌어 주간 재조정이 멈추기 때문이다(리뷰 U1)
     */
    val canSave: Boolean get() = canEdit && !busy && input != target?.targetKcal?.toString()

    val canRecalculate: Boolean get() = target != null && !busy
}

/** 화면이 한 번만 처리하는 일. [TargetCalorieViewModel.events]로 나간다. */
sealed interface TargetCalorieEvent {
    /** 직접 수정을 저장했다. 새 값은 내일부터 적용된다 */
    data class Saved(
        val targetKcal: Int,
    ) : TargetCalorieEvent

    data object Recalculated : TargetCalorieEvent

    data object RecalcUnavailable : TargetCalorieEvent

    /** 다시 계산하는 사이 계획이 바뀌었다. 계획을 다시 읽었다 */
    data object RecalcConflict : TargetCalorieEvent

    /** 다시 계산은 됐지만 새 계획을 다시 읽지 못했다 */
    data object RecalculatedReloadFailed : TargetCalorieEvent

    /** 재계산 안내를 닫았다. 목표는 그대로다 */
    data object RecalcDismissed : TargetCalorieEvent

    /** 그 밖의 이유로 다시 계산하지 못했다 */
    data object RecalcFailed : TargetCalorieEvent

    data object NetworkFailed : TargetCalorieEvent

    data object Failed : TargetCalorieEvent
}
