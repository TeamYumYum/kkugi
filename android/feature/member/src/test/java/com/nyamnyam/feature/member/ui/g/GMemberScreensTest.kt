package com.nyamnyam.feature.member.ui.g

import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.member.data.model.ActivityLevel
import com.nyamnyam.feature.member.data.model.BirthDateError
import com.nyamnyam.feature.member.data.model.Gender
import com.nyamnyam.feature.member.data.model.HealthGoal
import com.nyamnyam.feature.member.data.model.MemberProfile
import com.nyamnyam.feature.member.data.model.NicknameError
import com.nyamnyam.feature.member.data.model.ProfileAvatar
import com.nyamnyam.feature.member.data.model.SocialProvider
import com.nyamnyam.feature.member.ui.login.GLoginScreen
import com.nyamnyam.feature.member.ui.login.LoginUiState
import com.nyamnyam.feature.member.ui.my.GMyScreen
import com.nyamnyam.feature.member.ui.my.MyActions
import com.nyamnyam.feature.member.ui.my.MyStatus
import com.nyamnyam.feature.member.ui.my.MyUiState
import com.nyamnyam.feature.member.ui.onboarding.GOnboardingScreen
import com.nyamnyam.feature.member.ui.onboarding.OnboardingActions
import com.nyamnyam.feature.member.ui.onboarding.OnboardingErrors
import com.nyamnyam.feature.member.ui.onboarding.OnboardingStep
import com.nyamnyam.feature.member.ui.onboarding.OnboardingUiState
import com.nyamnyam.feature.member.ui.profile.GProfileScreen
import com.nyamnyam.feature.member.ui.profile.ProfileActions
import com.nyamnyam.feature.member.ui.profile.ProfileErrors
import com.nyamnyam.feature.member.ui.profile.ProfileForm
import com.nyamnyam.feature.member.ui.profile.ProfileStatus
import com.nyamnyam.feature.member.ui.profile.ProfileUiState
import com.nyamnyam.feature.member.ui.withdrawal.GWithdrawalScreen
import com.nyamnyam.feature.member.ui.withdrawal.WithdrawalActions
import com.nyamnyam.feature.member.ui.withdrawal.WithdrawalTexts
import com.nyamnyam.feature.member.ui.withdrawal.WithdrawalUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.LocalDate

