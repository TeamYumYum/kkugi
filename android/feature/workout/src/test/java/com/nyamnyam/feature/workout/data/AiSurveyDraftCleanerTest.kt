package com.nyamnyam.feature.workout.data

import com.nyamnyam.feature.workout.data.model.AiStyle
import com.nyamnyam.feature.workout.data.model.AiSurveyDraft
import com.nyamnyam.feature.workout.data.model.Experience
import com.nyamnyam.feature.workout.data.model.SessionLength
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertNull
import org.junit.Test

/** 플랜 S15P31E101-735 T5. 로그아웃·만료·탈퇴 때 다음 회원에게 앞 회원의 설문 초안이 남지 않는다 */
class AiSurveyDraftCleanerTest {
    private val repository = FakeAiRoutineRecommendationRepository()

    @Test
    fun `로그아웃하면_초안을_지운다`() =
        runTest {
            repository.surveyDraft = draft()

            AiSurveyDraftCleaner(repository).clearOnSignOut()

            assertNull(repository.surveyDraft)
        }

    @Test
    fun `탈퇴하면_초안을_지운다`() =
        runTest {
            repository.surveyDraft = draft()

            AiSurveyDraftCleaner(repository).clear(memberId = 1)

            assertNull(repository.surveyDraft)
        }

    private fun draft() =
        AiSurveyDraft(
            timesPerWeek = 3,
            style = AiStyle.ANY,
            goal = null,
            goalNote = "",
            focus = emptySet(),
            excluded = emptySet(),
            discomfort = emptySet(),
            discomfortNote = "",
            sessionLength = SessionLength.FROM_45_TO_60,
            experience = Experience.NONE,
            freeText = "",
        )
}
