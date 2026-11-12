package com.nyamnyam.feature.member.ui.my

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.member.data.model.ActivityLevel
import com.nyamnyam.feature.member.data.model.Gender
import com.nyamnyam.feature.member.data.model.HealthGoal
import com.nyamnyam.feature.member.data.model.MemberProfile
import com.nyamnyam.feature.member.data.model.ProfileAvatar
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal
import java.time.LocalDate

/** 마이 화면의 탈퇴 입구(플랜 S15P31E101-286 설계 결정 1). 무상태 [MyScreen]을 Robolectric으로 그린다. */
@RunWith(RobolectricTestRunner::class)
class MyScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    /** S15P31E101-654. 마이가 탭에서 빠져 쌓이는 화면이 됐다. 뒤로가기가 있어야 나갈 수 있다 */
    @Test
    fun backArrowShowsOnlyWhenGiven() {
        var back = 0
        composeRule.setContent {
            GTheme {
                GMyScreen(
                    uiState = MyUiState(status = MyStatus.READY, profile = PROFILE),
                    versionName = "0.1.0",
                    actions = MyActions(),
                    onBack = { back++ },
                )
            }
        }
        composeRule.onNodeWithContentDescription("뒤로").assertExists().performClick()
        assertEquals(1, back)
    }

    /** S15P31E101-333 플랜 T5. 하루 목표가 있으면 값을, 없으면 줄표와 "아직 준비 중이에요"를 보인다 */
    @Test
    fun dailyTargetShownOrDash() {
        var state by mutableStateOf(MyUiState(status = MyStatus.READY, profile = PROFILE, dailyTargetKcal = 1850))
        composeRule.setContent {
            KkugiTheme {
                MyScreen(uiState = state, versionName = "0.1.0", actions = MyActions())
            }
        }

        composeRule.onNodeWithText("1,850kcal", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithContentDescription("하루 목표, 1,850킬로칼로리").assertExists()

        state = state.copy(dailyTargetKcal = null)

        composeRule.onNodeWithContentDescription("하루 목표, 아직 준비 중이에요").assertExists()
        composeRule.onNodeWithText("1,850kcal", useUnmergedTree = true).assertDoesNotExist()
    }

    /** 플랜 T21. "탈퇴하기"를 누르면 탈퇴 화면으로 가는 콜백을 한 번 부른다. 프로필을 읽지 못했어도 입구는 있다 */
    @Test
    fun withdrawalEntryOpensWithdrawal() {
        var opened = 0
        composeRule.setContent {
            KkugiTheme {
                MyScreen(
                    uiState = MyUiState(status = MyStatus.LOAD_FAILED),
                    versionName = "0.1.0",
                    actions = MyActions(onWithdraw = { opened++ }),
                )
            }
        }

        composeRule.onNodeWithText(MyTexts.WITHDRAW).performScrollTo().performClick()

        assertEquals(1, opened)
    }

    /** S15P31E101-337 리뷰 F2. 그림 8종이 서로 다른 그림 파일과 서로 다른 이름을 쓴다 */
    @Test
    fun everyAvatarHasOwnDrawableAndName() {
        assertEquals(
            ProfileAvatar.entries.size,
            ProfileAvatar.entries
                .map(::avatarDrawable)
                .toSet()
                .size,
        )
        assertEquals(
            ProfileAvatar.entries.size,
            ProfileAvatar.entries
                .map(MyTexts::avatarName)
                .toSet()
                .size,
        )
    }

    /** S15P31E101-337 플랜 T11. 회원이 고른 그림을 보인다 */
    @Test
    fun showsChosenAvatar() {
        composeRule.setContent {
            KkugiTheme {
                MyScreen(
                    uiState = MyUiState(status = MyStatus.READY, profile = PROFILE.copy(avatar = ProfileAvatar.SMILE)),
                    versionName = "0.1.0",
                    actions = MyActions(),
                )
            }
        }

        composeRule.onNodeWithContentDescription(MyTexts.avatarName(ProfileAvatar.SMILE)).assertExists()
    }

    private companion object {
        val PROFILE =
            MemberProfile(
                nickname = "지현",
                healthGoal = HealthGoal.LOSE,
                gender = Gender.FEMALE,
                birthDate = LocalDate.of(1998, 3, 14),
                heightCm = BigDecimal("163.00"),
                startWeightKg = BigDecimal("61.40"),
                activityLevel = ActivityLevel.MODERATE,
            )
    }
}