/** 360dp 폭과 1.3배 글씨에서 실제 값·콜백·오류를 확인한다. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
class GMemberScreensTest {
    @get:Rule
    val compose = createComposeRule()

    private fun content(body: @Composable () -> Unit) {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.3f)) {
                GTheme { body() }
            }
        }
    }

    @Test
    fun badgesAndSettingsRemainWithoutUnsupportedRows() {
        var badges = 0
        content {
            GMyScreen(
                MyUiState(status = MyStatus.LOAD_FAILED),
                "1.0",
                MyActions(),
                onOpenBadges = { badges++ },
            )
        }
        compose.onNodeWithText("뱃지 모음").performScrollTo().performClick()
        assertEquals(1, badges)
        compose.onNodeWithText("알림 설정").performScrollTo().performClick()
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity.action)
        compose.onNodeWithText("Health Connect", substring = true).assertDoesNotExist()
        compose.onNodeWithText("워치", substring = true).assertDoesNotExist()
        compose.onNodeWithText("주간 리포트").assertDoesNotExist()
    }

    /** S15P31E101-604. 내 정보의 세 줄은 값 하나씩을 보이고 서로 다른 화면으로 간다. 목표 칼로리는 프로필 수정으로 가지 않는다 */
    @Test
    fun myInfoRowsOpenDifferentScreens() {
        val opened = mutableListOf<String>()
        content {
            GMyScreen(
                MyUiState(
                    status = MyStatus.READY,
                    profile =
                        MemberProfile(
                            nickname = "지현",
                            healthGoal = HealthGoal.LOSE,
                            gender = Gender.FEMALE,
                            birthDate = LocalDate.of(1998, 3, 14),
                            heightCm = BigDecimal("163.00"),
                            startWeightKg = BigDecimal("61.40"),
                            activityLevel = ActivityLevel.MODERATE,
                        ),
                    latestWeightKg = BigDecimal("59.20"),
                    dailyTargetKcal = 1488,
                ),
                "1.0",
                MyActions(
                    onEditProfile = { opened += "profile" },
                    onOpenWeightRecords = { opened += "weight" },
                    onOpenTargetCalorie = { opened += "target" },
                ),
            )
        }
        compose.onNodeWithText("1,488kcal").performScrollTo().performClick()
        compose.onNodeWithText("163cm").performScrollTo().performClick()
        compose.onNodeWithText("59.2kg").performScrollTo().performClick()
        assertEquals(listOf("target", "profile", "weight"), opened)
        // 몸무게는 체중 기록 줄에만 나온다
        compose.onNodeWithText("163cm · 59.2kg").assertDoesNotExist()
    }

    @Test
    fun allEditableFieldsAndWeightEntry() {
        var weightOpened = 0
        var selected: ProfileAvatar? = null
        content {
            GProfileScreen(
                ProfileUiState(
                    status = ProfileStatus.READY,
                    form = ProfileForm("튼튼이", HealthGoal.LOSE, Gender.FEMALE, "19980314", "163", ActivityLevel.MODERATE),
                    avatar = ProfileAvatar.SMILE,
                ),
                ProfileActions(onAvatarSelect = { selected = it }),
                latestWeightKg = BigDecimal("59.2"),
                onOpenWeightRecords = { weightOpened++ },
            )
        }
        compose.onNodeWithContentDescription("웃는 꾸기").assertExists()
        compose.onNodeWithContentDescription("닉네임").performScrollTo().assertIsDisplayed()
        compose.onNode(hasText("생년월일") and hasClickAction()).performScrollTo().performClick()
        compose.onNodeWithContentDescription("생년월일").assertIsDisplayed()
        compose.onNodeWithText("확인").performClick()
        compose.onNodeWithText("여성").performScrollTo().assertIsDisplayed()
        compose.onNode(hasText("키") and hasClickAction()).performScrollTo().assertIsDisplayed()
        compose.onNode(hasText("몸무게") and hasClickAction()).performScrollTo().performClick()
        assertEquals(1, weightOpened)
        compose.onNodeWithText("59.2kg", useUnmergedTree = true).assertExists()
        compose.onNode(hasText("평소 활동량") and hasClickAction()).performScrollTo().performClick()
        compose.onNodeWithText("매우 활동적이에요").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("매우 활동적이에요").performScrollTo().performClick()
        compose.onNodeWithText("프로필 그림 바꾸기").performScrollTo().performClick()
        compose.onNodeWithText("윙크하는 꾸기").performScrollTo().performClick()
        assertEquals(ProfileAvatar.WINK, selected)
    }

    /** 화면 위쪽 닉네임이 보이지 않는 채 저장했다가 입력 오류가 나면, 그 칸을 보이게 하고 초점을 옮긴다(리뷰 F2) */
    @Test
    fun saveErrorScrollsToAndFocusesFirstInvalidField() {
        val form = ProfileForm("튼", HealthGoal.LOSE, Gender.FEMALE, "19980314", "163", ActivityLevel.MODERATE)
        var state by mutableStateOf(ProfileUiState(status = ProfileStatus.READY, form = form))
        content {
            GProfileScreen(
                state,
                ProfileActions(onSave = { state = state.copy(errors = ProfileErrors(nickname = NicknameError.TOO_SHORT)) }),
            )
        }
        compose.onNode(hasText("평소 활동량") and hasClickAction()).performScrollTo()
        compose.onNodeWithText("저장").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("닉네임").assertIsDisplayed().assertIsFocused()
    }

    @Test
    fun confirmationAndRetentionPolicy() {
        var state by mutableStateOf(WithdrawalUiState())
        var confirms = 0
        content {
            GWithdrawalScreen(
                state,
                WithdrawalActions(
                    onWithdraw = { state = state.copy(confirming = true) },
                    onConfirm = { confirms++ },
                    onDismissConfirm = { state = state.copy(confirming = false) },
                ),
            )
        }
        compose.onNode(hasText(WithdrawalTexts.WITHDRAW) and hasClickAction()).assertIsNotEnabled()
        compose.onNodeWithText(WithdrawalTexts.KEPT_BODY).performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("되돌릴 수 없다는 걸 확인했어요").performScrollTo().performClick()
        compose.onNode(hasText(WithdrawalTexts.WITHDRAW) and hasClickAction()).performClick()
        assertEquals(0, confirms)
        compose.onNodeWithText(WithdrawalTexts.KEEP_USING).performClick()
        assertEquals(0, confirms)
        compose.onNode(hasText(WithdrawalTexts.WITHDRAW) and hasClickAction()).performClick()
        compose.onNode(hasText(WithdrawalTexts.CONFIRM) and hasAnyAncestor(isDialog()) and hasClickAction()).performClick()
        assertEquals(1, confirms)
    }

    @Test
    fun loginCallbacksAndBusyState() {
        var state by mutableStateOf(LoginUiState())
        var kakao = 0
        var google = 0
        content { GLoginScreen(state, { kakao++ }, { google++ }, { _, _ -> }) }
        compose.onNodeWithText("카카오로 시작하기").performClick()
        compose.onNodeWithText("Google로 시작하기").performClick()
        assertEquals(1, kakao)
        assertEquals(1, google)
        state = state.copy(signingIn = SocialProvider.KAKAO)
        compose.onNodeWithText("로그인하는 중").assertIsNotEnabled()
        compose.onNodeWithText("Google로 시작하기").assertIsNotEnabled()
    }

    @Test
    fun bodyRetainsDateAndActivityErrorsAtLargeFont() {
        var state by mutableStateOf(
            OnboardingUiState(
                step = OnboardingStep.BODY,
                birthDate = "20990101",
                errors =
                    OnboardingErrors(
                        birthDate = BirthDateError.FUTURE,
                        activityLevelMissing = true,
                        nickname = NicknameError.INVALID_CHARACTER,
                    ),
            ),
        )
        content {
            GOnboardingScreen(
                state,
                OnboardingActions(onNicknameChange = { state = state.copy(nickname = it, errors = state.errors.copy(nickname = null)) }),
            )
        }
        compose.onNodeWithText("오늘 이후 날짜는 입력할 수 없어요").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("하루 활동량을 골라 주세요").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("완료").assertIsDisplayed()
        compose.onNodeWithContentDescription("닉네임").performScrollTo().performTextReplacement("새이름")
        compose.onNodeWithContentDescription("닉네임").assertExists()
        assertEquals("새이름", state.nickname)
    }
}
