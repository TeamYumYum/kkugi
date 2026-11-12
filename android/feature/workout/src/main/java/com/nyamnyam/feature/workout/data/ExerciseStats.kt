package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.network.generated.model.PersonalRecordResponse
import com.nyamnyam.feature.workout.data.model.ExerciseHistory
import com.nyamnyam.feature.workout.data.model.PerformedRecord
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.SessionExercise
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.WeightType
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId

// 운동별 기록(화면 설계 2 W53-W57, REQ-WORKOUT-29·31)의 계산. 서버 집계 API가 없어 끝낸 기록 상세로 폰이 센다.
// 끝낸 세트(COMPLETED)만 센다. 볼륨은 완료 화면·상세와 같은 셈법(무게 × 횟수의 합)이다

private val STATS_ZONE: ZoneId = ZoneId.of("Asia/Seoul")

/**
 * 고를 수 있는 운동 하나(W53). 끝낸 세트가 있는 운동만 가장 최근에 한 순서로 둔다.
 *
 * @property recordType 가장 최근 기록의 기록 방식(D24)
 * @property weightType 가장 최근 기록의 무게 의미(D25·D26). PR을 보일지와 무게를 어떻게 적을지 정한다
 * @property lastDate 가장 최근에 한 날(종료 시각의 한국 날짜)
 */
data class ExercisePick(
    val exerciseId: Long,
    val name: String,
    val recordType: RecordType,
    val weightType: WeightType,
    val lastDate: LocalDate,
)

/**
 * 한 운동을 한 날 하나(W54-W57). 같은 날 두 번 했으면 합친다.
 *
 * @property maxWeightKg 그날 끝낸 세트 중 가장 무거운 무게. 무게가 없는 운동이면 null
 * @property volumeKg 그날 끝낸 세트의 무게 × 횟수 합. 무게가 없는 운동이면 0
 * @property setValues 세트마다 횟수(횟수 기록) 또는 초(시간 기록). 끝낸 세트만 순서대로다
 * @property clientId 그날 첫 기록의 세션 ID. 줄을 누르면 그 기록 상세로 간다
 */
data class ExerciseDay(
    val date: LocalDate,
    val maxWeightKg: BigDecimal?,
    val volumeKg: BigDecimal,
    val setValues: List<Int>,
    val clientId: String,
    val serverId: Long?,
)

/** 끝낸 세트가 있는 운동을 가장 최근에 한 순서로 */
fun ExerciseHistory.exercisePicks(): List<ExercisePick> {
    val picks = linkedMapOf<Long, ExercisePick>()
    records.sortedByDescending { it.endedAt }.forEach { record ->
        record.exercises.forEach { exercise ->
            if (exercise.exerciseId !in picks && exercise.sets.any { it.status == SetStatus.COMPLETED }) {
                picks[exercise.exerciseId] =
                    ExercisePick(
                        exerciseId = exercise.exerciseId,
                        name = exercise.exerciseName,
                        recordType = exercise.recordType,
                        weightType = exercise.weightType,
                        lastDate = record.endedAt.atZone(STATS_ZONE).toLocalDate(),
                    )
            }
        }
    }
    return picks.values.toList()
}

/** [exerciseId]를 한 날들. 오래된 날부터다 */
fun ExerciseHistory.exerciseDays(exerciseId: Long): List<ExerciseDay> =
    records
        .mapNotNull { record -> record.dayOf(exerciseId) }
        .groupBy { it.date }
        .map { (date, days) ->
            // 기록은 종료 시각 내림차순이라 그날 기록도 늦은 것부터다
            ExerciseDay(
                date = date,
                maxWeightKg = days.mapNotNull { it.maxWeightKg }.maxOrNull(),
                volumeKg = days.fold(BigDecimal.ZERO) { sum, day -> sum + day.volumeKg },
                setValues = days.reversed().flatMap { it.setValues },
                clientId = days.last().clientId,
                serverId = days.last().serverId,
            )
        }.sortedBy { it.date }

private fun PerformedRecord.dayOf(exerciseId: Long): ExerciseDay? {
    val sets =
        exercises
            .filter { it.exerciseId == exerciseId }
            .flatMap { exercise -> exercise.sets.sortedBy { it.setNo }.map { exercise.recordType to it } }
            .filter { (_, set) -> set.status == SetStatus.COMPLETED && set.actual != null }
    if (sets.isEmpty()) return null
    var volume = BigDecimal.ZERO
    var max: BigDecimal? = null
    val values = mutableListOf<Int>()
    sets.forEach { (type, set) ->
        val actual = set.actual ?: return@forEach
        when (type) {
            RecordType.WEIGHT_REPS -> {
                val weight = actual.weightKg
                val reps = actual.reps
                if (weight != null) max = max?.max(weight) ?: weight
                if (weight != null && reps != null) volume += weight.multiply(BigDecimal.valueOf(reps.toLong()))
                reps?.let { values += it }
            }
            RecordType.REPS -> actual.reps?.let { values += it }
            RecordType.DURATION -> actual.durationSeconds?.let { values += it }
        }
    }
    return ExerciseDay(endedAt.atZone(STATS_ZONE).toLocalDate(), max, volume, values, clientId, serverId)
}

