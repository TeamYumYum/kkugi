package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.network.NetworkJson
import com.nyamnyam.core.network.generated.model.AiRoutineRecommendationRequest
import com.nyamnyam.core.network.generated.model.ApiResponseLatestWeightResponse
import com.nyamnyam.feature.workout.data.FakeAiRoutineRecommendationService.Companion.errorResponse
import com.nyamnyam.feature.workout.data.FakeAiRoutineRecommendationService.Companion.htmlResponse
import com.nyamnyam.feature.workout.data.FakeAiRoutineRecommendationService.Companion.recommendationResponse
import com.nyamnyam.feature.workout.data.FakeAiRoutineRecommendationService.Companion.usageResponse
import com.nyamnyam.feature.workout.data.model.AiGoal
import com.nyamnyam.feature.workout.data.model.AiRecommendOutcome
import com.nyamnyam.feature.workout.data.model.AiRoutineSurvey
import com.nyamnyam.feature.workout.data.model.AiStyle
import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.DiscomfortArea
import com.nyamnyam.feature.workout.data.model.Experience
import com.nyamnyam.feature.workout.data.model.SessionLength
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response
import java.math.BigDecimal
import java.net.SocketTimeoutException
import java.time.OffsetDateTime

/**
 * 플랜 S15P31E101-575의 T1-T4. 서버는 Retrofit 서비스 대역이다(feature:workout 테스트에 MockWebServer 의존이 없다).
 * 504 HTML과 시간 초과는 `apiCall`이 바꾸는 그대로(읽을 수 없는 오류 본문, IOException) 흉내 낸다.
 */
class AiRoutineRecommendationRepositoryTest {
    private val service = FakeAiRoutineRecommendationService()
    private val coaching = FakeWeeklyCoachingService().apply { latestWeight = { weight("72.5", "2026-11-10") } }
    private val routines = FakeRoutineRepository()

    private val repository = DefaultAiRoutineRecommendationRepository(service, coaching, routines)

    /** 보내기 전에 알던 이번 주 추천 */
    private val known = setOf(3L)

    /** T1. 결과를 성공·제한 초과·진행 중·400·실패로 나눈다. 사용 현황에는 새 추천이 없다 */
    @Test
    fun `받기_결과를_상태로_나눈다`() =
        runTest {
            service.usage = { usageResponse(0, 3L to "2026-11-11T09:00:00+09:00") }

            service.recommend = { recommendationResponse(7) }
            assertEquals(AiRecommendOutcome.Success(7, 3), repository.recommend(survey(), known))

            service.recommend = { errorResponse(429, "WORKOUT_AI_RECOMMENDATION_LIMIT_EXCEEDED") }
            assertEquals(
                AiRecommendOutcome.LimitExceeded(OffsetDateTime.parse("2026-11-16T00:00:00+09:00")),
                repository.recommend(survey(), known),
            )

            service.recommend = { errorResponse(409, "WORKOUT_AI_RECOMMENDATION_IN_PROGRESS") }
            assertEquals(AiRecommendOutcome.InProgress, repository.recommend(survey(), known))

            service.recommend = { errorResponse(400, "INVALID_INPUT") }
            assertEquals(AiRecommendOutcome.Invalid, repository.recommend(survey(), known))

            // 503은 서버가 만들지 않았다고 답했고 새 추천도 없으니 횟수 그대로다
            service.recommend = { errorResponse(503, "WORKOUT_AI_RECOMMENDATION_UNAVAILABLE") }
            assertEquals(AiRecommendOutcome.Failed(notCounted = true), repository.recommend(survey(), known))

            // 504·시간 초과는 서버가 아직 만들고 있을 수 있다
            service.recommend = { htmlResponse(504) }
            assertEquals(AiRecommendOutcome.Failed(notCounted = false), repository.recommend(survey(), known))

            service.recommend = { throw SocketTimeoutException("read timed out") }
            assertEquals(AiRecommendOutcome.Failed(notCounted = false), repository.recommend(survey(), known))

            assertEquals("다시 보내지 않는다", 7, service.recommendBodies.size)
        }

    /** 503이어도 사용 현황을 읽지 못하면 새 추천이 없다고 확인하지 못한 것이다 */
    @Test
    fun `사용_현황을_못_읽으면_확인하지_못한_실패`() =
        runTest {
            service.recommend = { errorResponse(503, "WORKOUT_AI_RECOMMENDATION_UNAVAILABLE") }
            service.usage = { throw SocketTimeoutException("down") }

            assertEquals(AiRecommendOutcome.Failed(notCounted = false), repository.recommend(survey(), known))
        }

