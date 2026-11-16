package com.nyamnyam.feature.workout.data.model

import java.math.BigDecimal
import java.time.Duration
import java.time.Instant

// 진행 중 세션의 규칙(REQ-WORKOUT-09·12·14·15·20, D02·D16·D36-D39·D50). 모두 새 세션을 돌려주는 순수 함수이며 저장은 호출하는 쪽이 한다.
// 진행 위치·휴식·세트는 종료 당시 구성(`performedExercises`)을 기준으로 한다. 시작 구성은 바꾸지 않는다.

/** 휴식 연장 폭과 남은 휴식 상한(D27·D37). 연장은 +30초 하나다(시안 W6′-1) */
private val REST_STEP: Duration = Duration.ofSeconds(30)
private val REST_MAX: Duration = Duration.ofSeconds(3600)

fun WorkoutSession.exerciseAt(order: Int): SessionExercise? = performedExercises.find { it.sortOrder == order }

fun WorkoutSession.setAt(position: SessionPosition): SessionSet? {
    val exercise = exerciseAt(position.exerciseOrder) ?: return null
    return exercise.sets.find { it.setNo == position.setNo }
}

/** 건너뛰지 않은 종목의 미완료 세트 위치. 구성 순서다 */
fun WorkoutSession.pendingPositions(): List<SessionPosition> =
    performedExercises
        .filter { !it.skipped }
        .flatMap { exercise ->
            exercise.sets.filter { it.status == SetStatus.PENDING }.map { SessionPosition(exercise.sortOrder, it.setNo) }
        }

/** 완료한 세트 수와 전체 세트 수(건너뛴 세트 제외) */
fun WorkoutSession.completedCount(): Int = performedExercises.sumOf { exercise -> exercise.sets.count { it.status == SetStatus.COMPLETED } }

fun WorkoutSession.plannedCount(): Int = performedExercises.sumOf { exercise -> exercise.sets.count { it.status != SetStatus.SKIPPED } }

/**
 * [position]의 미완료 세트를 [actual]로 완료한다. 미완료 세트가 아니면 null이라 같은 세트의 연타가 다음 세트를 완료하지 않는다.
 * 실제값은 기록 방식에 맞는 값만 남긴다. 다음 미완료 세트로 위치를 옮기고, 남은 미완료 세트가 있으면 그 종목의 휴식을 시작한다(D37).
 * 남은 세트가 없거나(D38) 휴식이 0초면 휴식을 두지 않는다. 진행 중이던 다른 휴식은 바뀐다.
 */
fun WorkoutSession.completeSet(
    position: SessionPosition,
    actual: SetValues,
    at: Instant,
): WorkoutSession? {
    val exercise = exerciseAt(position.exerciseOrder) ?: return null
    if (setAt(position)?.status != SetStatus.PENDING) return null
    val values = actual.onlyFor(exercise.recordType)
    val completed =
        updateSet(position) { it.copy(actual = values, status = SetStatus.COMPLETED, completedAt = at) }
    val pending = completed.pendingPositions()
    val next = pending.firstOrNull { it.isAfter(position, performedExercises) } ?: pending.firstOrNull()
    val rest =
        if (next != null && exercise.restSeconds > 0) {
            SessionRest(at.plusSeconds(exercise.restSeconds.toLong()), position.exerciseOrder, position.setNo)
        } else {
            null
        }
    return completed.copy(position = next ?: position, rest = rest)
}

/**
 * [position]의 완료 세트를 미완료로 되돌리고 그 세트로 위치를 옮긴다(D16). 그 세트가 시작한 휴식이면 함께 지운다(D39).
 * 건너뛴 종목의 세트는 [SetStatus.SKIPPED]로 되돌리고 위치는 그대로 둔다. 서버가 건너뛴 종목의 미완료 세트를 받지 않기 때문이다(S15P31E101-99).
 * 완료 세트가 아니면 null이다.
 */
fun WorkoutSession.uncompleteSet(position: SessionPosition): WorkoutSession? {
    if (setAt(position)?.status != SetStatus.COMPLETED) return null
    val skipped = exerciseAt(position.exerciseOrder)?.skipped == true
    val startedRest = rest?.let { it.exerciseOrder == position.exerciseOrder && it.setNo == position.setNo } == true
    val status = if (skipped) SetStatus.SKIPPED else SetStatus.PENDING
    return updateSet(position) { it.copy(actual = null, status = status, completedAt = null) }
        .copy(position = if (skipped) this.position else position, rest = if (startedRest) null else rest)
}