/** 서버 세션 ID로 기록의 세션 ID를 찾는다. 이 묶음에 없으면 null */
fun ExerciseHistory.clientIdOf(serverId: Long): String? = records.firstOrNull { it.serverId == serverId }?.clientId

/** 이 운동을 가장 최근에 한 기록. PR 줄에 "새 기록"을 붙일 때 쓴다(W56) */
fun ExerciseHistory.latestRecordOf(exerciseId: Long): PerformedRecord? =
    records
        .sortedByDescending { it.endedAt }
        .firstOrNull { record ->
            record.exercises.any {
                it.exerciseId == exerciseId &&
                    it.sets.any { set -> set.status == SetStatus.COMPLETED }
            }
        }

/** 추정 최대 1회(Epley: 무게 × (1 + 횟수 / 30)). 현재 PR 중 가장 큰 값을 0.1kg 단위로 반올림한다(W56 참고 값) */
fun estimatedOneRepMax(records: List<PersonalRecordResponse>): OneRepMax? =
    records
        .map { record ->
            val value =
                record.weightKg
                    .multiply(BigDecimal.valueOf(EPLEY_DIVISOR + record.reps))
                    .divide(BigDecimal.valueOf(EPLEY_DIVISOR), 1, RoundingMode.HALF_UP)
            OneRepMax(value, record)
        }.maxByOrNull { it.weightKg }

/** 추정 최대 1회와 그 값을 계산한 현재 PR */
data class OneRepMax(
    val weightKg: BigDecimal,
    val from: PersonalRecordResponse,
)

/**
 * 무게가 0kg보다 큰 현재 PR만 남긴다. 일반 무게 운동의 0kg PR(무게 없이 적은 세트)은 무게 기록으로 의미가 없어
 * W53 대표 PR과 W56 현재 PR 목록, 추정 최대 1회에서 뺀다. 무게 의미별 규칙은 [shownFor]다
 */
fun List<PersonalRecordResponse>.withWeight(): List<PersonalRecordResponse> = filter { it.weightKg.signum() > 0 }

/**
 * 무게 의미(D25·D26)에 맞춰 보일 현재 PR. 서버 판정(PersonalRecordJudge)은 무게 의미와 관계없이 "무거울수록 좋다"로 센다.
 * - 일반 무게: 0kg PR은 무게 기록으로 의미가 없어 뺀다([withWeight])
 * - 맨몸 추가: 0kg은 더한 무게 없이 맨몸으로 한 기록이라(D25) 그대로 둔다
 * - 보조 무게: 보조가 클수록 쉬운데(D26) 서버는 가장 큰 보조를 PR로 삼아 거꾸로 센다. 차감 기준(Q-WORKOUT-25)이 정해질 때까지 비운다
 */
fun List<PersonalRecordResponse>.shownFor(weightType: WeightType): List<PersonalRecordResponse> =
    when (weightType) {
        WeightType.ADDITIONAL -> this
        WeightType.ASSISTANCE -> emptyList()
        WeightType.EXTERNAL, WeightType.NONE -> withWeight()
    }

/** 이 무게 의미의 운동에 현재 PR을 보이는가. 보조 무게 운동은 PR API도 부르지 않는다([shownFor]) */
val WeightType.showsPr: Boolean get() = this != WeightType.ASSISTANCE

/** 추정 최대 1회는 든 무게 전체로 계산한다. 맨몸 추가는 체중을 몰라(D25) 보이지 않는다 */
val WeightType.showsOneRepMax: Boolean get() = this == WeightType.EXTERNAL || this == WeightType.NONE

/**
 * 이 기록에서 새 PR을 세운 종목 중 보조 무게 종목을 뺀다. 서버는 보조가 더 큰(더 쉬운) 세트를 새 PR로 판정하므로
 * 성취("새 기록")로 보이지 않는다(D26, Q-WORKOUT-25). [exercises]는 그 기록의 종목이다
 */
fun Set<Long>.withoutAssistance(exercises: List<SessionExercise>): Set<Long> {
    val assisted = exercises.filter { it.weightType == WeightType.ASSISTANCE }.mapTo(mutableSetOf()) { it.exerciseId }
    return if (assisted.isEmpty()) this else this - assisted
}

/** 가장 최근에 세운 현재 PR(W53 줄 오른쪽 "대표 PR") */
fun List<PersonalRecordResponse>.latest(): PersonalRecordResponse? = maxByOrNull { OffsetDateTime.parse(it.achievedAt) }

private const val EPLEY_DIVISOR = 30L
