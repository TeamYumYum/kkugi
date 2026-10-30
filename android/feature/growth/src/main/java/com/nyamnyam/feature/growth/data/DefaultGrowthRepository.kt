package com.nyamnyam.feature.growth.data

import com.nyamnyam.core.auth.CurrentMemberProvider
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.apiCall
import com.nyamnyam.core.network.generated.model.GrowthSummaryResponse
import com.nyamnyam.core.network.service.GrowthService
import com.nyamnyam.feature.growth.data.model.DayResult
import com.nyamnyam.feature.growth.data.model.DietStreak
import com.nyamnyam.feature.growth.data.model.EntranceMemory
import com.nyamnyam.feature.growth.data.model.GrowthBadge
import com.nyamnyam.feature.growth.data.model.GrowthPath
import com.nyamnyam.feature.growth.data.model.GrowthSummary
import com.nyamnyam.feature.growth.data.model.WorkoutStreak
import java.time.Clock
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeParseException
import javax.inject.Inject

/**
 * [GrowthRepository] 구현. 성장 조회 API(`GET /api/v1/growth/me`)를 불러 그 응답을 [GrowthSummary]로 바꾼다.
 * feature 모듈은 Room을 쓰지 않는다(규칙 feature-no-room, ADR-03: 로컬 저장은 :core의 Workout 테이블만).
 *
 * 실패는 모두 [ApiException]으로 던진다. 로그인 전(401)과 온보딩 전(403)도 오류다. 오늘은 서버가 주지 않으므로
 * 기기 시계의 현재 시각을 한국 시간 날짜로 바꿔 정한다. 기기의 시간대 설정과 상관없이 한국 시간이다(REQ-NF-06).
 *
 * 성장 탭에 들어올 때의 연출에 쓰는 본 날·축하한 주·본 식단 값은 기기에만 둔다([GrowthEntranceStore], 플랜 S15P31E101-253 설계 결정 19).
 * 그 값은 회원별로 가른다. 같은 기기에서 계정을 바꿔도 앞 회원의 기록이 뒤 회원에게 보이지 않아야 하기 때문이다(리뷰 F1).
 *
 * @param clock 현재 시각. 테스트가 고정한다
 */
class DefaultGrowthRepository internal constructor(
    private val service: GrowthService,
    private val entranceStore: GrowthEntranceStore,
    private val currentMember: CurrentMemberProvider,
    private val clock: Clock,
) : GrowthRepository {
    @Inject
    constructor(
        service: GrowthService,
        entranceStore: GrowthEntranceStore,
        currentMember: CurrentMemberProvider,
    ) : this(service, entranceStore, currentMember, Clock.systemUTC())

    override suspend fun loadSummary(): GrowthSummary {
        val response = apiCall({ service.me() }) { it.data }
        return response.toSummary(today = clock.instant().atZone(KOREA).toLocalDate())
    }

    override suspend fun entranceMemory(): EntranceMemory = entranceStore.read(currentMember.currentMemberId())

    override suspend fun rememberEntrance(
        seenOn: LocalDate,
        celebratedWeek: LocalDate?,
        dietDays: Int,
        dietLongestDays: Int,
    ) = entranceStore.remember(currentMember.currentMemberId(), seenOn, celebratedWeek, dietDays, dietLongestDays)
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
            ),
    )

/** 계약의 `format: date`는 생성 DTO에서 문자열이다. 읽지 못하면 `apiCall`처럼 [ApiException.UNKNOWN]으로 바꾼다. */
private fun String.toLocalDate(): LocalDate =
    try {
        LocalDate.parse(this)
    } catch (e: DateTimeParseException) {
        throw ApiException(status = null, code = ApiException.UNKNOWN, message = "응답을 읽지 못했다", cause = e)
    }

/**
 * 뱃지를 받은 시각(`format: date-time`)을 받은 날로 바꾼다. 서버는 한국 시간 보정(+09:00)을 붙여 주지만,
 * 다른 보정이 와도 같은 순간의 한국 날짜가 되도록 [KOREA]로 옮긴 뒤 날짜만 뗀다(REQ-NF-06).
 */
private fun String.toKoreaDate(): LocalDate =
    try {
        OffsetDateTime.parse(this).atZoneSameInstant(KOREA).toLocalDate()
    } catch (e: DateTimeParseException) {
        throw ApiException(status = null, code = ApiException.UNKNOWN, message = "응답을 읽지 못했다", cause = e)
    }

private val KOREA: ZoneId = ZoneId.of("Asia/Seoul")
