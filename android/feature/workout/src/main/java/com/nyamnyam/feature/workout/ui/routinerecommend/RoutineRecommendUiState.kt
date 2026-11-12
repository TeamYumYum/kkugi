package com.nyamnyam.feature.workout.ui.routinerecommend

import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.HealthGoal
import com.nyamnyam.feature.workout.data.model.RecommendedExercise
import com.nyamnyam.feature.workout.data.model.Routine
import com.nyamnyam.feature.workout.data.model.WorkoutStyle
import java.time.LocalDate

/**
 * 루틴 추천 화면 상태(REQ-WORKOUT-32).
 *
 * @property requestedStyle 회원이 고른 방식. [appliedStyle]이 다르면 서버가 바꾼 것이라 안내한다(플랜 결정 3)
 * @property exerciseSheet 종목 칩을 눌러 연 바꾸기·빼기 시트(시안 W44). null이면 닫혀 있다
 * @property swapRequest 운동 검색 화면으로 가라는 한 번짜리 이벤트. Route가 이동한 뒤 소비한다
 * @property saved 저장한 루틴(시안 W46). null이 아니면 저장 뒤 화면을 보인다
 * @property result 화면을 닫으라는 한 번짜리 이벤트. [openRoutineList]면 내 루틴 목록을 연다("내 루틴 보기")
 * @property aiCard 묶음 위의 AI 추천 줄(시안 W43·W49). 못 읽어도 규칙 추천은 그대로 쓴다
 */
data class RoutineRecommendUiState(
    val timesPerWeek: Int,
    val requestedStyle: WorkoutStyle,
    val appliedStyle: WorkoutStyle? = null,
    val healthGoal: HealthGoal? = null,
    val routines: List<RoutineChoiceUi> = emptyList(),
    val isLoading: Boolean = true,
    val loadError: RecommendLoadError? = null,
    val isSaving: Boolean = false,
    val notice: RecommendNotice? = null,
    val exerciseSheet: ExerciseSheetTarget? = null,
    val swapRequest: SwapRequest? = null,
    val saved: List<SavedRoutineUi>? = null,
    val result: RoutineRecommendResult? = null,
    val openRoutineList: Boolean = false,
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

/** 시트를 연 종목. 루틴 순번과 루틴 안의 종목 순번이다 */
data class ExerciseSheetTarget(
    val routineIndex: Int,
    val exerciseIndex: Int,
)

/**
 * 저장한 루틴 한 줄(시안 W46). "세부 설정"은 [id]로 루틴 편집을 연다.
 *
 * @property zeroWeight 무게를 쓰는 세트의 목표 무게가 모두 0kg이다. 서버 응답으로 확인했을 때만 "무게 0kg"을 적는다
 */
data class SavedRoutineUi(
    val id: Long,
    val name: String,
    val exerciseCount: Int,
    val zeroWeight: Boolean,
)

/** 서버가 만든 루틴을 저장 뒤 화면의 한 줄로 바꾼다. 무게 목표가 하나도 없으면(유산소만) 무게를 적지 않는다 */
internal fun Routine.toSavedUi(): SavedRoutineUi {
    val weights = exercises.flatMap { it.targets }.mapNotNull { it.weightKg }
    return SavedRoutineUi(
        id = id,
        name = name,
        exerciseCount = exercises.size,
        zeroWeight = weights.isNotEmpty() && weights.all { it.signum() == 0 },
    )
}

data class SwapRequest(
    val bodyPart: BodyPart,
    val lockBodyPart: Boolean,
    val routineName: String? = null,
    val currentExerciseId: Long? = null,
    val currentExerciseName: String? = null,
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
