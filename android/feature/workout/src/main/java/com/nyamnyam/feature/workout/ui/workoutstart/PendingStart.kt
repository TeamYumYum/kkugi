package com.nyamnyam.feature.workout.ui.workoutstart

/**
 * 진행 중 운동을 끝내거나 버린 뒤 이어서 시작할 운동(시안 W27 "저장하고 … 시작", "버리고 … 시작").
 * 한 폰에는 진행 중 운동이 하나라서 지금 운동을 먼저 끝내기 확인(W31)이나 운동 취소 확인(W28)으로 보내고,
 * 그 화면이 운동 탭으로 돌아오면 운동 탭이 이 값을 꺼내 새 운동을 연다. 그때도 진행 중 운동이 남아 있으면(확인에서 물러섰다) 버린다.
 * :app은 운동 탭 백스택 항목에 [encode]한 글자로 남긴다([WorkoutStartNavigation.PENDING_START_KEY]).
 */
sealed interface PendingStart {
    data class Routine(
        val routineId: Long,
    ) : PendingStart

    data class Schedule(
        val scheduleId: Long,
    ) : PendingStart

    data object Free : PendingStart

    fun encode(): String =
        when (this) {
            is Routine -> "$ROUTINE:$routineId"
            is Schedule -> "$SCHEDULE:$scheduleId"
            Free -> FREE
        }

    companion object {
        private const val ROUTINE = "routine"
        private const val SCHEDULE = "schedule"
        private const val FREE = "free"

        /** [encode]의 반대. 모르는 글자면 null이다 */
        fun decode(value: String?): PendingStart? {
            if (value == FREE) return Free
            val kind = value?.substringBefore(':', "") ?: return null
            val id = value.substringAfter(':').toLongOrNull() ?: return null
            return when (kind) {
                ROUTINE -> Routine(id)
                SCHEDULE -> Schedule(id)
                else -> null
            }
        }
    }
}
