package com.nyamnyam.feature.workout.data.model

/** 운동 방식(REQ-WORKOUT-32). enum 이름은 계약 값과 같다 */
enum class WorkoutStyle { FULL_BODY, SPLIT }

/** 회원 프로필의 건강 목표. 서버가 적용한 값이다 */
enum class HealthGoal { LOSE, MAINTAIN, GAIN }

/**
 * 추천 묶음(계약 `RoutineRecommendationResponse`). 세트·횟수·휴식은 없다. 저장할 때 서버가 정한다.
 *
 * @property style 서버가 실제로 적용한 방식. 분할 1·2회는 전신으로 바뀐다(D53)
 */
data class RoutineRecommendation(
    val style: WorkoutStyle,
    val healthGoal: HealthGoal,
    val routines: List<RecommendedRoutine>,
)

/** @property key 저장 요청에 그대로 보낸다. 값이 늘 수 있어 문자열로 둔다 */
data class RecommendedRoutine(
    val key: String,
    val name: String,
    val timesPerWeek: Int,
    val exercises: List<RecommendedExercise>,
)

/** @property slot 루틴 안의 자리 번호. 꺼진 운동의 자리는 빠지므로 연속하지 않을 수 있다 */
data class RecommendedExercise(
    val slot: Int,
    val exerciseId: Long,
    val nameKo: String,
    val bodyPart: BodyPart,
)

/** 저장할 루틴 하나. [exercises]는 남긴 자리와 그 자리의 운동이며 자리 순서다 */
data class RecommendedRoutineChoice(
    val key: String,
    val exercises: List<SlotChoice>,
)

data class SlotChoice(
    val slot: Int,
    val exerciseId: Long,
)
