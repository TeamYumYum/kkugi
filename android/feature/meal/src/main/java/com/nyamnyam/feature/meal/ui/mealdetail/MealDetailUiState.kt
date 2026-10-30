package com.nyamnyam.feature.meal.ui.mealdetail

import com.nyamnyam.feature.meal.data.model.MealDetail
import java.time.LocalDate

/**
 * [MealDetailScreen]이 그리는 불변 상태(플랜 S15P31E101-255).
 *
 * @property today 한국 시간 오늘. 식사가 오늘 것인지로 수정·삭제를 허용한다(D7, REQ-MEAL-09)
 * @property detail 받은 상세. 아직 받지 못했거나, 처음 불러오기에 실패했거나, 없어진 기록이면 null이다
 * @property isLoading 불러오는 중. [detail]이 있으면 뒤에서 다시 불러오는 중이다
 * @property failure 보여 줄 값 없이 불러오기에 실패한 이유
 * @property gone 서버가 없는 식사라고 답했다(지웠거나 다른 회원의 식사). 다시 시도하지 않고 돌아가기만 둔다(D5)
 * @property offline 마지막 요청이 연결 실패였다. 연결을 확인할 때까지 수정·삭제를 막는다
 * @property photo 사진 바이트 상태. 바이트는 메모리에만 둔다(ADR-0023)
 */
data class MealDetailUiState(
    val today: LocalDate,
    val detail: MealDetail? = null,
    val isLoading: Boolean = false,
    val failure: MealDetailFailure? = null,
    val gone: Boolean = false,
    val offline: Boolean = false,
    val photo: MealPhotoState = MealPhotoState.None,
) {
    /** 식사한 한국 날짜가 오늘인지. 지난 날짜의 식사는 볼 수만 있다 */
    val isTodayMeal: Boolean get() = detail?.eatenAt?.toLocalDate() == today

    /** 수정·삭제를 누를 수 있는지. 오늘 식사이고, 다시 불러오는 중이 아니며, 연결이 끊기지 않았을 때다(D7) */
    val canChange: Boolean get() = detail != null && isTodayMeal && !isLoading && !offline
}

/** 사진 바이트를 받는 상태. 사진 없는 식사는 [None]이다 */
sealed interface MealPhotoState {
    data object None : MealPhotoState

    /** 사진은 있지만 주소가 없는 옛 사진(S3로 옮기기 전, `photoUrl` null)이다. 요청하지 않고 안내만 보인다(S15P31E101-388 D4) */
    data object Preparing : MealPhotoState

    data object Loading : MealPhotoState

    data object Failed : MealPhotoState

    /** 받은 사진. 바이트 배열은 내용 비교가 비싸 데이터 클래스로 두지 않는다 */
    class Loaded(
        val recognitionId: Long,
        val bytes: ByteArray,
    ) : MealPhotoState
}

/** 불러오기 실패 이유. 연결 실패(`ApiException.NETWORK`)만 따로 안내한다 */
enum class MealDetailFailure { NETWORK, OTHER }

/** 화면이 한 번만 처리하는 일. [MealDetailViewModel.events]로 나간다 */
sealed interface MealDetailEvent {
    /** 보이는 상세를 다시 부르다 실패했다. 상세는 그대로 두고 스낵바와 다시 시도로 알린다 */
    data class RefreshFailed(
        val reason: MealDetailFailure,
    ) : MealDetailEvent
}
