package com.nyamnyam.feature.growth.data

import com.nyamnyam.core.auth.CurrentMemberProvider
import com.nyamnyam.core.badge.ShownBadgeStore
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.apiCall
import com.nyamnyam.core.network.generated.model.GrowthSummaryResponse
import com.nyamnyam.core.network.service.CoachingService
import com.nyamnyam.core.network.service.GrowthService
import com.nyamnyam.core.network.service.WorkoutService
import com.nyamnyam.feature.growth.data.model.DayResult
import com.nyamnyam.feature.growth.data.model.DietStreak
import com.nyamnyam.feature.growth.data.model.EntranceMemory
import com.nyamnyam.feature.growth.data.model.GrowthBadge
import com.nyamnyam.feature.growth.data.model.GrowthPath
import com.nyamnyam.feature.growth.data.model.GrowthSummary
import com.nyamnyam.feature.growth.data.model.WeeklyGoal
import com.nyamnyam.feature.growth.data.model.WorkoutStreak
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.time.Clock
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeParseException
import java.time.temporal.TemporalAdjusters
import javax.inject.Inject

/**
 * [GrowthRepository] 구현. 성장 조회 API(`GET /api/v1/growth/me`)를 불러 그 응답을 [GrowthSummary]로 바꾼다.
 * feature 모듈은 Room을 쓰지 않는다(규칙 feature-no-room, ADR-03: 로컬 저장은 :core의 Workout 테이블만).
 *
 * 실패는 모두 [ApiException]으로 던진다. 로그인 전(401)과 온보딩 전(403)도 오류다. 오늘은 서버가 주지 않으므로
 * 기기 시계의 현재 시각을 한국 시간 날짜로 바꿔 정한다. 기기의 시간대 설정과 상관없이 한국 시간이다(REQ-NF-06).
 *
 * 운동한 날과 주간 목표를 채운 날은 Growth가 가진 값이 아니다. 주간 이력은 Coaching이, 완료 기록은 Workout이 가지고 있어
 * 세 조회를 합쳐 한 화면 값으로 만든다(S15P31E101-404 설계 결정 2). 성장 조회만 필수이고, 나머지 둘이 실패하면 운동 표시만
 * 비운 채 화면을 그린다. 운동 표시 하나 때문에 성장 탭 전체가 비면 기존 기능이 후퇴하기 때문이다.
 *
 * 성장 탭에 들어올 때의 연출에 쓰는 본 날·축하한 주·본 식단 값은 기기에만 둔다([GrowthEntranceStore], 플랜 S15P31E101-253 설계 결정 19).
 * 그 값은 회원별로 가른다. 같은 기기에서 계정을 바꿔도 앞 회원의 기록이 뒤 회원에게 보이지 않아야 하기 때문이다(리뷰 F1).
 *
 * @param clock 현재 시각. 테스트가 고정한다
 */
class DefaultGrowthRepository internal constructor(
    private val service: GrowthService,
    private val coachingService: CoachingService,
    private val workoutService: WorkoutService,
    private val entranceStore: GrowthEntranceStore,
    private val shownBadges: ShownBadgeStore,
    private val currentMember: CurrentMemberProvider,
    private val clock: Clock,
) : GrowthRepository {
    @Inject
    constructor(
        service: GrowthService,
        coachingService: CoachingService,
        workoutService: WorkoutService,
        entranceStore: GrowthEntranceStore,
        shownBadges: ShownBadgeStore,
        currentMember: CurrentMemberProvider,
    ) : this(service, coachingService, workoutService, entranceStore, shownBadges, currentMember, Clock.systemUTC())

    override suspend fun loadSummary(): GrowthSummary =
        coroutineScope {
            val response = apiCall({ service.me() }) { it.data }
            val summary = response.toSummary(today = clock.instant().atZone(KOREA).toLocalDate())
            val from = summary.path.from
            val to = summary.path.to
            // 성장 기록이 없으면 그릴 길도 없으므로 두 조회를 부르지 않는다(설계 결정 3)
            if (from == null || to == null) return@coroutineScope summary
            val workoutDates = async { workoutDates(from, to) }
            val goalDates = async { weeklyGoalDates(summary.path) }
            summary.copy(workoutDates = workoutDates.await(), weeklyGoalDates = goalDates.await())
        }

    /**
     * 기간 안에 운동을 기록한 날. 종료 시각의 한국 날짜로 귀속하고 하루에 기록이 여럿이면 하나로 모은다
     * (`docs/design/weekly-workout-judgment.md` 5항). 조회가 실패하면 빈 값을 돌려주어 성장 탭을 지키고 운동 표시만 비운다.
     */
    private suspend fun workoutDates(
        from: LocalDate,
        to: LocalDate,
    ): Set<LocalDate> =
        orEmpty {
            apiCall({ workoutService.listSessions(from = from.toString(), to = to.toString()) }) { it.data }
                .items
                .mapTo(mutableSetOf()) { it.endedAt.toKoreaDate() }
        }

    /**
     * 기간 안에 주간 운동 목표를 채운 날. 설계 모델 6.1의 세 조건이 모두 맞는 날만 담는다. Coaching 이력이 달성이고,
     * 그 주의 정확한 도달일이 있고, 같은 주를 Growth도 달성으로 저장했으며 문의 복구가 아니어야 한다.
     * 달성한 주인데 도달일이 없으면 그 주를 건너뛴다. 주의 어느 날에 채웠는지 추측하지 않기 위해서다(설계 결정 5).
     */
    private suspend fun weeklyGoalDates(path: GrowthPath): Set<LocalDate> {
        val from = path.from ?: return emptySet()
        val to = path.to ?: return emptySet()
        return orEmpty {
            apiCall({ coachingService.getWeeklyWorkoutHistory() }) { it.data }
                .weeks
                .asSequence()
                .filter { it.achieved == true }
                .mapNotNull { it.achievedOn?.toLocalDate() }
                .filter { it in from..to }
                .filter { path.goldAllowed(it) }
                .toSet()
        }
    }

    /** 운동 표시를 만드는 곁가지 조회의 실패를 빈 값으로 바꾼다. 성장 조회의 실패는 이 함수를 거치지 않고 그대로 올라간다 */
    private suspend fun <T> orEmpty(block: suspend () -> Set<T>): Set<T> =
        try {
            block()
        } catch (e: ApiException) {
            emptySet()
        }

    /** 보여 준 배지는 식사·운동 화면과 함께 쓰는 :core 기록에서 읽는다(S15P31E101-675) */
    override suspend fun entranceMemory(): EntranceMemory =
        entranceStore.read(currentMember.currentMemberId()).copy(shownBadgeCodes = shownBadges.read())

    override suspend fun rememberEntrance(
        seenOn: LocalDate,
        celebratedWeek: LocalDate?,
        dietDays: Int,
        dietLongestDays: Int,
        workoutWeeks: Int?,
        workoutLongestWeeks: Int?,
    ) = entranceStore.remember(
        currentMember.currentMemberId(),
        seenOn,
        celebratedWeek,
        dietDays,
        dietLongestDays,
        workoutWeeks,
        workoutLongestWeeks,
    )

    override suspend fun rememberShownBadges(codes: Set<String>) = shownBadges.remember(codes)
}

