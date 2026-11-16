package com.nyamnyam.feature.workout.data

import com.nyamnyam.feature.workout.data.model.AiRecommendOutcome
import com.nyamnyam.feature.workout.data.model.AiRecommendation
import com.nyamnyam.feature.workout.data.model.AiRoutineSurvey
import com.nyamnyam.feature.workout.data.model.AiRoutineUsage
import com.nyamnyam.feature.workout.data.model.AiSurveyDraft
import com.nyamnyam.feature.workout.data.model.RecommendedRoutineChoice
import java.time.OffsetDateTime

/**
 * ViewModel 테스트용 AI 추천 Repository 대역(S15P31E101-575).
 * [newRecommendation]은 보내기 전에 없던 추천으로 사용 현황에 나타날 결과다. [usageError]면 사용 현황을 읽지 못한다
 */
class FakeAiRoutineRecommendationRepository(
    var usage: AiRoutineUsage? = AiRoutineUsage(4, OffsetDateTime.parse("2026-11-16T00:00:00+09:00"), setOf(3L)),
    var outcome: AiRecommendOutcome = AiRecommendOutcome.Failed(notCounted = true),
    var recommendation: AiRecommendation? = null,
    var saveError: Exception? = null,
) : AiRoutineRecommendationRepository {
    override var pendingKnownIds: Set<Long>? = null
    override var surveyDraft: AiSurveyDraft? = null
    var newRecommendation: AiRecommendOutcome.Success? = null
    val surveys = mutableListOf<AiRoutineSurvey>()
    val sentKnownIds = mutableListOf<Set<Long>>()
    val findCalls = mutableListOf<Set<Long>>()
    val saves = mutableListOf<Pair<Long, List<RecommendedRoutineChoice>>>()

    override suspend fun getUsage(): AiRoutineUsage = usage ?: throw IllegalStateException("사용 현황 실패")

    override suspend fun recommend(
        survey: AiRoutineSurvey,
        knownIds: Set<Long>,
    ): AiRecommendOutcome {
        surveys += survey
        sentKnownIds += knownIds
        return outcome
    }

    override suspend fun findNewRecommendation(knownIds: Set<Long>): AiRecommendOutcome.Success? {
        findCalls += knownIds
        if (usage == null) throw IllegalStateException("사용 현황 실패")
        return newRecommendation
    }

    override suspend fun getRecommendation(id: Long): AiRecommendation = recommendation ?: error("추천 응답 미설정")

    override suspend fun saveRoutines(
        id: Long,
        choices: List<RecommendedRoutineChoice>,
    ): Boolean {
        saves += id to choices
        saveError?.let { throw it }
        return true
    }
}
