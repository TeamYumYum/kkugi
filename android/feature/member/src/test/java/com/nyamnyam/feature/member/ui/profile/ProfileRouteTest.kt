package com.nyamnyam.feature.member.ui.profile

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.SavedStateHandle
import com.nyamnyam.feature.member.data.FakeMemberRepository
import com.nyamnyam.feature.member.data.model.ActivityLevel
import com.nyamnyam.feature.member.data.model.Gender
import com.nyamnyam.feature.member.data.model.HealthGoal
import com.nyamnyam.feature.member.data.model.MemberProfile
import com.nyamnyam.feature.member.data.model.ProfileLoadResult
import com.nyamnyam.feature.member.data.model.ProfileUpdateResult
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.LocalDate

/**
 * 프로필 Route의 저장 뒤 이동(S15P31E101-682). 저장에 성공하면 이전 화면(마이)으로 돌아가고,
 * 저장이 실패하거나 닉네임 규칙에 어긋나면 화면에 머문다. ViewModel은 가짜 저장소로 직접 만든다(ADR-06).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
class ProfileRouteTest {
    @get:Rule
    val compose = createComposeRule()

    private var backs = 0

    private fun open(vararg updates: ProfileUpdateResult): FakeMemberRepository {
        val repository =
            FakeMemberRepository(
                profileLoadResults = listOf(ProfileLoadResult.Loaded(PROFILE)),
                profileUpdateResults = updates.toList(),
            )
        val viewModel = ProfileViewModel(repository, SavedStateHandle(), { LocalDate.of(2026, 11, 13) })
        compose.setContent {
            ProfileRoute(
                onBack = { backs++ },
                onLoginRequired = {},
                onOnboardingRequired = {},
                viewModel = viewModel,
            )
        }
        return repository
    }

    private fun saveNickname(nickname: String) {
        compose.onNodeWithContentDescription("닉네임").performScrollTo().performTextReplacement(nickname)
        // 저장 단추는 스크롤 밖 아래 띠에 고정되어 있다
        compose.onNodeWithText("저장").performClick()
        compose.waitForIdle()
    }

    @Test
    fun savedProfileGoesBack() {
        val repository = open(ProfileUpdateResult.Updated(PROFILE.copy(nickname = "튼튼이2")))

        saveNickname("튼튼이2")

        assertEquals(1, repository.updatedProfiles.size)
        assertEquals(1, backs)
    }

    @Test
    fun failedSaveStaysAndOffersRetry() {
        open(ProfileUpdateResult.Failure)

        saveNickname("튼튼이2")

        assertEquals(0, backs)
        compose.onNodeWithText(ProfileTexts.SAVE_FAILED).assertExists()
    }

    @Test
    fun nicknameRuleViolationStays() {
        val repository = open(ProfileUpdateResult.Updated(PROFILE))

        saveNickname("튼")

        assertEquals(0, repository.updatedProfiles.size)
        assertEquals(0, backs)
    }

    private companion object {
        val PROFILE =
            MemberProfile(
                nickname = "튼튼이",
                healthGoal = HealthGoal.LOSE,
                gender = Gender.FEMALE,
                birthDate = LocalDate.of(1998, 3, 14),
                heightCm = BigDecimal("163.00"),
                startWeightKg = BigDecimal("61.40"),
                activityLevel = ActivityLevel.MODERATE,
            )
    }
}
