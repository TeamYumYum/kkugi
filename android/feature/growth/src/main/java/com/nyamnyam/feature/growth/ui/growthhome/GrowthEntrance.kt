package com.nyamnyam.feature.growth.ui.growthhome

import com.nyamnyam.feature.growth.data.model.EntranceMemory
import java.time.DayOfWeek
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/**
 * 성장 탭에 들어올 때 보여 줄 연출(플랜 S15P31E101-253 설계 결정 15·16).
 *
 * @property walkFrom 꾸기가 걷기 시작할 블럭의 [GrowthHomeContent.path] 위치. 걷지 않으면 null이다. 도착은 언제나 오늘 블럭이다
 * @property celebrate 주간 운동 축하 컷신을 띄울지
 */
data class GrowthEntrance(
    val walkFrom: Int?,
    val celebrate: Boolean,
)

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
    return GrowthEntrance(walkFrom = walkFrom, celebrate = celebrate)
}