/**
 * [position]의 완료 세트 실제값을 [actual]로 고친다(D36). 고친 값은 그 세트에만 적용하고 다음 세트의 목표는 그대로다.
 * 실제값은 기록 방식에 맞는 값만 남기고 완료 시각과 휴식은 바꾸지 않는다. 완료 세트가 아니면 null이다(시안 W5′-2).
 */
fun WorkoutSession.editCompletedSet(
    position: SessionPosition,
    actual: SetValues,
): WorkoutSession? {
    val exercise = exerciseAt(position.exerciseOrder) ?: return null
    if (setAt(position)?.status != SetStatus.COMPLETED) return null
    return updateSet(position) { it.copy(actual = actual.onlyFor(exercise.recordType)) }
}

/** 휴식을 30초 늘린다(D37). 남은 시간은 3,600초를 넘지 않는다(D27). 휴식이 없거나 이미 끝났으면 그대로다 */
fun WorkoutSession.extendRest(now: Instant): WorkoutSession {
    val current = rest ?: return this
    val endsAt = minOf(current.endsAt.plus(REST_STEP), now.plus(REST_MAX))
    if (!endsAt.isAfter(current.endsAt) || !endsAt.isAfter(now)) return this
    return copy(rest = current.copy(endsAt = endsAt))
}

/** 남은 시간이 상한(3,600초)보다 짧아 더 늘릴 수 있는가 */
fun SessionRest.canExtend(now: Instant): Boolean = endsAt.isBefore(now.plus(REST_MAX))

fun WorkoutSession.skipRest(): WorkoutSession = copy(rest = null)

/** 미완료 세트로 위치를 옮긴다. 한 종목 안의 세트는 1세트부터 차례로 하므로 그 종목의 첫 미완료 세트가 아니면 그대로다(S15P31E101-740) */
fun WorkoutSession.moveTo(position: SessionPosition): WorkoutSession = if (isNextSet(position)) copy(position = position) else this

/** [position]이 그 종목에서 가장 앞의 미완료 세트인가. 앞 세트를 끝내거나 지워야 다음 세트를 고를 수 있다 */
fun WorkoutSession.isNextSet(position: SessionPosition): Boolean =
    exerciseAt(position.exerciseOrder)
        ?.sets
        ?.filter { it.status == SetStatus.PENDING }
        ?.minOfOrNull { it.setNo } == position.setNo

/**
 * 카탈로그 종목을 종료 당시 구성 끝에 붙인다(Q1). 시작 구성과 대응이 없고 휴식은 기본 90초, 세트는 기본 목표 하나다(Q5).
 * 현재 위치에 미완료 세트가 없으면 새 세트로 옮긴다.
 */
fun WorkoutSession.addExercise(exercise: Exercise): WorkoutSession {
    val order = (performedExercises.maxOfOrNull { it.sortOrder } ?: 0) + 1
    val added =
        SessionExercise(
            sortOrder = order,
            originStartOrder = null,
            exerciseId = exercise.id,
            exerciseName = exercise.nameKo,
            recordType = exercise.recordType,
            weightType = exercise.weightType,
            restSeconds = RoutineExerciseDraft.DEFAULT_REST_SECONDS,
            skipped = false,
            sets = listOf(newSet(1, defaultTarget(exercise.recordType))),
        )
    return copy(performedExercises = performedExercises + added).withPendingPosition(SessionPosition(order, 1))
}

/**
 * [exerciseOrder] 종목 끝에 세트를 더한다. 목표는 마지막 세트의 값(완료면 실제값, 아니면 목표)이다(W11). 건너뛴 종목이면 그대로다.
 * 마지막 세트가 지금 고르고 있는 세트면 화면이 [lastInput]으로 그 세트의 휠 값을 넘긴다. 저장된 목표 대신 회원이 보고 있는 값을 복사한다(S15P31E101-663)
 */
