package com.nyamnyam.feature.workout.data.model

/**
 * 운동 목록에 보이는 운동 하나(REQ-WORKOUT-04). 기록 방식과 중량 의미는 종목 추가 때 세션이 보관한다(D24~D26).
 * enum 이름은 계약(`ExerciseResponse`)의 값과 같다.
 *
 * @property startImageUrl 시작 자세 그림의 S3 공개 URL. 그림이 없거나 사본이 아직 그림을 받기 전이면 null이다
 */
data class Exercise(
    val id: Long,
    val nameKo: String,
    val nameEn: String,
    val bodyPart: BodyPart,
    val equipment: Equipment,
    val recordType: RecordType,
    val weightType: WeightType,
    val startImageUrl: String? = null,
)

enum class BodyPart { LOWER_BODY, BACK, CHEST, SHOULDER, ARM, CORE, CARDIO }

enum class Equipment { BARBELL, DUMBBELL, CABLE, MACHINE, SMITH_MACHINE, PLATE, BODYWEIGHT }

/** 무게·횟수, 횟수만, 시간만 */
enum class RecordType { WEIGHT_REPS, REPS, DURATION }

/** 일반, 맨몸 추가(체중 미합산), 보조(양수), 중량 없음 */
enum class WeightType { EXTERNAL, ADDITIONAL, ASSISTANCE, NONE }
