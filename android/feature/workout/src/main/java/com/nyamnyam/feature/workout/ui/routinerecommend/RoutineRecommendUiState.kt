package com.nyamnyam.feature.workout.ui.routinerecommend

import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.HealthGoal
import com.nyamnyam.feature.workout.data.model.RecommendedExercise
import com.nyamnyam.feature.workout.data.model.WorkoutStyle
import java.time.LocalDate

/**
 * 루틴 추천 화면 상태(REQ-WORKOUT-32).
 *
 * @property requestedStyle 회원이 고른 방식. [appliedStyle]이 다르면 서버가 바꾼 것이라 안내한다(플랜 결정 3)
 * @property expandedIndex 펼친 루틴. 하나만 펼친다. -1이면 모두 접혀 있다(플랜 결정 4)
 * @property swapRequest 운동 검색 화면으로 가라는 한 번짜리 이벤트. Route가 이동한 뒤 소비한다
 * @property result 화면을 닫으라는 한 번짜리 이벤트
 * @property aiCard 안내 문구 아래의 AI 추천 카드(S15P31E101-575 결정 6). 못 읽어도 규칙 추천은 그대로 쓴다
 */
data class RoutineRecommendUiState(
    val timesPerWeek: Int,
    val requestedStyle: WorkoutStyle,
    val appliedStyle: WorkoutStyle? = null,
    val healthGoal: HealthGoal? = null,
    val routines: List<RoutineChoiceUi> = emptyList(),
    val expandedIndex: Int = 0,
    val isLoading: Boolean = true,
    val loadError: RecommendLoadError? = null,
    val isSaving: Boolean = false,
    val notice: RecommendNotice? = null,
    val swapRequest: SwapRequest? = null,
    val result: RoutineRecommendResult? = null,
    val aiCard: AiCardState = AiCardState.Loading,
) {
    val shownStyle: WorkoutStyle get() = appliedStyle ?: requestedStyle
    val styleChangedByServer: Boolean get() = appliedStyle != null && appliedStyle != requestedStyle
    val selectedCount: Int get() = routines.count { it.isSelected }
    val canSave: Boolean get() = !isLoading && !isSaving && loadError == null && selectedCount > 0
}

/**
 * @property selected 회원의 선택. 종목이 하나도 남지 않으면 [isSelected]는 거짓이고 고를 수 없다
 * @property nameTaken 내 루틴에 같은 이름이 이미 있다. 그래도 새로 저장한다(플랜 결정 12)
 */
data class RoutineChoiceUi(
    val key: String,
    val name: String,
    val timesPerWeek: Int,
    val exercises: List<ExerciseChoiceUi>,
    val selected: Boolean = true,
    val nameTaken: Boolean = false,
) {
    val remaining: List<ExerciseChoiceUi> get() = exercises.filterNot { it.removed }
    val canSelect: Boolean get() = remaining.isNotEmpty()
    val isSelected: Boolean get() = selected && canSelect
    val changedCount: Int get() = exercises.count { it.removed || it.changed }
}

/** 자리 하나. [original]은 추천한 운동이고 [exerciseId]·[nameKo]·[bodyPart]는 지금 운동이다 */
data class ExerciseChoiceUi(
    val original: RecommendedExercise,
    val exerciseId: Long = original.exerciseId,
    val nameKo: String = original.nameKo,
    val bodyPart: BodyPart = original.bodyPart,
    val removed: Boolean = false,
) {
    val slot: Int get() = original.slot
    val isCardioSlot: Boolean get() = original.bodyPart == BodyPart.CARDIO
    val changed: Boolean get() = exerciseId != original.exerciseId
}

/** FAILED 불러오지 못함, EMPTY 쓸 수 있는 루틴이 없음. 둘 다 다시 시도와 직접 만들기를 보인다(Q-WORKOUT-33) */
enum class RecommendLoadError { FAILED, EMPTY }

/**
 * RELOADED 꺼진 운동 등으로 저장이 거절돼 추천을 다시 받음, SAVE_UNKNOWN 연결이 끊겨 저장됐는지 모름(내 루틴 보기를 둔다),
 * SAVE_FAILED 그 밖의 저장 실패
 */
enum class RecommendNotice { RELOADED, SAVE_UNKNOWN, SAVE_FAILED }

data class SwapRequest(
    val bodyPart: BodyPart,
    val lockBodyPart: Boolean,
)

/** AI 카드. [Available]이면 남은 횟수, [Exhausted]면 막고 다시 받을 수 있는 날을 보인다. [Failed]면 카드만 다시 시도로 바뀐다 */
sealed interface AiCardState {
    data object Loading : AiCardState

    data class Available(
        val remainingCount: Int,
    ) : AiCardState

    data class Exhausted(
        val resetsOn: LocalDate,
    ) : AiCardState

    data object Failed : AiCardState
}