fun WorkoutSession.addSet(
    exerciseOrder: Int,
    lastInput: SetValues? = null,
): WorkoutSession {
    val exercise = exerciseAt(exerciseOrder)?.takeIf { !it.skipped } ?: return this
    val last = exercise.sets.maxByOrNull { it.setNo }
    val setNo = (last?.setNo ?: 0) + 1
    val target =
        last?.let { it.actual ?: lastInput?.takeIf { _ -> it.status == SetStatus.PENDING }?.onlyFor(exercise.recordType) ?: it.target }
            ?: defaultTarget(exercise.recordType)
    return copy(
        performedExercises =
            performedExercises.map { if (it.sortOrder == exerciseOrder) it.copy(sets = it.sets + newSet(setNo, target)) else it },
    ).withPendingPosition(SessionPosition(exerciseOrder, setNo))
}

/**
 * 세트 줄을 밀어 지운다(W16, S15P31E101-642). 루틴에서 온 세트(시작 구성과 대응이 있는 세트)는 원래 목표를 남기려고
 * [SetStatus.SKIPPED]로 바꾸고(REQ-WORKOUT-15, 종목 건너뛰기 D40과 같은 목표 보존), 운동 중 더한 세트는 구성에서 뺀다. 세트 순번은 다시 매기지 않는다.
 * 완료 세트였으면 수행값을 지우고, 그 세트가 시작한 휴식도 지운다(D39). 지운 세트가 진행 위치면 다음 미완료 세트로 옮긴다.
 * 건너뛴 종목, 건너뛴 세트, 종목에 남은(건너뛰지 않은) 세트가 하나뿐인 경우는 null이다.
 */
fun WorkoutSession.removeSet(position: SessionPosition): WorkoutSession? {
    val exercise = exerciseAt(position.exerciseOrder)?.takeIf { !it.skipped } ?: return null
    val set = exercise.sets.find { it.setNo == position.setNo }?.takeIf { it.status != SetStatus.SKIPPED } ?: return null
    if (exercise.sets.count { it.status != SetStatus.SKIPPED } <= 1) return null
    val removed =
        if (set.originStartSetNo != null) {
            updateSet(position) { it.copy(status = SetStatus.SKIPPED, actual = null, completedAt = null) }
        } else {
            updateExercise(position.exerciseOrder) { it.copy(sets = it.sets.filter { s -> s.setNo != position.setNo }) }
        }
    val startedRest = rest?.let { it.exerciseOrder == position.exerciseOrder && it.setNo == position.setNo } == true
    return (if (startedRest) removed.copy(rest = null) else removed).afterSkip()
}

/** [position]의 미완료 세트를 건너뛴다(REQ-WORKOUT-15). 목표는 그대로다. 미완료 세트가 아니면 null이다 */
fun WorkoutSession.skipSet(position: SessionPosition): WorkoutSession? {
    if (setAt(position)?.status != SetStatus.PENDING) return null
    return updateSet(position) { it.copy(status = SetStatus.SKIPPED) }.afterSkip()
}

/** 건너뛰지 않은 종목의 건너뛴 세트를 미완료로 되돌린다. 현재 위치에 미완료 세트가 없으면 그 세트로 옮긴다. 해당하지 않으면 null이다 */
fun WorkoutSession.unskipSet(position: SessionPosition): WorkoutSession? {
    if (exerciseAt(position.exerciseOrder)?.skipped != false || setAt(position)?.status != SetStatus.SKIPPED) return null
    return updateSet(position) { it.copy(status = SetStatus.PENDING) }.withPendingPosition(position)
}

/**
 * 종목의 남은 세트를 건너뛴다(D40). 미완료 세트만 [SetStatus.SKIPPED]로 바꾸고 완료 세트는 그대로 둔다.
 * 이미 건너뛰었거나 미완료 세트가 없으면 null이다.
 */
fun WorkoutSession.skipExercise(exerciseOrder: Int): WorkoutSession? {
    val exercise = exerciseAt(exerciseOrder) ?: return null
    if (exercise.skipped || exercise.sets.none { it.status == SetStatus.PENDING }) return null
    return updateExercise(exerciseOrder) {
        it.copy(
            skipped = true,
            sets =
                it.sets.map { set ->
                    if (set.status ==
                        SetStatus.PENDING
                    ) {
                        set.copy(status = SetStatus.SKIPPED)
                    } else {
                        set
                    }
                },
        )
    }.afterSkip()
}

