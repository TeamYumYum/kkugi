package com.nyamnyam.feature.workout.ui.routinerecommend

import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.HealthGoal
import com.nyamnyam.feature.workout.data.model.RecommendedExercise
import com.nyamnyam.feature.workout.data.model.WorkoutStyle
import java.time.LocalDate

/**
 * 루틴 추천 화면 상태(REQ-WORKOUT-32). 전신과 분할 추천을 함께 받아 두 묶음으로 나란히 보인다.
 * 회원은 가져올 루틴만 고른다. 처음에는 아무것도 고르지 않은 상태다.
 *
 * @property routines 두 묶음의 루틴을 한 목록에 둔다. 각 루틴의 [RoutineChoiceUi.style]로 묶음을 나눈다.
 *   같은 키의 루틴은 먼저 받은 묶음에만 둔다. 저장 요청에 같은 키가 두 번 들어가면 서버가 거절하기 때문이다
 * @property sections 묶음별 불러오기 상태. 회원의 주 횟수에 맞는 묶음([recommendedStyle])이 앞이다
 * @property exerciseSheet 종목 칩을 눌러 연 바꾸기·빼기 시트(시안 W44). null이면 닫혀 있다
 * @property swapRequest 운동 검색 화면으로 가라는 한 번짜리 이벤트. Route가 이동한 뒤 소비한다
 * @property result 화면을 닫으라는 한 번짜리 이벤트. [openRoutineList]면 내 루틴 목록을 연다(저장됐는지 모를 때의 "내 루틴 보기")
 * @property savedCount 서버가 저장을 확인한 루틴 수. [result]와 함께 연 화면에 넘겨 "루틴 N개를 가져왔어요" 알림에 쓴다
 * @property aiCard 위의 AI 추천 줄(시안 W43·W49). 못 읽어도 규칙 추천은 그대로 쓴다
 * @property isShuffling "다른 종목 보기"로 운동 목록을 읽어 종목을 다시 고르는 중(S15P31E101-738)
 * @property shuffleNotice "다른 종목 보기" 결과를 알리는 한 번짜리 알림. 화면이 띄운 뒤 소비한다
 */
data class RoutineRecommendUiState(
    val timesPerWeek: Int,
    val healthGoal: HealthGoal? = null,
    val routines: List<RoutineChoiceUi> = emptyList(),
    val sections: List<RecommendSection> = sectionsFor(timesPerWeek),
    val isSaving: Boolean = false,
    val notice: RecommendNotice? = null,
    val exerciseSheet: ExerciseSheetTarget? = null,
    val swapRequest: SwapRequest? = null,
    val result: RoutineRecommendResult? = null,
    val savedCount: Int = 0,
    val openRoutineList: Boolean = false,
    val aiCard: AiCardState = AiCardState.Loading,
    val isShuffling: Boolean = false,
    val shuffleNotice: ShuffleNotice? = null,
) {
    val recommendedStyle: WorkoutStyle get() = recommendedStyleFor(timesPerWeek)

    /** 처음 불러오는 중. 묶음 하나만 다시 받는 중이면 화면 전체를 막지 않는다 */
    val isLoading: Boolean get() = routines.isEmpty() && sections.any { it.status == SectionStatus.LOADING }

    /** 두 묶음 모두 쓸 루틴이 없다. 하나라도 실패했으면 FAILED, 아니면 EMPTY다 */
    val loadError: RecommendLoadError?
        get() =
            when {
                routines.isNotEmpty() || sections.any { it.status == SectionStatus.LOADING } -> null
                sections.any { it.status == SectionStatus.FAILED } -> RecommendLoadError.FAILED
                else -> RecommendLoadError.EMPTY
            }

    val selectedCount: Int get() = routines.count { it.isSelected }
    val canSave: Boolean get() = !isSaving && !isShuffling && loadError == null && selectedCount > 0

    /** 저장 중, 처음 불러오는 중, 바꾸는 중이거나 보일 루틴이 없으면 "다른 종목 보기"를 막는다 */
    val canShuffle: Boolean get() = !isSaving && !isShuffling && !isLoading && routines.isNotEmpty()
}

/** SHUFFLED 같은 부위의 다른 종목으로 바꿈, NO_ALTERNATIVE 바꿀 종목이 하나도 없음, CATALOG_FAILED 종목 목록을 읽지 못함 */
enum class ShuffleNotice { SHUFFLED, NO_ALTERNATIVE, CATALOG_FAILED }

/** 전신 또는 분할 묶음 하나의 불러오기 상태 */
data class RecommendSection(
    val style: WorkoutStyle,
    val status: SectionStatus = SectionStatus.LOADING,
)

enum class SectionStatus { LOADING, LOADED, FAILED }

/** 주 4회부터 분할을 추천한다(REQ-WORKOUT-32, D53). 서버 기본값과 같다 */
internal fun recommendedStyleFor(timesPerWeek: Int): WorkoutStyle =
    if (timesPerWeek >= SPLIT_FROM) WorkoutStyle.SPLIT else WorkoutStyle.FULL_BODY

/** 추천 묶음을 앞에 둔다 */
internal fun sectionsFor(timesPerWeek: Int): List<RecommendSection> {
    val first = recommendedStyleFor(timesPerWeek)
    return (listOf(first) + WorkoutStyle.entries.filter { it != first }).map { RecommendSection(it) }
}

private const val SPLIT_FROM = 4

/**
 * @property style 이 루틴이 속한 묶음. AI 추천 결과는 묶음이 없어 null이다
 * @property selected 회원의 선택. 처음에는 고르지 않은 상태다. 종목이 하나도 남지 않으면 [isSelected]는 거짓이고 고를 수 없다
 * @property nameTaken 내 루틴에 같은 이름이 이미 있다. 그래도 새로 저장한다(플랜 결정 12)
 */
data class RoutineChoiceUi(
    val key: String,
    val name: String,
    val timesPerWeek: Int,
    val exercises: List<ExerciseChoiceUi>,
    val selected: Boolean = false,
    val nameTaken: Boolean = false,
    val style: WorkoutStyle? = null,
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
