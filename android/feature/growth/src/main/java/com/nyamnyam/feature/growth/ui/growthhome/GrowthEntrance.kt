package com.nyamnyam.feature.growth.ui.growthhome

import com.nyamnyam.feature.growth.data.model.EntranceMemory
import java.time.DayOfWeek
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/**
 * 성장 탭에 들어올 때 보여 줄 연출(플랜 S15P31E101-253 설계 결정 15·16, 플랜 S15P31E101-260 설계 결정 4).
 *
 * @property walkFrom 꾸기가 걷기 시작할 블럭의 [GrowthHomeContent.path] 위치. 걷지 않으면 null이다. 도착은 언제나 오늘 블럭이다
 * @property celebrate 주간 운동 축하 컷신을 띄울지
 * @property news 스트릭 카드 아래에 띄울 새 소식. 알릴 일이 없으면 null이고, 그러면 자리째 없다
 */
data class GrowthEntrance(
    val walkFrom: Int?,
    val celebrate: Boolean,
    val news: GrowthNews?,
)

/**
 * 성장 탭 새 소식. 스트릭 카드가 이미 보여 주는 숫자와 겹치지 않는 것만 둔다(플랜 S15P31E101-260 설계 결정 4·5).
 * 최고 기록 숫자는 담지 않는다. 최고 기록은 스트릭 상세에만 두기 때문이다(Q-GROWTH-05).
 *
 * 운동 소식은 주간 판정 결과를 기기에 기억한 값과 비교한다(S15P31E101-305).
 */
sealed interface GrowthNews {
    /**
     * 이어 오던 식단 스트릭이 끊긴 날의 위로.
     *
     * @property previousDays 직전에 보여 줬던 이어 온 일수
     */
    data class DietStreakBroken(
        val previousDays: Int,
    ) : GrowthNews

    /** 식단 최고 기록을 새로 쓴 날의 축하 */
    data object DietNewRecord : GrowthNews

    /** 지난주 목표를 채우지 못해 운동 스트릭이 끊겼을 때의 위로다. */
    data class WorkoutStreakBroken(
        val previousWeeks: Int,
    ) : GrowthNews

    /** 운동 최고 기록을 새로 썼을 때의 축하다. */
    data object WorkoutNewRecord : GrowthNews

    val isWorkout: Boolean
        get() = this is WorkoutStreakBroken || this == WorkoutNewRecord
}

/** 사흘 넘게 비웠으면 어제 블럭에서 한 칸만 걷는다(R2) */
private const val MAX_WALK_DAYS = 3L

/**
 * 기기에 기억해 둔 값으로 연출을 정한다. 처음 보는 경우와 오늘 이미 본 경우는 걷지 않는다. 새 블럭이 생겼으면 마지막으로 본 날 블럭에서
 * 오늘 블럭까지 걷되, [MAX_WALK_DAYS]일보다 오래 비웠으면 어제 블럭에서 한 칸만 걷는다. 컷신은 이번 주 운동 목표를 채웠고 이번 주 축하를
 * 아직 보지 않았을 때만 띄운다(R3·R4).
 */
internal fun entranceOf(
    content: GrowthHomeContent,
    memory: EntranceMemory,
): GrowthEntrance {
    val today = content.path.last().date
    val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val lastSeen = memory.lastSeenOn
    val walkFrom =
        if (lastSeen == null || lastSeen >= today || content.path.size < 2) {
            null
        } else {
            val from = if (ChronoUnit.DAYS.between(lastSeen, today) > MAX_WALK_DAYS) today.minusDays(1) else lastSeen
            content.path.indexOfFirst { it.date == from }.takeIf { it >= 0 } ?: (content.path.size - 2)
        }
    val celebrate = content.workoutAchievedThisWeek && memory.celebratedWeek != monday
    return GrowthEntrance(walkFrom = walkFrom, celebrate = celebrate, news = newsOf(content, memory))
}

/**
 * 띄울 새 소식을 정한다(설계 결정 4). 기기에 기억해 둔 "마지막으로 본 값"과 지금 값을 견준다.
 * 처음 보는 회원(기억해 둔 값이 null)에게는 띄우지 않는다. 지난번과 견줄 것이 없어서 알릴 일이 생겼는지 알 수 없기 때문이다.
 *
 * 운동 최고, 식단 최고, 운동 끊김, 식단 끊김 순서로 하나만 보여 준다. 나머지는 저장값 갱신으로 버린다(S15P31E101-305).
 */
private fun newsOf(
    content: GrowthHomeContent,
    memory: EntranceMemory,
): GrowthNews? {
    val weeks = content.workoutStreakWeeks
    val longestWeeks = content.workoutLongestWeeks
    val seenLongestWeeks = memory.lastSeenWorkoutLongestWeeks
    if (weeks > 0 && weeks == longestWeeks && seenLongestWeeks != null && longestWeeks > seenLongestWeeks) {
        return GrowthNews.WorkoutNewRecord
    }
    val days = content.dietStreakDays
    val longest = content.dietLongestDays
    val seenLongest = memory.lastSeenDietLongestDays
    if (days > 0 && days == longest && seenLongest != null && longest > seenLongest) return GrowthNews.DietNewRecord
    val seenWeeks = memory.lastSeenWorkoutWeeks
    if (weeks == 0 && seenWeeks != null && seenWeeks > 0) return GrowthNews.WorkoutStreakBroken(seenWeeks)
    val seenDays = memory.lastSeenDietDays
    if (days == 0 && seenDays != null && seenDays > 0) return GrowthNews.DietStreakBroken(seenDays)
    return null
}