/** 종목 건너뜀을 되돌린다. 그 종목의 건너뛴 세트는 따로 건너뛴 것까지 모두 미완료로 돌아간다(플랜 Q4). 건너뛴 종목이 아니면 null이다 */
fun WorkoutSession.unskipExercise(exerciseOrder: Int): WorkoutSession? {
    val exercise = exerciseAt(exerciseOrder)?.takeIf { it.skipped } ?: return null
    val reverted =
        updateExercise(exerciseOrder) {
            it.copy(
                skipped = false,
                sets =
                    it.sets.map { set ->
                        if (set.status ==
                            SetStatus.SKIPPED
                        ) {
                            set.copy(status = SetStatus.PENDING)
                        } else {
                            set
                        }
                    },
            )
        }
    val first = exercise.sets.firstOrNull { it.status == SetStatus.SKIPPED } ?: return reverted
    return reverted.withPendingPosition(SessionPosition(exerciseOrder, first.setNo))
}

/**
 * 종목을 이웃 종목과 순번을 맞바꿔 한 칸 옮긴다(D39, 플랜 결정 6). 두 종목을 가리키던 진행 위치와 휴식 원인도 새 순번으로 바꾼다.
 * 시작 구성과 대응 순번·세트는 그대로다. 옮길 이웃이 없으면 그대로다.
 */
fun WorkoutSession.moveExercise(
    exerciseOrder: Int,
    up: Boolean,
): WorkoutSession {
    val orders = performedExercises.map { it.sortOrder }.sorted()
    val index = orders.indexOf(exerciseOrder)
    val other = orders.getOrNull(if (up) index - 1 else index + 1)
    if (index < 0 || other == null) return this
    val swap = { order: Int ->
        if (order == exerciseOrder) {
            other
        } else if (order == other) {
            exerciseOrder
        } else {
            order
        }
    }
    return copy(
        performedExercises = performedExercises.map { it.copy(sortOrder = swap(it.sortOrder)) }.sortedBy { it.sortOrder },
        position = position?.let { it.copy(exerciseOrder = swap(it.exerciseOrder)) },
        rest = rest?.let { it.copy(exerciseOrder = swap(it.exerciseOrder)) },
    )
}

/** 마지막 완료 세트의 완료 시각. 완료 세트가 없으면 null이다 */
fun WorkoutSession.lastCompletedAt(): Instant? = performedExercises.flatMap { it.sets }.mapNotNull { it.completedAt }.maxOrNull()

/**
 * 고를 수 있는 종료 시각(D23). 시작 시각과 마지막 완료 시각 가운데 늦은 쪽부터 [now]까지다.
 * 기기 시계가 거꾸로 가 아래 끝이 [now]보다 늦으면 아래 끝 하나만 남고, [validEndTime]이 거절한다.
 */
fun WorkoutSession.endTimeRange(now: Instant): ClosedRange<Instant> {
    val floor = maxOf(startedAt, lastCompletedAt() ?: startedAt)
    return floor..maxOf(floor, now)
}

/** 서버 검증과 같은 조건이다. `시작 ≤ 끝 ≤ 지금`, `마지막 완료 ≤ 끝` */
fun WorkoutSession.validEndTime(
    endedAt: Instant,
    now: Instant,
): Boolean = endedAt in endTimeRange(now) && !endedAt.isAfter(now)

/**
 * 루틴 사본으로 시작 구성을 만든다(D02·D50). 종목 이름은 [names](카탈로그 사본)에서 붙인다. 이름이 없는 종목이 있으면 null이다(D33, Q2).
 * 종료 당시 구성은 같은 값에 시작 구성과의 대응 순번을 채운다.
 */
