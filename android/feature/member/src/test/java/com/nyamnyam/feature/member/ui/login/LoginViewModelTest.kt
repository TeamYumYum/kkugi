package com.nyamnyam.feature.member.ui.login

import com.nyamnyam.feature.member.data.FakeMemberRepository
import com.nyamnyam.feature.member.data.model.LoginFailure
import com.nyamnyam.feature.member.data.model.LoginResult
import com.nyamnyam.feature.member.data.model.SocialProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 로그인 화면 ViewModel. SDK 결과를 받아 서버 로그인과 안내를 고른다(플랜 설계 결정 1·7). */
@OptIn(ExperimentalCoroutinesApi::class)
class LoginViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.collectEvents(viewModel: LoginViewModel): List<LoginEvent> {
        val events = mutableListOf<LoginEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.events.toList(events) }
        return events
    }

    private val kakaoSuccess = SocialSignInResult.Success(providerToken = "t", displayName = "지현")

    private fun TestScope.signIn(
        viewModel: LoginViewModel,
        result: SocialSignInResult,
        provider: SocialProvider = SocialProvider.KAKAO,
    ) {
        assertTrue(viewModel.onSignInStart(provider))
        viewModel.onSignInResult(provider, result)
        advanceUntilIdle()
    }

    @Test
    fun newMemberGoesToOnboarding() =
        runTest {
            val repository = FakeMemberRepository(loginResult = LoginResult.Success(onboarded = false))
            val viewModel = LoginViewModel(repository)
            val events = collectEvents(viewModel)

            signIn(viewModel, kakaoSuccess)

            assertEquals(listOf(LoginEvent.LoggedIn(onboarded = false)), events)
            assertEquals(Triple(SocialProvider.KAKAO, "t", "지현"), repository.logins.single())
            assertNull(viewModel.uiState.value.signingIn)
        }

    @Test
    fun onboardedMemberGoesHome() =
        runTest {
            val viewModel = LoginViewModel(FakeMemberRepository(loginResult = LoginResult.Success(onboarded = true)))
            val events = collectEvents(viewModel)

            signIn(viewModel, kakaoSuccess, SocialProvider.GOOGLE)

            assertEquals(listOf(LoginEvent.LoggedIn(onboarded = true)), events)
            assertEquals(SocialProvider.GOOGLE, viewModel.uiState.value.recentProvider)
        }

    @Test
    fun cancelStaysQuietly() =
        runTest {
            val repository = FakeMemberRepository()
            val viewModel = LoginViewModel(repository)
            val events = collectEvents(viewModel)

            signIn(viewModel, SocialSignInResult.Cancelled)

            assertTrue(events.isEmpty())
            assertTrue(repository.logins.isEmpty())
            assertFalse(viewModel.uiState.value.isBusy)
        }

    @Test
    fun invalidSocialTokenShowsRetry() =
        runTest {
            val viewModel = LoginViewModel(FakeMemberRepository(loginResult = LoginResult.Failure(LoginFailure.INVALID_SOCIAL_TOKEN)))
            val events = collectEvents(viewModel)

            signIn(viewModel, kakaoSuccess)

            assertEquals(listOf(LoginEvent.ShowMessage(LoginMessage.RETRY)), events)
            assertFalse(viewModel.uiState.value.isBusy)
        }

    @Test
    fun networkErrorShowsConnectionHint() =
        runTest {
            val viewModel = LoginViewModel(FakeMemberRepository(loginResult = LoginResult.Failure(LoginFailure.NETWORK)))
            val events = collectEvents(viewModel)

            signIn(viewModel, kakaoSuccess)

            assertEquals(listOf(LoginEvent.ShowMessage(LoginMessage.NETWORK)), events)
        }

    @Test
    fun sdkFailureAndMissingKeyShowHints() =
        runTest {
            val repository = FakeMemberRepository()
            val viewModel = LoginViewModel(repository)
            val events = collectEvents(viewModel)

            signIn(viewModel, SocialSignInResult.Failed(IllegalStateException("x")))
            signIn(viewModel, SocialSignInResult.NotConfigured)

            assertEquals(listOf(LoginEvent.ShowMessage(LoginMessage.RETRY), LoginEvent.ShowMessage(LoginMessage.NOT_CONFIGURED)), events)
            assertTrue(repository.logins.isEmpty())
        }

    @Test
    fun blocksDoubleLogin() =
        runTest {
            val repository = FakeMemberRepository()
            val viewModel = LoginViewModel(repository)

            assertTrue(viewModel.onSignInStart(SocialProvider.KAKAO))
            assertFalse(viewModel.onSignInStart(SocialProvider.GOOGLE))
            assertEquals(SocialProvider.KAKAO, viewModel.uiState.value.signingIn)
            viewModel.onSignInResult(SocialProvider.KAKAO, kakaoSuccess)
            advanceUntilIdle()

            assertEquals(1, repository.logins.size)
        }

    /** 로그인이 만료돼 들어오면 안내를 한 번 보이고, 다시 들어와도 또 보이지 않는다(Q-MEMBER-03, S15P31E101-134 설계 결정 8) */
    @Test
    fun expiredSessionShowsNoticeOnce() =
        runTest {
            val repository = FakeMemberRepository(expiredNotice = true)
            val first = collectEvents(LoginViewModel(repository))
            advanceUntilIdle()

            assertEquals(listOf(LoginEvent.ShowMessage(LoginMessage.EXPIRED)), first)
            assertFalse(repository.expiredNotice)

            val again = collectEvents(LoginViewModel(repository))
            advanceUntilIdle()

            assertTrue(again.isEmpty())
        }

    /** 플랜 S15P31E101-286 T22. 탈퇴로 들어오면 탈퇴 안내를 한 번 보이고, 다시 들어와도 또 보이지 않는다(설계 결정 8) */
    @Test
    fun withdrawnSessionShowsNoticeOnce() =
        runTest {
            val repository = FakeMemberRepository(withdrawnNotice = true)
            val first = collectEvents(LoginViewModel(repository))
            advanceUntilIdle()

            assertEquals(listOf(LoginEvent.ShowMessage(LoginMessage.WITHDRAWN)), first)
            assertFalse(repository.withdrawnNotice)

            val again = collectEvents(LoginViewModel(repository))
            advanceUntilIdle()

            assertTrue(again.isEmpty())
        }

    /** 직접 로그아웃했거나 처음 들어온 경우에는 안내하지 않는다 */
    @Test
    fun logoutShowsNoNotice() =
        runTest {
            val events = collectEvents(LoginViewModel(FakeMemberRepository(expiredNotice = false)))
            advanceUntilIdle()

            assertTrue(events.isEmpty())
        }

    @Test
    fun marksRecentProvider() =
        runTest {
            val viewModel = LoginViewModel(FakeMemberRepository(lastLoginProvider = SocialProvider.KAKAO))
            advanceUntilIdle()

            assertEquals(SocialProvider.KAKAO, viewModel.uiState.value.recentProvider)
        }

    /** 플랜 S15P31E101-312 T11. 심사용 계정으로 로그인하면 다음 화면으로 가고 최근 로그인 표시는 그대로다 */
    @Test
    fun reviewLoginSuccessGoesToNextScreen() =
        runTest {
            val repository =
                FakeMemberRepository(loginResult = LoginResult.Success(onboarded = true), lastLoginProvider = SocialProvider.KAKAO)
            val viewModel = LoginViewModel(repository)
            val events = collectEvents(viewModel)
            advanceUntilIdle()

            viewModel.onReviewLogin(" test ", "pw-1234")
            assertTrue(viewModel.uiState.value.reviewSigningIn)
            assertTrue(viewModel.uiState.value.isBusy)
            advanceUntilIdle()

            assertEquals(listOf(LoginEvent.LoggedIn(onboarded = true)), events)
            assertEquals("test" to "pw-1234", repository.reviewLogins.single())
            assertFalse(viewModel.uiState.value.reviewSigningIn)
            assertEquals(SocialProvider.KAKAO, viewModel.uiState.value.recentProvider)
        }

    /** 플랜 S15P31E101-312 T12. 실패 이유마다 맞는 안내를 보이고 다시 누를 수 있다 */
    @Test
    fun reviewLoginFailureShowsMessage() =
        runTest {
            val cases =
                mapOf(
                    LoginFailure.INVALID_REVIEW_CREDENTIALS to LoginMessage.REVIEW_INVALID,
                    LoginFailure.REVIEW_LOGIN_UNAVAILABLE to LoginMessage.REVIEW_UNAVAILABLE,
                    LoginFailure.NETWORK to LoginMessage.NETWORK,
                )
            for ((failure, message) in cases) {
                val viewModel = LoginViewModel(FakeMemberRepository(loginResult = LoginResult.Failure(failure)))
                val events = collectEvents(viewModel)
                advanceUntilIdle()

                viewModel.onReviewLogin("test", "wrong")
                advanceUntilIdle()

                assertEquals(listOf(LoginEvent.ShowMessage(message)), events)
                assertFalse(viewModel.uiState.value.isBusy)
            }
        }
}
