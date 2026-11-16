package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.apiCall
import com.nyamnyam.core.network.generated.model.AiRoutineRecommendationRequest
import com.nyamnyam.core.network.generated.model.AiRoutineRecommendationResponse
import com.nyamnyam.core.network.generated.model.RecommendedExerciseSaveRequest
import com.nyamnyam.core.network.generated.model.RecommendedRoutineSaveRequest
import com.nyamnyam.core.network.generated.model.RoutineRecommendationSaveRequest
import com.nyamnyam.core.network.service.AiRoutineRecommendationService
import com.nyamnyam.core.network.service.CoachingService
import com.nyamnyam.feature.workout.data.model.AiGoal
import com.nyamnyam.feature.workout.data.model.AiRecommendOutcome
import com.nyamnyam.feature.workout.data.model.AiRecommendation
import com.nyamnyam.feature.workout.data.model.AiRoutineSurvey
import com.nyamnyam.feature.workout.data.model.AiRoutineUsage
import com.nyamnyam.feature.workout.data.model.AiSurveyDraft
import com.nyamnyam.feature.workout.data.model.DiscomfortArea
import com.nyamnyam.feature.workout.data.model.RecommendedRoutineChoice
import com.nyamnyam.feature.workout.data.model.trimServerBlank
import kotlinx.coroutines.CancellationException
import java.math.BigDecimal
import java.time.OffsetDateTime
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [AiRoutineRecommendationRepository] 구현. 받기 응답의 설명 문장과 응답을 기다리는 요청 표시는 다시 보기에 없으므로
 * 앱이 켜져 있는 동안만 들고 있다(Singleton).
 * 응답을 잃은 추천은 기기 시계가 아니라 보내기 전에 알던 추천 ID와 비교해 찾는다(리뷰 F2).
 */
