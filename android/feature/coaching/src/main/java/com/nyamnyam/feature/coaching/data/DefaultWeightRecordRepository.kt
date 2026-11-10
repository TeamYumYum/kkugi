package com.nyamnyam.feature.coaching.data

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.apiCall
import com.nyamnyam.core.network.generated.model.WeightRecordPutRequest
import com.nyamnyam.core.network.generated.model.WeightRecordResponse
import com.nyamnyam.core.network.service.CoachingService
import com.nyamnyam.core.network.service.MemberService
import com.nyamnyam.feature.coaching.data.model.WeightRecord
import com.nyamnyam.feature.coaching.data.model.WeightRecordsLoad
import com.nyamnyam.feature.coaching.data.model.WeightSaveResult
import java.math.BigDecimal
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeParseException
import javax.inject.Inject

/**
 * [WeightRecordRepository] 구현. 체중 기록 API(`GET·PUT /api/v1/weight-records`)와 프로필 조회(`GET /api/v1/members/me/profile`)를 부른다.
 * feature 모듈은 Room을 쓰지 않는다(규칙 feature-no-room).
 *
 * 오늘은 서버가 주지 않으므로 기기 시계의 현재 시각을 한국 날짜로 바꿔 정한다. 기기의 시간대 설정과 상관없이 한국 시간이다(REQ-NF-06).
 * 실패는 [ApiException]의 코드로 결과 타입에 담아 돌려준다. ViewModel은 네트워크 타입을 모른다.
 *
 * @param clock 현재 시각. 테스트가 고정한다
 */
class DefaultWeightRecordRepository internal constructor(
    private val service: CoachingService,
    private val memberService: MemberService,
    private val clock: Clock,
) : WeightRecordRepository {
    @Inject
    constructor(service: CoachingService, memberService: MemberService) : this(service, memberService, Clock.systemUTC())

    override suspend fun load(): WeightRecordsLoad {
        val today = today()
        val records =
            try {
                apiCall(
                    { service.listWeightRecords(from = today.minusDays(HISTORY_DAYS - 1L).toString(), to = today.toString()) },
                ) { it.data }
                    .items
                    .map(WeightRecordResponse::toRecord)
                    .sortedByDescending(WeightRecord::date)
            } catch (e: ApiException) {
                return when (e.code) {
                    in TOKEN_REJECTED -> WeightRecordsLoad.LoginRequired
                    MEMBER_NOT_ONBOARDED -> WeightRecordsLoad.OnboardingRequired
                    ApiException.NETWORK -> WeightRecordsLoad.Network
                    else -> WeightRecordsLoad.Failure
                }
            }
        // 기록이 하나도 없는 첫 사용자만 온보딩 때 넣은 몸무게(프로필의 시작 체중)를 시작값으로 쓴다. 프로필을 읽지 못해도 화면은 열린다
        val fallback = if (records.isEmpty()) profileWeightOrNull() else null
        return WeightRecordsLoad.Loaded(today = today, records = records, fallbackWeightKg = fallback)
    }

    override suspend fun recordToday(weightKg: BigDecimal): WeightSaveResult {
        var status = 0
        return try {
            val saved =
                apiCall({
                    service
                        .putWeightRecord(recordedOn = today().toString(), body = WeightRecordPutRequest(weightKg = weightKg))
                        .also { status = it.code() }
                }) { it.data }
            WeightSaveResult.Saved(record = saved.toRecord(), created = status == HTTP_CREATED)
        } catch (e: ApiException) {
            when (e.code) {
                WEIGHT_OUT_OF_RANGE -> WeightSaveResult.OutOfRange
                INVALID_INPUT -> WeightSaveResult.Invalid
                WEIGHT_DATE_IN_FUTURE -> WeightSaveResult.DateInFuture
                in TOKEN_REJECTED -> WeightSaveResult.LoginRequired
                MEMBER_NOT_ONBOARDED -> WeightSaveResult.OnboardingRequired
                ApiException.NETWORK -> WeightSaveResult.Network
                else -> WeightSaveResult.Failure
            }
        }
    }

    private suspend fun profileWeightOrNull(): BigDecimal? =
        try {
            apiCall({ memberService.getProfile() }) { it.data }.startWeightKg
        } catch (e: ApiException) {
            null
        }

    private fun today(): LocalDate = clock.instant().atZone(KOREA).toLocalDate()

    private companion object {
        val KOREA: ZoneId = ZoneId.of("Asia/Seoul")

        /** 그래프에 쓸 최근 일수. 오늘을 포함한다. 가장 긴 기간(1년)에 맞추고, 서버 한도(366일) 안이다(S15P31E101-604) */
        const val HISTORY_DAYS = 365
        const val HTTP_CREATED = 201
        const val WEIGHT_OUT_OF_RANGE = "WEIGHT_OUT_OF_RANGE"
        const val WEIGHT_DATE_IN_FUTURE = "WEIGHT_DATE_IN_FUTURE"
        const val INVALID_INPUT = "INVALID_INPUT"
        const val MEMBER_NOT_ONBOARDED = "MEMBER_NOT_ONBOARDED"

        /** 다시 시도해도 풀리지 않는 토큰 오류. 다시 로그인한다(인증 설계 6장). 리프레시 실패는 TokenAuthenticator가 안에서 처리해 여기까지 오지 않는다 */
        val TOKEN_REJECTED = setOf("UNAUTHORIZED", "AUTH_TOKEN_EXPIRED")
    }
}

private fun WeightRecordResponse.toRecord(): WeightRecord = WeightRecord(date = recordedOn.toLocalDate(), weightKg = weightKg)

/** 계약의 `format: date`는 생성 DTO에서 문자열이다. 읽지 못하면 `apiCall`처럼 [ApiException.UNKNOWN]으로 바꾼다. */
private fun String.toLocalDate(): LocalDate =
    try {
        LocalDate.parse(this)
    } catch (e: DateTimeParseException) {
        throw ApiException(status = null, code = ApiException.UNKNOWN, message = "응답을 읽지 못했다", cause = e)
    }
