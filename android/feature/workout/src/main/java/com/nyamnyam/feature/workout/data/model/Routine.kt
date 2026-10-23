package com.nyamnyam.feature.workout.data.model

import java.math.BigDecimal

/**
 * 폰 사본의 루틴 하나(REQ-WORKOUT-02·09, D07). 서버가 만든 식별자와 보존된 기록 기준을 그대로 담는다.
 * 종목 텍스트는 없다. [RoutineExercise.exerciseId]로 카탈로그 사본([Exercise])과 결합하고, 없으면 제공 중단 종목이다(D33).
 */
data class Routine(
    val id: Long,
    val name: String,
    val exercises: List<RoutineExercise>,
)

/**
 * 루틴 안의 종목 항목. [recordType]·[weightType]은 선택 당시 루틴에 보존한 값이며 최신 카탈로그로 덮어쓰지 않는다(D24~D26).
 *
 * @property routineExerciseId 편집 때 유지하면 같은 항목이다. 전체 교체(PUT)에서 이 값으로 기존 항목을 가리킨다
 */
data class RoutineExercise(
    val routineExerciseId: Long,
    val exerciseId: Long,
    val sortOrder: Int,
    val restSeconds: Int,
    val recordType: RecordType,
    val weightType: WeightType,
    val targets: List<SetTarget>,
)

/** 세트 하나의 목표. 기록 방식에 필요한 값만 있고 나머지는 null이다(D27) */
data class SetTarget(
    val setNo: Int,
    val weightKg: BigDecimal?,
    val reps: Int?,
    val durationSeconds: Int?,
)