@Singleton
class DefaultAiRoutineRecommendationRepository
    @Inject
    constructor(
        private val service: AiRoutineRecommendationService,
        private val coachingService: CoachingService,
        private val routineRepository: RoutineRepository,
    ) : AiRoutineRecommendationRepository {
        private val comments = ConcurrentHashMap<Long, String>()

        @Volatile
        override var pendingKnownIds: Set<Long>? = null

        @Volatile
        override var surveyDraft: AiSurveyDraft? = null

        override suspend fun getUsage(): AiRoutineUsage =
            apiCall({ service.getUsage() }) { it.data }.let { usage ->
                AiRoutineUsage(
                    remainingCount = usage.remainingCount,
                    resetsAt = OffsetDateTime.parse(usage.resetsAt),
                    recommendationIds = usage.recommendations.map { it.recommendationId }.toSet(),
                )
            }

        override suspend fun recommend(
            survey: AiRoutineSurvey,
            knownIds: Set<Long>,
        ): AiRecommendOutcome {
            val request = survey.toRequest(latestWeightKg())
            val failure =
                try {
                    val response = apiCall({ service.recommend(request) }) { it.data }
                    response.comment?.let { comments[response.recommendationId] = it }
                    return AiRecommendOutcome.Success(response.recommendationId, response.remainingCount)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ApiException) {
                    e
                }
            if (failure.code == LIMIT_EXCEEDED) return AiRecommendOutcome.LimitExceeded(orNull { getUsage().resetsAt })
            if (failure.status == BAD_REQUEST) return AiRecommendOutcome.Invalid
            // 서버는 만들었는데 응답만 잃었을 수 있다. 자동 재시도 대신 보내기 전에 없던 추천을 찾는다(플랜 결정 4)
            val checked =
                try {
                    findNewRecommendation(knownIds)?.let { return it }
                    true
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    false
                }
            return when {
                failure.code == IN_PROGRESS -> AiRecommendOutcome.InProgress
                // 503은 서버가 만들지 않았다고 답한 것이다. 연결 끊김·504는 서버가 아직 만들고 있을 수 있다
                else -> AiRecommendOutcome.Failed(notCounted = checked && failure.code == UNAVAILABLE)
            }
        }

        override suspend fun findNewRecommendation(knownIds: Set<Long>): AiRecommendOutcome.Success? {
            val usage = apiCall({ service.getUsage() }) { it.data }
            // 목록은 받은 순서다(계약). 새 것이 여럿이면 마지막이 가장 최근이다
            val newest = usage.recommendations.map { it.recommendationId }.lastOrNull { it !in knownIds }
            return newest?.let { AiRecommendOutcome.Success(it, usage.remainingCount) }
        }

        override suspend fun getRecommendation(id: Long): AiRecommendation =
            apiCall({ service.getRecommendation(id) }) { it.data }.toModel()

        override suspend fun saveRoutines(
            id: Long,
            choices: List<RecommendedRoutineChoice>,
        ): Boolean {
            val request =
                RoutineRecommendationSaveRequest(
                    choices.map { routine ->
                        RecommendedRoutineSaveRequest(
                            key = routine.key,
                            exercises =
                                routine.exercises.map {
                                    RecommendedExerciseSaveRequest(
                                        slot = it.slot,
                                        exerciseId = it.exerciseId,
                                    )
                                },
                        )
                    },
                )
            apiCall({ service.saveRoutines(id, request) }) { it.data }
            // 사본 반영은 루틴 Repository의 세대 규칙을 그대로 쓰려고 전체를 다시 받는다
            return orNull { routineRepository.refreshRoutines() } != null
        }

        /** 체중 기록이 없어 시작 체중으로 대신한 값(recordedOn null)이나 실패면 보내지 않는다. 서버가 시작 체중을 쓴다(플랜 결정 5) */
        private suspend fun latestWeightKg(): BigDecimal? =
            orNull {
                apiCall({ coachingService.getLatestWeightRecord() }) { it.data }
                    .takeIf { it.recordedOn != null }
                    ?.weightKg
            }

        private fun AiRoutineRecommendationResponse.toModel() =
            AiRecommendation(
                id = recommendationId,
                needsMedicalNotice = needsMedicalNotice,
                comment = comment ?: comments[recommendationId],
                remainingCount = remainingCount,
                routines = routines.map { it.toRecommendedRoutine() },
            )

        private companion object {
            const val LIMIT_EXCEEDED = "WORKOUT_AI_RECOMMENDATION_LIMIT_EXCEEDED"
            const val IN_PROGRESS = "WORKOUT_AI_RECOMMENDATION_IN_PROGRESS"
            const val UNAVAILABLE = "WORKOUT_AI_RECOMMENDATION_UNAVAILABLE"
            const val BAD_REQUEST = 400
        }
    }

/** 실패를 null로 바꾼다. 취소는 그대로 던진다 */
private suspend fun <T> orNull(block: suspend () -> T): T? =
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

/** 이름이 계약 값과 같으므로 `valueOf`로 옮긴다. 메모는 그 항목이 CUSTOM일 때만, 공백을 뺀 값으로 보낸다 */
private fun AiRoutineSurvey.toRequest(weightKg: BigDecimal?) =
    AiRoutineRecommendationRequest(
        timesPerWeek = timesPerWeek,
        style = AiRoutineRecommendationRequest.Style.valueOf(style.name),
        goal = AiRoutineRecommendationRequest.Goal.valueOf(goal.name),
        sessionLength = AiRoutineRecommendationRequest.SessionLength.valueOf(sessionLength.name),
        experience = AiRoutineRecommendationRequest.Experience.valueOf(experience.name),
        goalNote = goalNote.trimServerBlank().takeIf { goal == AiGoal.CUSTOM && it.isNotEmpty() },
        focusBodyParts = focusBodyParts.sorted().map { AiRoutineRecommendationRequest.FocusBodyParts.valueOf(it.name) },
        excludedBodyParts = excludedBodyParts.sorted().map { AiRoutineRecommendationRequest.ExcludedBodyParts.valueOf(it.name) },
        discomfortAreas = discomfortAreas.sorted().map { AiRoutineRecommendationRequest.DiscomfortAreas.valueOf(it.name) },
        discomfortNote = discomfortNote.trimServerBlank().takeIf { DiscomfortArea.CUSTOM in discomfortAreas && it.isNotEmpty() },
        freeText = freeText.trimServerBlank().ifEmpty { null },
        weightKg = weightKg,
    )
