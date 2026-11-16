package com.nyamnyam.feature.member.ui.g

import android.provider.Settings
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.member.data.model.ActivityLevel
import com.nyamnyam.feature.member.data.model.BirthDateError
import com.nyamnyam.feature.member.data.model.Gender
import com.nyamnyam.feature.member.data.model.HealthGoal
import com.nyamnyam.feature.member.data.model.MeasureError
import com.nyamnyam.feature.member.data.model.MemberProfile
import com.nyamnyam.feature.member.data.model.NicknameError
import com.nyamnyam.feature.member.data.model.ProfileAvatar
import com.nyamnyam.feature.member.data.model.SocialProvider
import com.nyamnyam.feature.member.ui.login.GLoginScreen
import com.nyamnyam.feature.member.ui.login.GReviewLoginFields
import com.nyamnyam.feature.member.ui.login.LoginTexts
import com.nyamnyam.feature.member.ui.login.LoginUiState
import com.nyamnyam.feature.member.ui.login.REVIEW_ID_FIELD_TAG
import com.nyamnyam.feature.member.ui.my.GMyScreen
import com.nyamnyam.feature.member.ui.my.MyActions
import com.nyamnyam.feature.member.ui.my.MyStatus
import com.nyamnyam.feature.member.ui.my.MyTexts
import com.nyamnyam.feature.member.ui.my.MyUiState
import com.nyamnyam.feature.member.ui.onboarding.GOnboardingScreen
import com.nyamnyam.feature.member.ui.onboarding.OnboardingActions
import com.nyamnyam.feature.member.ui.onboarding.OnboardingErrors
import com.nyamnyam.feature.member.ui.onboarding.OnboardingStep
import com.nyamnyam.feature.member.ui.onboarding.OnboardingUiState
import com.nyamnyam.feature.member.ui.profile.GProfileScreen
import com.nyamnyam.feature.member.ui.profile.ProfileActions
import com.nyamnyam.feature.member.ui.profile.ProfileErrors
import com.nyamnyam.feature.member.ui.profile.ProfileExit
import com.nyamnyam.feature.member.ui.profile.ProfileForm
import com.nyamnyam.feature.member.ui.profile.ProfileSection
import com.nyamnyam.feature.member.ui.profile.ProfileStatus
import com.nyamnyam.feature.member.ui.profile.ProfileTexts
import com.nyamnyam.feature.member.ui.profile.ProfileUiState
import com.nyamnyam.feature.member.ui.withdrawal.GWithdrawalScreen
import com.nyamnyam.feature.member.ui.withdrawal.WithdrawalActions
import com.nyamnyam.feature.member.ui.withdrawal.WithdrawalTexts
import com.nyamnyam.feature.member.ui.withdrawal.WithdrawalUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
        var logouts = 0
        var withdrawals = 0
        content {
            GMyScreen(
                MyUiState(status = MyStatus.LOAD_FAILED),
                "1.0",
                MyActions(onLogout = { logouts++ }, onWithdraw = { withdrawals++ }),
                onOpenBadges = { badges++ },
            )
        }
        compose.onNodeWithText("배지 모음").performScrollTo().performClick()
        assertEquals(1, badges)
        // 영양 채팅 입구는 마이에 두지 않는다. 채팅은 홈에서 연다(S15P31E101-682, 화면 설계 2 Y1′)
        compose.onNodeWithText("꾸기에게 묻기").assertDoesNotExist()
        compose.onNodeWithText("알림 설정").performScrollTo().performClick()
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity.action)
        // 로그아웃은 확인 대화상자를 거치고, 탈퇴 입구는 안내 화면으로 간다(S15P31E101-624 D7, S15P31E101-701)
        compose.onNodeWithText("로그아웃").performScrollTo().performClick()
        assertEquals(0, logouts)
        compose.onNodeWithText(MyTexts.LOGOUT_CONFIRM_TITLE).assertIsDisplayed()
        compose.onNode(hasText(MyTexts.LOGOUT_CONFIRM) and hasAnyAncestor(isDialog())).performClick()
        assertEquals(1, logouts)
        compose.onNodeWithText("탈퇴하기").performScrollTo().performClick()
        assertEquals(1, withdrawals)
        compose.onNodeWithText("Health Connect", substring = true).assertDoesNotExist()
        compose.onNodeWithText("워치", substring = true).assertDoesNotExist()
        compose.onNodeWithText("주간 리포트").assertDoesNotExist()
    }

    /** S15P31E101-701. 로그아웃 확인에서 취소하면 로그아웃하지 않고 대화상자만 닫힌다 */
    @Test
    fun logoutCancelKeepsSession() {
        var logouts = 0
        content { GMyScreen(MyUiState(status = MyStatus.LOAD_FAILED), "1.0", MyActions(onLogout = { logouts++ })) }
        compose.onNodeWithText("로그아웃").performScrollTo().performClick()
        compose.onNodeWithText(MyTexts.LOGOUT_CANCEL).performClick()
        compose.waitForIdle()
        assertEquals(0, logouts)
        compose.onNodeWithText(MyTexts.LOGOUT_CONFIRM_TITLE).assertDoesNotExist()
        compose.onNodeWithText("로그아웃").assertIsDisplayed()
    }

    private val profile =
        MemberProfile(
            nickname = "지현",
            healthGoal = HealthGoal.LOSE,
            gender = Gender.FEMALE,
            birthDate = LocalDate.of(1998, 3, 14),
            heightCm = BigDecimal("163.00"),
            startWeightKg = BigDecimal("61.40"),
            activityLevel = ActivityLevel.MODERATE,
        )

    /**
     * S15P31E101-624. 머리 카드, 하루 목표 타일, 체중 타일, 목표·신체 정보 카드는 서로 다른 화면으로 간다.
     * 전에는 프로필 카드와 신체 정보 줄이 같은 프로필 수정으로 갔다
     */
    @Test
    fun myCardsOpenDifferentScreens() {
        val opened = mutableListOf<String>()
        content {
            GMyScreen(
                MyUiState(status = MyStatus.READY, profile = profile, latestWeightKg = BigDecimal("59.20"), dailyTargetKcal = 1488),
                "1.0",
                MyActions(
                    onEditProfile = { opened += "profile" },
                    onOpenWeightRecords = { opened += "weight" },
                    onOpenTargetCalorie = { opened += "target" },
                    onEditBody = { opened += "body" },
                ),
                today = LocalDate.of(2026, 11, 10),
            )
        }
        compose.onNodeWithText("지현").performScrollTo().performClick()
        compose.onNodeWithText("1,488").performScrollTo().performClick()
        compose.onNodeWithText("59.2").performScrollTo().performClick()
        compose.onNodeWithText("163cm").performScrollTo().performClick()
        assertEquals(listOf("profile", "target", "weight", "body"), opened)
        // 건강 목표는 고치는 곳과 같은 카드에 있고, 변화는 시작 체중 기준이다
        compose.onNodeWithText("체중 감량").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("만 28세").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("−2.2kg").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("가입 때보다 2.2킬로그램 줄었어요").assertExists()
        // 변화의 기준을 값으로 보인다. "시작"이라고만 쓰면 언제인지 알 수 없었다(D9)
        compose.onNodeWithText("가입 때 61.4kg").performScrollTo().assertIsDisplayed()
    }

    /** 값을 읽지 못했으면 줄표를 보이고 화면 읽기는 문장으로 읽는다. 변화 줄은 그리지 않는다 */
    @Test
    fun myTilesWithoutValues() {
        content {
            GMyScreen(MyUiState(status = MyStatus.READY, profile = profile), "1.0", MyActions(), today = LocalDate.of(2026, 11, 10))
        }
        compose.onNodeWithContentDescription("아직 준비 중이에요").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("몸무게를 불러오지 못했어요").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("가입 때", substring = true).assertDoesNotExist()
    }

    /** 시작 체중과 같으면 기준 줄 없이 같다고만 쓴다 */
    @Test
    fun myWeightSameAsStart() {
        content {
            GMyScreen(
                MyUiState(status = MyStatus.READY, profile = profile, latestWeightKg = BigDecimal("61.40")),
                "1.0",
                MyActions(),
                today = LocalDate.of(2026, 11, 10),
            )
        }
        compose.onNodeWithText("가입 때와 같아요").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("가입 때 61.4kg").assertDoesNotExist()
    }

    /** 알림 줄은 기기 설정으로 나간다는 것과 지금 상태를 함께 쓴다(D9) */
    @Test
    fun notificationRowShowsDeviceState() {
        var enabled by mutableStateOf<Boolean?>(false)
        content {
            GMyScreen(MyUiState(status = MyStatus.READY, profile = profile), "1.0", MyActions(), notificationsEnabled = enabled)
        }
        compose.onNodeWithText("기기 설정 · 꺼짐").performScrollTo().assertIsDisplayed()
        enabled = true
        compose.onNodeWithText("기기 설정 · 켜짐").performScrollTo().assertIsDisplayed()
        enabled = null
        compose.onNodeWithText("기기 설정").performScrollTo().assertIsDisplayed()
    }

    /** 배지 자리를 꽂으면 "배지 모음" 줄 대신 그 자리를 그린다 */
    @Test
    fun badgeShelfSlotReplacesBadgeRow() {
        content {
            GMyScreen(MyUiState(status = MyStatus.READY, profile = profile), "1.0", MyActions(), badgeShelf = { _, _ -> GText("선반 자리") })
        }
        compose.onNodeWithText("선반 자리").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("배지 모음").assertDoesNotExist()
    }

    /** 로그아웃 중이거나 떠나는 중에는 배지 자리에도 잠금을 넘긴다. 다른 줄만 잠기고 선반은 눌렸다(리뷰 F2) */
    @Test
    fun badgeShelfSlotFollowsScreenLock() {
        var state by mutableStateOf(MyUiState(status = MyStatus.READY, profile = profile))
        val seen = mutableListOf<Boolean>()
        content {
            GMyScreen(state, "1.0", MyActions(), badgeShelf = { _, enabled -> SideEffect { seen += enabled } })
        }
        compose.waitForIdle()
        assertEquals(true, seen.last())
        state = state.copy(isLoggingOut = true)
        compose.waitForIdle()
        assertEquals(false, seen.last())
        state = state.copy(isLoggingOut = false, exit = ProfileExit.LOGIN)
        compose.waitForIdle()
        assertEquals(false, seen.last())
    }

    private val form = ProfileForm("튼튼이", HealthGoal.LOSE, Gender.FEMALE, "19980314", "163", ActivityLevel.MODERATE)

    /** S15P31E101-624 D5. 그림·닉네임 구역에는 신체 정보가 없다 */
    @Test
    fun identitySectionShowsOnlyAvatarAndNickname() {
        var selected: ProfileAvatar? = null
        content {
            GProfileScreen(
                ProfileUiState(status = ProfileStatus.READY, form = form, avatar = ProfileAvatar.SMILE),
                ProfileActions(onAvatarSelect = { selected = it }),
                ProfileSection.IDENTITY,
            )
        }
        compose.onNodeWithText("프로필 고치기").assertIsDisplayed()
        compose.onNodeWithContentDescription("웃는 꾸기").assertExists()
        compose.onNodeWithContentDescription("닉네임").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("생년월일").assertDoesNotExist()
        compose.onNodeWithText("건강 목표").assertDoesNotExist()
        compose.onNodeWithText("저장").assertIsDisplayed()
        compose.onNodeWithText("프로필 그림 바꾸기").performScrollTo().performClick()
        // 그림을 눌러 고른다. 이름 칩은 없다(D9)
        compose.onNodeWithText("윙크하는 꾸기").assertDoesNotExist()
        compose.onNodeWithContentDescription("윙크하는 꾸기").performScrollTo().performClick()
        assertEquals(ProfileAvatar.WINK, selected)
    }

    /** S15P31E101-630. 그림을 고르면 바로 사라지지 않고 시트가 내려가는 전환 뒤 닫힌다. 변경 요청은 한 번만 간다 */
    @Test
    fun avatarPickClosesSheetWithTransition() {
        val selected = mutableListOf<ProfileAvatar>()
        content {
            GProfileScreen(
                ProfileUiState(status = ProfileStatus.READY, form = form, avatar = ProfileAvatar.SMILE),
                ProfileActions(onAvatarSelect = { selected += it }),
                ProfileSection.IDENTITY,
            )
        }
        compose.onNodeWithText("프로필 그림 바꾸기").performScrollTo().performClick()
        compose.waitForIdle()
        val openTop = compose.onNodeWithText(ProfileTexts.AVATAR_SHEET_TITLE).getBoundsInRoot().top
        compose.mainClock.autoAdvance = false
        compose.onNodeWithContentDescription("윙크하는 꾸기").performScrollTo().performClick()
        compose.mainClock.advanceTimeBy(SHEET_HALF_MILLIS)
        // 전환 중에는 시트가 아직 있고, 열려 있던 자리보다 아래로 내려가 있다
        val closingTop = compose.onNodeWithText(ProfileTexts.AVATAR_SHEET_TITLE).getBoundsInRoot().top
        assertTrue(closingTop > openTop)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onNodeWithText(ProfileTexts.AVATAR_SHEET_TITLE).assertDoesNotExist()
        assertEquals(listOf(ProfileAvatar.WINK), selected)
    }

    /** 저장할 것이 없으면 저장 버튼이 꺼져 있고, 값을 바꾸면 켜진다(D9) */
    @Test
    fun saveEnabledOnlyWhenDirty() {
        var state by mutableStateOf(ProfileUiState(status = ProfileStatus.READY, form = form, savedForm = form))
        content {
            GProfileScreen(
                state,
                ProfileActions(onHealthGoalSelect = { state = state.copy(form = form.copy(healthGoal = it)) }),
                ProfileSection.BODY,
            )
        }
        compose.onNodeWithText("저장").assertIsNotEnabled()
        compose.onNodeWithText("지금 체중 유지").performScrollTo().performClick()
        compose.onNodeWithText("저장").assertIsEnabled()
    }

    /** 저장하지 않은 입력이 있으면 뒤로 가기 전에 묻는다. 계속 고치면 남고, 버리면 나간다(D9) */
    @Test
    fun backAsksBeforeDiscardingChanges() {
        var backs = 0
        content {
            GProfileScreen(
                ProfileUiState(status = ProfileStatus.READY, form = form.copy(nickname = "새이름"), savedForm = form),
                ProfileActions(onBack = { backs++ }),
                ProfileSection.IDENTITY,
            )
        }
        compose.onNodeWithContentDescription("뒤로").performClick()
        assertEquals(0, backs)
        compose.onNodeWithText("고친 내용을 버릴까요?").assertIsDisplayed()
        compose.onNodeWithText("계속 고치기").performClick()
        assertEquals(0, backs)
        compose.onNodeWithContentDescription("뒤로").performClick()
        compose.onNodeWithText("버리고 나가기").performClick()
        assertEquals(1, backs)
    }

    /** 시스템 뒤로도 같은 물음을 띄운다. 앱바 뒤로만 막으면 제스처로는 조용히 버려진다(리뷰 F4) */
    @Test
    fun systemBackAsksBeforeDiscardingChanges() {
        var backs = 0
        var dispatcher: OnBackPressedDispatcher? = null
        content {
            dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            GProfileScreen(
                ProfileUiState(status = ProfileStatus.READY, form = form.copy(nickname = "새이름"), savedForm = form),
                ProfileActions(onBack = { backs++ }),
                ProfileSection.IDENTITY,
            )
        }
        compose.runOnUiThread { dispatcher!!.onBackPressed() }
        compose.onNodeWithText("고친 내용을 버릴까요?").assertIsDisplayed()
        assertEquals(0, backs)
    }

    /** 저장 응답을 기다리는 동안에는 뒤로를 받기만 하고 묻지 않는다. 저장이 끝나 저장할 것이 없어지면 열려 있던 물음도 거둔다(리뷰 F3) */
    @Test
    fun backIsIgnoredWhileSavingAndPromptClosesWhenClean() {
        var backs = 0
        val dirty = ProfileUiState(status = ProfileStatus.READY, form = form.copy(nickname = "새이름"), savedForm = form)
        var state by mutableStateOf(dirty.copy(isSaving = true))
        content { GProfileScreen(state, ProfileActions(onBack = { backs++ }), ProfileSection.IDENTITY) }
        compose.onNodeWithContentDescription("뒤로").performClick()
        compose.onNodeWithText("고친 내용을 버릴까요?").assertDoesNotExist()
        assertEquals(0, backs)

        state = dirty
        compose.onNodeWithContentDescription("뒤로").performClick()
        compose.onNodeWithText("고친 내용을 버릴까요?").assertIsDisplayed()
        state = dirty.copy(form = form)
        compose.waitForIdle()
        compose.onNodeWithText("고친 내용을 버릴까요?").assertDoesNotExist()
    }

    /** S15P31E101-701. 나가기 확인은 루틴 편집과 같은 가운데 대화상자다. 아래에서 올라오는 시트가 아니다 */
    @Test
    fun leaveConfirmIsCenterDialog() {
        content {
            GProfileScreen(
                ProfileUiState(status = ProfileStatus.READY, form = form.copy(nickname = "새이름"), savedForm = form),
                ProfileActions(),
                ProfileSection.IDENTITY,
            )
        }
        compose.onNodeWithContentDescription("뒤로").performClick()
        compose.onNode(isDialog()).assertExists()
        compose.onNodeWithText("고친 내용을 버릴까요?").assertIsDisplayed()
        compose.onNodeWithText("버리고 나가기").assertIsDisplayed()
        compose.onNodeWithText("계속 고치기").assertIsDisplayed()
    }

    /** S15P31E101-701. 그림만 골라도 저장할 것이 있으므로 저장 버튼이 켜지고, 나갈 때 묻는다 */
    @Test
    fun pickedAvatarMakesSaveEnabledAndGuardsLeaving() {
        var backs = 0
        content {
            GProfileScreen(
                ProfileUiState(
                    status = ProfileStatus.READY,
                    form = form,
                    savedForm = form,
                    avatar = ProfileAvatar.WINK,
                    savedAvatar = ProfileAvatar.FRONT,
                ),
                ProfileActions(onBack = { backs++ }),
                ProfileSection.IDENTITY,
            )
        }
        compose.onNodeWithText("저장").assertIsEnabled()
        compose.onNodeWithContentDescription("뒤로").performClick()
        compose.onNodeWithText("고친 내용을 버릴까요?").assertIsDisplayed()
        assertEquals(0, backs)
        compose.onNodeWithText("버리고 나가기").performClick()
        assertEquals(1, backs)
    }

    /** S15P31E101-701. 닉네임 안내는 글자 수만 적는다. 그림 시트 안내는 저장해야 바뀐다고 알린다 */
    @Test
    fun nicknameHintAndAvatarSheetCopy() {
        content {
            GProfileScreen(
                ProfileUiState(status = ProfileStatus.READY, form = form, savedForm = form),
                ProfileActions(),
                ProfileSection.IDENTITY,
            )
        }
        compose.onNodeWithText("2~12자").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("같은 이름", substring = true).assertDoesNotExist()
        compose.onNodeWithText("프로필 그림 바꾸기").performScrollTo().performClick()
        compose.onNodeWithText(ProfileTexts.AVATAR_SHEET_DESCRIPTION).assertIsDisplayed()
        assertTrue(ProfileTexts.AVATAR_SHEET_DESCRIPTION.contains("저장"))
    }

    /**
     * S15P31E101-701. 테스트 계정 안내와 아이디 칸 사이에 간격이 있다. 조사 앞 줄바꿈은 어절 단위 줄바꿈으로 막는데,
     * Robolectric은 글자 폭을 재지 못해 줄바꿈 자리를 확인할 수 없다. 그 부분은 기기에서 확인한다
     */
    @Test
    fun reviewLoginDescriptionHasGapAboveIdField() {
        // 대화상자 본문만 그린다. 대화상자 창은 단위 테스트에서 화면이 안정되지 않는다
        content { GReviewLoginFields("", {}, "", {}) }
        val description = compose.onNodeWithText(LoginTexts.REVIEW_DESCRIPTION)
        description.assertIsDisplayed()
        val bottom = description.getBoundsInRoot().bottom
        val idTop = compose.onNodeWithTag(REVIEW_ID_FIELD_TAG).getBoundsInRoot().top
        // 간격을 두지 않으면 0이다. 시안 배율을 거쳐 약 9dp가 나오므로 4dp를 기준으로 한다
        assertTrue("설명 아래 $bottom, 아이디 이름표 위 $idTop: 간격이 4dp보다 작다", idTop - bottom >= 4.dp)
    }

    /** 입력 시트를 열면 입력 칸에 바로 초점이 간다(리뷰 F6) */
    @Test
    fun inputSheetFocusesField() {
        val state = ProfileUiState(status = ProfileStatus.READY, form = form, savedForm = form)
        content { GProfileScreen(state, ProfileActions(), ProfileSection.BODY) }
        compose.onNode(hasText("키") and hasClickAction()).performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("키").assertIsFocused()
    }

    /**
     * 입력 시트의 글자는 초안이다. "확인"을 눌러야 폼에 들어가고, 폼이 받는 글자만 남는다.
     * 전에는 칠 때마다 폼이 바뀌어 시트를 그냥 닫아도 값이 남았다(D9 2차 조사)
     */
    @Test
    fun inputSheetCommitsDraftOnlyOnConfirm() {
        val heights = mutableListOf<String>()
        val state = ProfileUiState(status = ProfileStatus.READY, form = form, savedForm = form)
        content { GProfileScreen(state, ProfileActions(onHeightChange = { heights += it }), ProfileSection.BODY) }
        compose.onNode(hasText("키") and hasClickAction()).performScrollTo().performClick()
        compose.onNodeWithContentDescription("키").performTextReplacement("17a0.5")
        assertEquals(emptyList<String>(), heights)
        compose.onNodeWithText("확인").performClick()
        assertEquals(listOf("170.5"), heights)
    }

    /** 빈 값으로는 확인할 수 없다. 전에는 통과해 폼에 단위만 남았다(D9 2차 조사) */
    @Test
    fun inputSheetCannotConfirmBlank() {
        val heights = mutableListOf<String>()
        val state = ProfileUiState(status = ProfileStatus.READY, form = form, savedForm = form)
        content { GProfileScreen(state, ProfileActions(onHeightChange = { heights += it }), ProfileSection.BODY) }
        compose.onNode(hasText("키") and hasClickAction()).performScrollTo().performClick()
        compose.onNodeWithContentDescription("키").performTextReplacement("")
        compose.onNodeWithText("확인").assertIsNotEnabled()
        assertEquals(emptyList<String>(), heights)
    }

    /** 키보드의 완료도 "확인"과 같이 초안을 폼에 넣고 시트를 닫는다(D9 2차 조사) */
    @Test
    fun inputSheetCommitsOnKeyboardDone() {
        val heights = mutableListOf<String>()
        val state = ProfileUiState(status = ProfileStatus.READY, form = form, savedForm = form)
        content { GProfileScreen(state, ProfileActions(onHeightChange = { heights += it }), ProfileSection.BODY) }
        compose.onNode(hasText("키") and hasClickAction()).performScrollTo().performClick()
        compose.onNodeWithContentDescription("키").performTextReplacement("171")
        compose.onNodeWithContentDescription("키").performImeAction()
        assertEquals(listOf("171"), heights)
        compose.onNodeWithText("확인").assertDoesNotExist()
    }

    /** 생년월일 시트의 초안은 숫자 여덟 자리만 남긴다. 점이나 넘치는 글자는 치는 즉시 걸러진다(리뷰 F9·F11) */
    @Test
    fun birthDateSheetSanitizesDraft() {
        val dates = mutableListOf<String>()
        val state = ProfileUiState(status = ProfileStatus.READY, form = form, savedForm = form)
        content { GProfileScreen(state, ProfileActions(onBirthDateChange = { dates += it }), ProfileSection.BODY) }
        compose.onNode(hasText("생년월일") and hasClickAction()).performScrollTo().performClick()
        compose.onNodeWithContentDescription("생년월일").performTextReplacement("1999.01.0299")
        compose.onNodeWithText("확인").performClick()
        assertEquals(listOf("19990102"), dates)
    }

    @Test
    fun profileBirthDateSheetRejectsInvalidDraftsAndCommitsCorrection() {
        val dates = mutableListOf<String>()
        val state = ProfileUiState(status = ProfileStatus.READY, form = form, savedForm = form)
        content { GProfileScreen(state, ProfileActions(onBirthDateChange = { dates += it }), ProfileSection.BODY) }
        assertBirthDateSheetValidation(dates)
    }

    @Test
    fun onboardingBirthDateSheetRejectsInvalidDraftsAndCommitsCorrection() {
        val dates = mutableListOf<String>()
        content {
            GOnboardingScreen(
                OnboardingUiState(step = OnboardingStep.BODY),
                OnboardingActions(onBirthDateChange = { dates += it }),
            )
        }
        assertBirthDateSheetValidation(dates)
    }

    private fun assertBirthDateSheetValidation(dates: List<String>) {
        compose.onNode(hasText("생년월일") and hasClickAction()).performScrollTo().performClick()
        val today = LocalDate.now(java.time.ZoneId.of("Asia/Seoul"))
        val future = today.plusDays(1).format(java.time.format.DateTimeFormatter.BASIC_ISO_DATE)
        val young = today.minusYears(14).plusDays(1).format(java.time.format.DateTimeFormatter.BASIC_ISO_DATE)
        listOf(
            "" to "생년월일을 입력해 주세요",
            "20250" to "생년월일을 숫자 8자리로 입력해 주세요",
            "20250230" to "없는 날짜예요. 다시 확인해 주세요",
            "18991231" to "1900년 1월 1일부터 입력할 수 있어요",
            future to "오늘 이후 날짜는 입력할 수 없어요",
            young to "만 14세 이상만 가입할 수 있어요",
            "20200101" to "만 14세 이상만 가입할 수 있어요",
        ).forEach { (input, message) ->
            compose.onNodeWithContentDescription("생년월일").performTextReplacement(input)
            compose.onNodeWithText(message).assertExists()
            compose.onNodeWithText("확인").assertIsNotEnabled().performClick()
            compose.onNodeWithContentDescription("생년월일").performImeAction()
            compose.onNodeWithText("확인").assertExists()
            assertEquals(emptyList<String>(), dates)
        }
        compose.onNodeWithContentDescription("생년월일").performTextReplacement("19990102")
        compose.onNodeWithText("확인").assertIsEnabled()
        compose.onNodeWithContentDescription("생년월일").performImeAction()
        assertEquals(listOf("19990102"), dates)
        compose.onNodeWithText("확인").assertDoesNotExist()
    }

    /**
     * 저장 오류가 난 값은 시트에서도 오류를 보인다. 값을 바꾸지 않고 확인하면 폼에 알리지 않아 오류가 남고,
     * 값을 고치는 동안에는 시트의 오류를 감춘다(리뷰 F10·F11)
     */
    @Test
    fun inputSheetKeepsErrorUntilValueChanges() {
        val heights = mutableListOf<String>()
        val state =
            ProfileUiState(
                status = ProfileStatus.READY,
                form = form.copy(height = "99"),
                errors = ProfileErrors(height = MeasureError.OUT_OF_RANGE),
            )
        content { GProfileScreen(state, ProfileActions(onHeightChange = { heights += it }), ProfileSection.BODY) }
        val message = "100~250cm 사이로 입력해 주세요"
        compose.onNode(hasText("키") and hasClickAction()).performScrollTo().performClick()
        compose.onAllNodesWithText(message).assertCountEquals(2)
        compose.onNodeWithContentDescription("키").performTextReplacement("160")
        compose.onAllNodesWithText(message).assertCountEquals(1)
        compose.onNodeWithContentDescription("키").performTextReplacement("99")
        // 범위 밖 값은 확인이 막혀 시트가 열린 채 오류를 보인다(S15P31E101-741)
        compose.onNodeWithText("확인").assertIsNotEnabled()
        assertEquals(emptyList<String>(), heights)
        compose.onAllNodesWithText(message).assertCountEquals(2)
    }

    /** 자릿수를 넘는 글자는 들어가지 않고, 칸을 빨갛게 하며 이유를 보인다(S15P31E101-741) */
    @Test
    fun inputSheetExplainsBlockedDigits() {
        val state = ProfileUiState(status = ProfileStatus.READY, form = form.copy(height = "170"))
        content { GProfileScreen(state, ProfileActions(), ProfileSection.BODY) }
        compose.onNode(hasText("키") and hasClickAction()).performScrollTo().performClick()
        compose.onNodeWithContentDescription("키").performTextReplacement("1705")
        compose.onNodeWithContentDescription("키").assert(hasText("170"))
        compose.onNodeWithText("250cm까지 적을 수 있어요").assertExists()
        compose.onNodeWithContentDescription("키").performTextReplacement("171")
        compose.onAllNodesWithText("250cm까지 적을 수 있어요").assertCountEquals(0)
    }

    /** 온보딩의 같은 시트도 초안을 폼과 같은 규칙으로 거르고 확인할 때만 넘긴다(리뷰 F9·F11) */
    @Test
    fun onboardingSheetSanitizesAndCommitsOnConfirm() {
        val heights = mutableListOf<String>()
        val dates = mutableListOf<String>()
        content {
            GOnboardingScreen(
                OnboardingUiState(step = OnboardingStep.BODY),
                OnboardingActions(onHeightChange = { heights += it }, onBirthDateChange = { dates += it }),
            )
        }
        compose.onNode(hasText("키") and hasClickAction()).performScrollTo().performClick()
        compose.onNodeWithText("확인").assertIsNotEnabled()
        compose.onNodeWithContentDescription("키").performTextReplacement("17x2.5")
        assertEquals(emptyList<String>(), heights)
        compose.onNodeWithText("확인").performClick()
        assertEquals(listOf("172.5"), heights)
        compose.onNode(hasText("생년월일") and hasClickAction()).performScrollTo().performClick()
        compose.onNodeWithContentDescription("생년월일").performTextReplacement("1998-03-14")
        compose.onNodeWithText("확인").performClick()
        assertEquals(listOf("19980314"), dates)
    }

    /** 저장 응답을 기다리는 동안에는 시스템 뒤로도 받기만 한다(리뷰 F11) */
    @Test
    fun systemBackIsIgnoredWhileSaving() {
        var backs = 0
        var dispatcher: OnBackPressedDispatcher? = null
        val saving =
            ProfileUiState(status = ProfileStatus.READY, form = form.copy(nickname = "새이름"), savedForm = form, isSaving = true)
        content {
            dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            GProfileScreen(saving, ProfileActions(onBack = { backs++ }), ProfileSection.IDENTITY)
        }
        compose.runOnUiThread { dispatcher!!.onBackPressed() }
        compose.onNodeWithText("고친 내용을 버릴까요?").assertDoesNotExist()
        assertEquals(0, backs)
    }

    /** 목표·신체 정보 구역에서 저장했다가 키 오류가 나면 그 줄에 안내가 보인다(리뷰 F6) */
    @Test
    fun bodySaveErrorShowsHeightMessage() {
        var state by mutableStateOf(ProfileUiState(status = ProfileStatus.READY, form = form.copy(height = "99")))
        content {
            GProfileScreen(
                state,
                ProfileActions(onSave = { state = state.copy(errors = ProfileErrors(height = MeasureError.OUT_OF_RANGE)) }),
                ProfileSection.BODY,
            )
        }
        compose.onNodeWithText("저장").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("100~250cm 사이로 입력해 주세요").assertIsDisplayed()
    }

    /** 바꾼 것이 없으면 묻지 않고 바로 나간다 */
    @Test
    fun backLeavesImmediatelyWhenClean() {
        var backs = 0
        content {
            GProfileScreen(
                ProfileUiState(status = ProfileStatus.READY, form = form, savedForm = form),
                ProfileActions(onBack = { backs++ }),
                ProfileSection.IDENTITY,
            )
        }
        compose.onNodeWithContentDescription("뒤로").performClick()
        assertEquals(1, backs)
    }

    /** S15P31E101-624 D5. 목표·신체 정보 구역은 건강 목표와 신체 정보, 몸무게 입구를 보이고 닉네임은 없다 */
    @Test
    fun bodySectionShowsGoalAndBodyFields() {
        var weightOpened = 0
        var goal: HealthGoal? = null
        content {
            GProfileScreen(
                ProfileUiState(status = ProfileStatus.READY, form = form),
                ProfileActions(onHealthGoalSelect = { goal = it }),
                ProfileSection.BODY,
                latestWeightKg = BigDecimal("59.2"),
                onOpenWeightRecords = { weightOpened++ },
            )
        }
        compose.onNodeWithText("목표·신체 정보 고치기").assertIsDisplayed()
        compose.onNodeWithContentDescription("닉네임").assertDoesNotExist()
        compose.onNodeWithText("프로필 그림 바꾸기").assertDoesNotExist()
        compose.onNodeWithText("지금 체중 유지").performScrollTo().performClick()
        assertEquals(HealthGoal.MAINTAIN, goal)
        compose.onNode(hasText("생년월일") and hasClickAction()).performScrollTo().performClick()
        compose.onNodeWithContentDescription("생년월일").assertIsDisplayed()
        compose.onNodeWithText("확인").performClick()
        compose.onNodeWithText("여성").performScrollTo().assertIsDisplayed()
        compose.onNode(hasText("키") and hasClickAction()).performScrollTo().assertIsDisplayed()
        compose.onNode(hasText("지금 체중") and hasClickAction()).performScrollTo().performClick()
        assertEquals(1, weightOpened)
        compose.onNodeWithText("59.2kg", useUnmergedTree = true).assertExists()
        compose.onNode(hasText("평소 활동량") and hasClickAction()).performScrollTo().performClick()
        compose.onNodeWithText("매우 활동적이에요").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("매우 활동적이에요").performScrollTo().performClick()
        compose.onNodeWithText("저장").assertIsDisplayed()
    }

    /** 저장했다가 닉네임 오류가 나면 그 칸에 초점을 옮긴다(리뷰 F2) */
    @Test
    fun saveErrorFocusesInvalidNickname() {
        var state by mutableStateOf(ProfileUiState(status = ProfileStatus.READY, form = form.copy(nickname = "튼")))
        content {
            GProfileScreen(
                state,
                ProfileActions(onSave = { state = state.copy(errors = ProfileErrors(nickname = NicknameError.TOO_SHORT)) }),
                ProfileSection.IDENTITY,
            )
        }
        compose.onNodeWithText("저장").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("닉네임").assertIsDisplayed().assertIsFocused()
    }

    /** 보이지 않는 구역의 칸에 오류가 있어도 초점을 옮기려다 죽지 않는다. 그 칸은 이 화면에 없다 */
    @Test
    fun saveErrorInHiddenSectionDoesNotCrash() {
        var state by mutableStateOf(ProfileUiState(status = ProfileStatus.READY, form = form))
        content {
            GProfileScreen(
                state,
                ProfileActions(onSave = { state = state.copy(errors = ProfileErrors(nickname = NicknameError.TOO_SHORT)) }),
                ProfileSection.BODY,
            )
        }
        compose.onNodeWithText("저장").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("저장").assertIsDisplayed()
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

    /**
     * S15P31E101-708. 앱 이름이 보이고, 심사용 링크는 누를 수 있다. 로그인 중에는 링크도 막힌다.
     * 링크가 여는 대화상자 창은 단위 테스트에서 화면이 안정되지 않아 기기에서 확인한다
     */
    @Test
    fun loginShowsAppNameAndReviewLink() {
        var state by mutableStateOf(LoginUiState())
        content { GLoginScreen(state, {}, {}, { _, _ -> }) }
        compose.onNodeWithText(LoginTexts.APP_NAME).assertExists()
        compose.onNodeWithText(LoginTexts.REVIEW_LINK).assertHasClickAction().assertIsEnabled()
        state = state.copy(signingIn = SocialProvider.GOOGLE)
        compose.onNodeWithText(LoginTexts.REVIEW_LINK).assertIsNotEnabled()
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

    private companion object {
        /** GSheet 닫힘 전환(0.35초)의 중간. 이때는 시트가 아직 남아 있어야 한다 */
        const val SHEET_HALF_MILLIS = 150L
    }
}