    /** T1. 요청 본문이 계약 필드와 같다. 메모는 CUSTOM일 때만, 공백을 뺀 값이다 */
    @Test
    fun `요청_본문이_계약_필드와_같다`() =
        runTest {
            service.recommend = { recommendationResponse(7) }
            repository.recommend(
                survey().copy(
                    goal = AiGoal.CUSTOM,
                    goalNote = " 허리 펴기 ",
                    focusBodyParts = setOf(BodyPart.LOWER_BODY),
                    excludedBodyParts = setOf(BodyPart.CHEST),
                    discomfortAreas = setOf(DiscomfortArea.KNEE),
                    discomfortNote = "쓰지 않는 메모",
                    freeText = "무릎 수술 6개월",
                ),
                known,
            )

            assertEquals(
                AiRoutineRecommendationRequest(
                    timesPerWeek = 3,
                    style = AiRoutineRecommendationRequest.Style.ANY,
                    goal = AiRoutineRecommendationRequest.Goal.CUSTOM,
                    sessionLength = AiRoutineRecommendationRequest.SessionLength.FROM_45_TO_60,
                    experience = AiRoutineRecommendationRequest.Experience.UNDER_6_MONTHS,
                    goalNote = "허리 펴기",
                    focusBodyParts = listOf(AiRoutineRecommendationRequest.FocusBodyParts.LOWER_BODY),
                    excludedBodyParts = listOf(AiRoutineRecommendationRequest.ExcludedBodyParts.CHEST),
                    discomfortAreas = listOf(AiRoutineRecommendationRequest.DiscomfortAreas.KNEE),
                    discomfortNote = null,
                    freeText = "무릎 수술 6개월",
                    weightKg = BigDecimal("72.5"),
                ),
                service.recommendBodies.single(),
            )
        }

    /** T2. 응답을 잃어도 보내기 전에 없던 추천을 연다. 다시 보기를 부르지 않고 ID만 넘긴다 */
    @Test
    fun `응답을_못_받아도_방금_만든_추천을_찾는다`() =
        runTest {
            service.recommend = { throw SocketTimeoutException("read timed out") }
            service.usage = { usageResponse(2, 3L to "2026-11-11T09:00:00+09:00", 9L to "2026-11-11T10:00:40+09:00") }

            assertEquals(AiRecommendOutcome.Success(9, 2), repository.recommend(survey(), known))
            assertTrue(service.getIds.isEmpty())
        }

    /** T3 */
    @Test
    fun `방금_만든_추천이_없으면_실패`() =
        runTest {
            service.recommend = { errorResponse(503, "WORKOUT_AI_RECOMMENDATION_UNAVAILABLE") }
            service.usage = { usageResponse(2, 3L to "2026-11-11T09:59:00+09:00") }

            assertEquals(AiRecommendOutcome.Failed(notCounted = true), repository.recommend(survey(), known))
        }

    /**
     * 리뷰 F2. 기기 시계와 무관하게 ID로만 고른다. 알던 추천은 받은 시각이 아무리 늦어도 열지 않고,
     * 새 추천은 받은 시각이 아무리 일러도 연다. 새 것이 여럿이면 목록 순서(받은 순서)의 마지막이다
     */
    @Test
    fun `시계와_무관하게_새_추천을_고른다`() =
        runTest {
            service.usage = {
                usageResponse(
                    1,
                    5L to "2000-01-01T00:00:00+09:00",
                    3L to "2099-01-01T00:00:00+09:00",
                    4L to "2000-01-02T00:00:00+09:00",
                )
            }
            assertEquals(AiRecommendOutcome.Success(4, 1), repository.findNewRecommendation(known))
            assertEquals(null, repository.findNewRecommendation(setOf(3L, 4L, 5L)))
        }

    /** T4 */
    @Test
    fun `최근_체중을_보낸다`() =
        runTest {
            service.recommend = { recommendationResponse(7) }
            repository.recommend(survey(), known)
            coaching.latestWeight = { errorResponse(500, "INTERNAL_ERROR") }
            repository.recommend(survey(), known)

            val (withWeight, withoutWeight) = service.recommendBodies.map { NetworkJson.encodeToString(it) }
            assertTrue(withWeight, withWeight.contains("\"weightKg\":72.5"))
            assertFalse(withoutWeight, withoutWeight.contains("weightKg"))
        }

    /** 받기 응답의 설명 문장은 다시 보기에 없으므로 앱이 들고 있다가 붙인다(결정 9) */
    @Test
    fun `다시_보기에_받은_설명을_붙인다`() =
        runTest {
            service.recommend = { recommendationResponse(7, comment = "꾸기 설명") }
            service.get = { id -> recommendationResponse(id, comment = null) }
            repository.recommend(survey(), known)

            assertEquals("꾸기 설명", repository.getRecommendation(7).comment)
        }

    private fun survey() =
        AiRoutineSurvey(
            timesPerWeek = 3,
            style = AiStyle.ANY,
            goal = AiGoal.WEIGHT_LOSS,
            sessionLength = SessionLength.FROM_45_TO_60,
            experience = Experience.UNDER_6_MONTHS,
        )

    private fun weight(
        kg: String,
        recordedOn: String,
    ): Response<ApiResponseLatestWeightResponse> =
        Response.success(
            NetworkJson.decodeFromString<ApiResponseLatestWeightResponse>(
                """{"success":true,"data":{"weightKg":$kg,"recordedOn":"$recordedOn"},"error":null}""",
            ),
        )
}