private fun GrowthSummaryResponse.toSummary(today: LocalDate): GrowthSummary =
    GrowthSummary(
        started = started,
        startedOn = startedOn?.toLocalDate(),
        today = today,
        dietStreak =
            DietStreak(
                days = diet.currentDays,
                longestDays = diet.longestDays,
                thisWeek =
                    diet.thisWeek.associate { day ->
                        day.date.toLocalDate() to if (day.achieved) DayResult.ACHIEVED else DayResult.MISSED
                    },
            ),
        workoutStreak =
            WorkoutStreak(
                weeks = workout.currentWeeks,
                longestWeeks = workout.longestWeeks,
                lastJudgedWeekStart = workout.lastWeekStartDate?.toLocalDate(),
            ),
        badges =
            badges.map { badge ->
                GrowthBadge(
                    code = badge.code,
                    name = badge.name,
                    description = badge.description,
                    category = badge.category,
                    conditionKind = badge.conditionKind,
                    threshold = badge.threshold,
                    earnedOn = badge.earnedAt?.toKoreaDate(),
                )
            },
        path =
            GrowthPath(
                from = path.from?.toLocalDate(),
                to = path.to?.toLocalDate(),
                days =
                    path.days
                        .mapNotNull { day ->
                            day.dietAchieved?.let { achieved ->
                                day.date.toLocalDate() to if (achieved) DayResult.ACHIEVED else DayResult.MISSED
                            }
                        }.toMap(),
                weeklyGoals =
                    path.weeklyGoals
                        .mapNotNull { week ->
                            week.achieved?.let { achieved ->
                                week.weekStartDate.toLocalDate() to
                                    WeeklyGoal(achieved = achieved, recovered = week.recovered)
                            }
                        }.toMap(),
            ),
    )

/**
 * 황금 블럭을 만들어도 되는 날인가. Coaching 이력만으로 칠하지 않고 같은 주의 Growth 저장 판정을 함께 본다(설계 모델 6.1 조건 1).
 * Growth가 아직 그 주를 반영하지 않았거나 문의 복구로 달성 처리한 주면 만들지 않는다. 주간 반영이 서로 다르면 미확인으로 두기 위해서다.
 */
private fun GrowthPath.goldAllowed(date: LocalDate): Boolean {
    val week = weeklyGoals[date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))] ?: return false
    return week.achieved && !week.recovered
}

/** 계약의 `format: date`는 생성 DTO에서 문자열이다. 읽지 못하면 `apiCall`처럼 [ApiException.UNKNOWN]으로 바꾼다. */
private fun String.toLocalDate(): LocalDate =
    try {
        LocalDate.parse(this)
    } catch (e: DateTimeParseException) {
        throw ApiException(status = null, code = ApiException.UNKNOWN, message = "응답을 읽지 못했다", cause = e)
    }

/**
 * 배지를 받은 시각(`format: date-time`)을 받은 날로 바꾼다. 서버는 한국 시간 보정(+09:00)을 붙여 주지만,
 * 다른 보정이 와도 같은 순간의 한국 날짜가 되도록 [KOREA]로 옮긴 뒤 날짜만 뗀다(REQ-NF-06).
 */
private fun String.toKoreaDate(): LocalDate =
    try {
        OffsetDateTime.parse(this).atZoneSameInstant(KOREA).toLocalDate()
    } catch (e: DateTimeParseException) {
        throw ApiException(status = null, code = ApiException.UNKNOWN, message = "응답을 읽지 못했다", cause = e)
    }

private val KOREA: ZoneId = ZoneId.of("Asia/Seoul")
