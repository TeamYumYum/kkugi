package com.nyamnyam.feature.workout.data.model

import java.math.BigDecimal
import java.math.RoundingMode

/** 완료 세트의 실제 무게와 횟수를 합산한 뒤 한 번만 반올림한다. 서버의 totalVolumeKg와 같은 셈법이다. */
internal fun totalVolumeKg(exercises: List<SessionExercise>): Long {
    var total = BigDecimal.ZERO
    for (exercise in exercises) {
        for (set in exercise.sets) {
            if (set.status != SetStatus.COMPLETED) continue
            val weight = set.actual?.weightKg ?: continue
            val reps = set.actual.reps ?: continue
            total = total.add(weight.multiply(BigDecimal.valueOf(reps.toLong())))
        }
    }
    return total.setScale(0, RoundingMode.HALF_UP).longValueExact()
}