fun Routine.toSession(
    names: Map<Long, String>,
    clientId: String,
    startedAt: Instant,
): WorkoutSession? {
    val start =
        exercises.sortedBy { it.sortOrder }.map { exercise ->
            SessionExercise(
                sortOrder = exercise.sortOrder,
                originStartOrder = null,
                exerciseId = exercise.exerciseId,
                exerciseName = names[exercise.exerciseId] ?: return null,
                recordType = exercise.recordType,
                weightType = exercise.weightType,
                restSeconds = exercise.restSeconds,
                skipped = false,
                sets =
                    exercise.targets.sortedBy { it.setNo }.map { target ->
                        newSet(target.setNo, SetValues(target.weightKg, target.reps, target.durationSeconds).onlyFor(exercise.recordType))
                    },
            )
        }
    val performed =
        start.map { exercise ->
            exercise.copy(originStartOrder = exercise.sortOrder, sets = exercise.sets.map { it.copy(originStartSetNo = it.setNo) })
        }
    val session =
        WorkoutSession(
            clientId = clientId,
            startedAt = startedAt,
            source = SessionSource(routineId = id, routineName = name),
            startExercises = start,
            performedExercises = performed,
        )
    return session.copy(position = session.pendingPositions().firstOrNull())
}

/** 루틴 없는 빈 자유 운동(D10) */
fun freeSession(
    clientId: String,
    startedAt: Instant,
): WorkoutSession = WorkoutSession(clientId, startedAt, source = null, startExercises = emptyList(), performedExercises = emptyList())

/** 새 종목 첫 세트의 기본 목표(Q5). 계약상 목표는 필수이고 서버가 기록 방식에 맞는 값을 요구한다 */
fun defaultTarget(recordType: RecordType): SetValues =
    when (recordType) {
        RecordType.WEIGHT_REPS -> SetValues(weightKg = BigDecimal.ZERO, reps = DEFAULT_REPS)
        RecordType.REPS -> SetValues(reps = DEFAULT_REPS)
        RecordType.DURATION -> SetValues(durationSeconds = DEFAULT_DURATION_SECONDS)
    }

/** 기록 방식에 맞는 값만 남긴다(D24·D27) */
fun SetValues.onlyFor(recordType: RecordType): SetValues =
    when (recordType) {
        RecordType.WEIGHT_REPS -> SetValues(weightKg = weightKg, reps = reps)
        RecordType.REPS -> SetValues(reps = reps)
        RecordType.DURATION -> SetValues(durationSeconds = durationSeconds)
    }

private const val DEFAULT_REPS = 10
private const val DEFAULT_DURATION_SECONDS = 30

private fun newSet(
    setNo: Int,
    target: SetValues,
) = SessionSet(setNo = setNo, originStartSetNo = null, target = target, actual = null, status = SetStatus.PENDING, completedAt = null)

private fun WorkoutSession.updateSet(
    position: SessionPosition,
    transform: (SessionSet) -> SessionSet,
): WorkoutSession =
    copy(
        performedExercises =
            performedExercises.map { exercise ->
                if (exercise.sortOrder != position.exerciseOrder) {
                    exercise
                } else {
                    exercise.copy(sets = exercise.sets.map { if (it.setNo == position.setNo) transform(it) else it })
                }
            },
    )

private fun WorkoutSession.updateExercise(
    exerciseOrder: Int,
    transform: (SessionExercise) -> SessionExercise,
): WorkoutSession = copy(performedExercises = performedExercises.map { if (it.sortOrder == exerciseOrder) transform(it) else it })

/** 건너뜀 뒤 현재 위치가 미완료가 아니면 다음 미완료 세트(없으면 첫 미완료)로 옮긴다. 미완료 세트가 남지 않으면 휴식을 지운다(D38) */
private fun WorkoutSession.afterSkip(): WorkoutSession {
    val pending = pendingPositions()
    if (pending.isEmpty()) return copy(rest = null)
    val current = position
    if (current != null && current in pending) return this
    val next = current?.let { c -> pending.firstOrNull { it.isAfter(c, performedExercises) } } ?: pending.first()
    return copy(position = next)
}

/** 현재 위치에 미완료 세트가 없을 때만 [candidate]로 옮긴다 */
private fun WorkoutSession.withPendingPosition(candidate: SessionPosition): WorkoutSession {
    val current = position
    return if (current != null && setAt(current)?.status == SetStatus.PENDING) this else copy(position = candidate)
}

/** 구성 순서에서 [other]보다 뒤인가 */
private fun SessionPosition.isAfter(
    other: SessionPosition,
    exercises: List<SessionExercise>,
): Boolean {
    val order = exercises.map { it.sortOrder }
    val mine = order.indexOf(exerciseOrder)
    val theirs = order.indexOf(other.exerciseOrder)
    return mine > theirs || (mine == theirs && setNo > other.setNo)
}
