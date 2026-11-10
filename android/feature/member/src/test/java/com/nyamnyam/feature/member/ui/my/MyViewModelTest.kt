package com.nyamnyam.feature.member.ui.my

import com.nyamnyam.feature.member.data.FakeMemberRepository
import com.nyamnyam.feature.member.data.model.ActivityLevel
import com.nyamnyam.feature.member.data.model.Gender
import com.nyamnyam.feature.member.data.model.HealthGoal
import com.nyamnyam.feature.member.data.model.LatestWeightResult
import com.nyamnyam.feature.member.data.model.MemberProfile
import com.nyamnyam.feature.member.data.model.ProfileLoadResult
import com.nyamnyam.feature.member.ui.profile.ProfileExit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

/**
 * 마이 ViewModel(REQ-MEMBER-04·08, S15P31E101-189 플랜 3장). Hilt 없이 생성자로 만들고 테스트 소스의 Fake를 넘긴다(ADR-06).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MyViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        // viewModelScope는 Dispatchers.Main을 쓴다. 단위 테스트에서는 테스트 디스패처로 바꾼다
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun repository(vararg loads: ProfileLoadResult) = FakeMemberRepository(profileLoadResults = loads.toList())

    /** [MyViewModel.events]를 테스트가 끝날 때까지 모은다. */
    private fun TestScope.collectEvents(viewModel: MyViewModel): List<MyEvent> {
        val events = mutableListOf<MyEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.events.toList(events) }
        return events
    }

    /** T1 */
    @Test
    fun loadShowsProfileSummary() =
        runTest {
            val repository = repository(ProfileLoadResult.Loaded(PROFILE_A))
            val viewModel = MyViewModel(repository)
            assertEquals(MyStatus.LOADING, viewModel.uiState.value.status)

            advanceUntilIdle()

            assertEquals(MyStatus.READY, viewModel.uiState.value.status)
            assertEquals(PROFILE_A, viewModel.uiState.value.profile)
            assertEquals(1, repository.profileLoads)
        }

    /** S15P31E101-333 플랜 T3. 하루 목표 칸에 Coaching 계획의 목표 칼로리를 보여 준다 */
    @Test
    fun showsDailyTarget() =
        runTest {
            val repository = repository(ProfileLoadResult.Loaded(PROFILE_A))
            val viewModel = MyViewModel(repository)
            advanceUntilIdle()

            assertEquals(1850, viewModel.uiState.value.dailyTargetKcal)
            assertEquals(1, repository.dailyTargetLoads)
        }

    /** S15P31E101-333 플랜 T4. 다시 읽을 때 하루 목표만 실패하면 안내 없이 보이던 값을 둔다 */
    @Test
    fun dailyTargetFailureKeepsPreviousWithoutNotice() =
        runTest {
            val repository = repository(ProfileLoadResult.Loaded(PROFILE_A))
            repository.dailyTargetResults = listOf(1850, null)
            val viewModel = MyViewModel(repository)
            val events = collectEvents(viewModel)
            advanceUntilIdle()

            viewModel.onEditProfile()
            viewModel.onResumed()
            advanceUntilIdle()

            assertEquals(2, repository.dailyTargetLoads)
            assertEquals(1850, viewModel.uiState.value.dailyTargetKcal)
            assertEquals(emptyList<MyEvent>(), events)
        }

    /**
     * S15P31E101-333 리뷰 F1. 탭 전환으로 다시 보이면 프로필은 두고 하루 목표를 다시 읽어 바뀐 값을 보인다.
     * 현재 몸무게도 함께 다시 읽는다. 목표 칼로리 화면이나 주간 리포트에서 체중을 기록하고 돌아올 수 있기 때문이다(S15P31E101-604 리뷰 F2)
     */
    @Test
    fun resumeRereadsDailyTargetAndLatestWeight() =
        runTest {
            val repository = repository(ProfileLoadResult.Loaded(PROFILE_A))
            repository.dailyTargetResults = listOf(1850, 2100, null)
            repository.latestWeightResults =
                listOf(
                    LatestWeightResult.Loaded(BigDecimal("61.4")),
                    LatestWeightResult.Loaded(BigDecimal("60.5")),
                    LatestWeightResult.Failure,
                )
            val viewModel = MyViewModel(repository)
            val events = mutableListOf<MyEvent>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.events.toList(events) }
            advanceUntilIdle()

            viewModel.onResumed()
            advanceUntilIdle()

            assertEquals(2100, viewModel.uiState.value.dailyTargetKcal)
            assertEquals(BigDecimal("60.5"), viewModel.uiState.value.latestWeightKg)
            assertEquals(1, repository.profileLoads)
            assertEquals(2, repository.latestWeightLoads)

            // 다시 읽기에 실패하면 안내 없이 보이던 값을 둔다
            viewModel.onResumed()
            advanceUntilIdle()

            assertEquals(2100, viewModel.uiState.value.dailyTargetKcal)
            assertEquals(BigDecimal("60.5"), viewModel.uiState.value.latestWeightKg)
            assertEquals(emptyList<MyEvent>(), events)
        }

    /** S15P31E101-333 리뷰 F1. 처음 불러오는 중에 화면이 보이면 하루 목표를 두 번 읽지 않는다 */
    @Test
    fun resumeDuringFirstLoadDoesNotRereadDailyTarget() =
        runTest {
            val repository = repository(ProfileLoadResult.Loaded(PROFILE_A))
            val viewModel = MyViewModel(repository)

            viewModel.onResumed()
            advanceUntilIdle()

            assertEquals(1, repository.dailyTargetLoads)
        }

    /** S15P31E101-71·237: 체중 화면에서 돌아오면 다시 읽어 바뀐 현재 몸무게를 보여 준다 */
    @Test
    fun reloadsLatestWeightAfterWeightRecords() =
        runTest {
            val repository = repository(ProfileLoadResult.Loaded(PROFILE_A))
            repository.latestWeightResults =
                listOf(LatestWeightResult.Loaded(BigDecimal("61.4")), LatestWeightResult.Loaded(BigDecimal("60.5")))
            val viewModel = MyViewModel(repository)
            advanceUntilIdle()

            viewModel.onOpenWeightRecords()
            viewModel.onResumed()
            advanceUntilIdle()

            assertEquals(BigDecimal("60.5"), viewModel.uiState.value.latestWeightKg)
            assertEquals(2, repository.latestWeightLoads)
        }

    /** S15P31E101-237 플랜 T12. 마이 화면의 몸무게는 프로필의 시작 체중이 아니라 현재 몸무게다 */
    @Test
    fun showsLatestWeightInsteadOfStartWeight() =
        runTest {
            val repository = repository(ProfileLoadResult.Loaded(PROFILE_A.copy(startWeightKg = BigDecimal("70.00"))))
            repository.latestWeightResults = listOf(LatestWeightResult.Loaded(BigDecimal("64.5")))
            val viewModel = MyViewModel(repository)
            advanceUntilIdle()

            assertEquals(BigDecimal("64.5"), viewModel.uiState.value.latestWeightKg)
        }

    /** S15P31E101-237 플랜 T13. 현재 몸무게만 읽지 못하면 프로필은 보여 주고 몸무게 칸만 비운다 */
    @Test
    fun latestWeightFailureLeavesOnlyWeightEmpty() =
        runTest {
            val repository = repository(ProfileLoadResult.Loaded(PROFILE_A))
            repository.latestWeightResults = listOf(LatestWeightResult.Failure, LatestWeightResult.Loaded(BigDecimal("64.5")))
            val viewModel = MyViewModel(repository)
            val events = collectEvents(viewModel)
            advanceUntilIdle()

            assertEquals(MyStatus.READY, viewModel.uiState.value.status)
            assertEquals(PROFILE_A, viewModel.uiState.value.profile)
            assertNull(viewModel.uiState.value.latestWeightKg)
            // 리뷰 2: 비어 있는 몸무게도 안내의 "다시 시도"로 다시 읽는다
            assertEquals(listOf(MyEvent.RefreshFailed), events)

            viewModel.onRetryRefresh()
            advanceUntilIdle()

            assertEquals(BigDecimal("64.5"), viewModel.uiState.value.latestWeightKg)
        }

    /** S15P31E101-237 리뷰 2. 다시 읽을 때 현재 몸무게만 실패하면 보이던 값을 두고 다시 시도를 안내한다 */
    @Test
    fun latestWeightRefreshFailureKeepsValueAndNotifies() =
        runTest {
            val repository = repository(ProfileLoadResult.Loaded(PROFILE_A))
            repository.latestWeightResults = listOf(LatestWeightResult.Loaded(BigDecimal("61.4")), LatestWeightResult.Failure)
            val viewModel = MyViewModel(repository)
            val events = collectEvents(viewModel)
            advanceUntilIdle()

            viewModel.onOpenWeightRecords()
            viewModel.onResumed()
            advanceUntilIdle()

            assertEquals(BigDecimal("61.4"), viewModel.uiState.value.latestWeightKg)
            assertEquals(listOf(MyEvent.RefreshFailed), events)
        }

    /** 현재 몸무게 조회가 토큰을 거절하면 다시 로그인한다 */
    @Test
    fun latestWeightLoginRequiredExitsToLogin() =
        runTest {
            val repository = repository(ProfileLoadResult.Loaded(PROFILE_A))
            repository.latestWeightResults = listOf(LatestWeightResult.LoginRequired)
            val viewModel = MyViewModel(repository)
            advanceUntilIdle()

            assertEquals(ProfileExit.LOGIN, viewModel.uiState.value.exit)
        }

    /** T2 */
    @Test
    fun loadFailureShowsRetry() =
        runTest {
            val viewModel = MyViewModel(repository(ProfileLoadResult.Failure))

            advanceUntilIdle()

            assertEquals(MyStatus.LOAD_FAILED, viewModel.uiState.value.status)
            assertNull(viewModel.uiState.value.profile)
        }

    /** T3 */
    @Test
    fun retryLoadAfterFailure() =
        runTest {
            val repository = repository(ProfileLoadResult.Failure, ProfileLoadResult.Loaded(PROFILE_A))
            val viewModel = MyViewModel(repository)
            advanceUntilIdle()

            viewModel.onRetryLoad()
            assertEquals(MyStatus.LOADING, viewModel.uiState.value.status)
            advanceUntilIdle()

            assertEquals(MyStatus.READY, viewModel.uiState.value.status)
            assertEquals(PROFILE_A, viewModel.uiState.value.profile)
            assertEquals(2, repository.profileLoads)

            // 읽은 뒤에는 "다시 시도"가 서버를 부르지 않는다
            viewModel.onRetryLoad()
            advanceUntilIdle()
            assertEquals(2, repository.profileLoads)
        }

    /** T4 */
    @Test
    fun loginRequiredExitsToLogin() =
        runTest {
            val viewModel = MyViewModel(repository(ProfileLoadResult.LoginRequired))

            advanceUntilIdle()

            assertEquals(ProfileExit.LOGIN, viewModel.uiState.value.exit)
        }

    /** T5 */
    @Test
    fun onboardingRequiredExitsToOnboarding() =
        runTest {
            val viewModel = MyViewModel(repository(ProfileLoadResult.OnboardingRequired))

            advanceUntilIdle()

            assertEquals(ProfileExit.ONBOARDING, viewModel.uiState.value.exit)
        }

    /** T6: 프로필 수정에서 돌아오면 한 번 다시 읽어 고친 값을 보여 준다 */
    @Test
    fun returnFromProfileEditRefreshes() =
        runTest {
            val repository = repository(ProfileLoadResult.Loaded(PROFILE_A), ProfileLoadResult.Loaded(PROFILE_B))
            val viewModel = MyViewModel(repository)
            advanceUntilIdle()

            viewModel.onEditProfile()
            viewModel.onResumed()
            // 뒤에서 읽는 동안에도 이전 값을 그대로 보여 준다
            assertEquals(MyStatus.READY, viewModel.uiState.value.status)
            assertEquals(PROFILE_A, viewModel.uiState.value.profile)
            advanceUntilIdle()

            assertEquals(PROFILE_B, viewModel.uiState.value.profile)
            assertEquals(2, repository.profileLoads)

            viewModel.onResumed()
            advanceUntilIdle()
            assertEquals(2, repository.profileLoads)
        }

    /** T6b: 다시 읽는 중에 프로필 수정에서 또 돌아오면, 수정 전에 보낸 응답을 버리고 새로 읽는다(리뷰 F1) */
    @Test
    fun returnFromEditWhileRefreshingRestartsLoad() =
        runTest {
            val repository =
                repository(ProfileLoadResult.Loaded(PROFILE_A), ProfileLoadResult.Loaded(PROFILE_B), ProfileLoadResult.Loaded(PROFILE_C))
            val viewModel = MyViewModel(repository)
            advanceUntilIdle()

            val gate = CompletableDeferred<Unit>()
            repository.loadGate = gate
            viewModel.onEditProfile()
            viewModel.onResumed()
            runCurrent()
            // 둘째 읽기(PROFILE_B)가 끝나기 전에 다시 수정하고 돌아온다
            viewModel.onEditProfile()
            viewModel.onResumed()
            repository.loadGate = null
            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(PROFILE_C, viewModel.uiState.value.profile)
            assertEquals(3, repository.profileLoads)
        }

    /** T7: 화면 회전이나 앱 전환으로 다시 보일 때는 프로필을 다시 읽지 않는다(하루 목표만 다시 읽는다, S15P31E101-333) */
    @Test
    fun resumeWithoutEditDoesNotReload() =
        runTest {
            val repository = repository(ProfileLoadResult.Loaded(PROFILE_A))
            val viewModel = MyViewModel(repository)

            viewModel.onResumed()
            advanceUntilIdle()
            viewModel.onResumed()
            advanceUntilIdle()

            assertEquals(1, repository.profileLoads)
        }

    /** T8 */
    @Test
    fun refreshFailureKeepsSummaryAndOffersRetry() =
        runTest {
            val repository =
                repository(ProfileLoadResult.Loaded(PROFILE_A), ProfileLoadResult.Failure, ProfileLoadResult.Loaded(PROFILE_B))
            val viewModel = MyViewModel(repository)
            val events = collectEvents(viewModel)
            advanceUntilIdle()

            viewModel.onEditProfile()
            viewModel.onResumed()
            advanceUntilIdle()

            assertEquals(MyStatus.READY, viewModel.uiState.value.status)
            assertEquals(PROFILE_A, viewModel.uiState.value.profile)
            assertEquals(listOf(MyEvent.RefreshFailed), events)

            viewModel.onRetryRefresh()
            advanceUntilIdle()

            assertEquals(PROFILE_B, viewModel.uiState.value.profile)
            assertEquals(3, repository.profileLoads)
            assertEquals(listOf(MyEvent.RefreshFailed), events)
        }

    /** T9: 로그아웃은 한 번만 부르고, 진행 중 상태를 거쳐 완료 상태가 된다(S15P31E101-134 설계 결정 9, memberhome에서 옮김) */
    @Test
    fun logoutSignalsLoggedOutAndBlocksDoubleTap() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val repository = FakeMemberRepository(logoutGate = gate)
            val viewModel = MyViewModel(repository)

            viewModel.onLogout()
            viewModel.onLogout()
            advanceUntilIdle()

            assertEquals(1, repository.logoutCalls)
            assertTrue(viewModel.uiState.value.isLoggingOut)
            assertFalse(viewModel.uiState.value.loggedOut)

            gate.complete(Unit)
            advanceUntilIdle()

            assertFalse(viewModel.uiState.value.isLoggingOut)
            assertTrue(viewModel.uiState.value.loggedOut)
            viewModel.onLogout()
            advanceUntilIdle()
            assertEquals(1, repository.logoutCalls)
        }

    /** T10: 프로필을 불러오지 못해도 로그아웃할 수 있다 */
    @Test
    fun logoutWorksWhenLoadFailed() =
        runTest {
            val repository = repository(ProfileLoadResult.Failure)
            val viewModel = MyViewModel(repository)
            advanceUntilIdle()
            assertEquals(MyStatus.LOAD_FAILED, viewModel.uiState.value.status)

            viewModel.onLogout()
            advanceUntilIdle()

            assertEquals(1, repository.logoutCalls)
            assertTrue(viewModel.uiState.value.loggedOut)
        }

    private companion object {
        val PROFILE_A =
            MemberProfile(
                nickname = "지현",
                healthGoal = HealthGoal.LOSE,
                gender = Gender.FEMALE,
                birthDate = LocalDate.of(1998, 3, 14),
                heightCm = BigDecimal("163.00"),
                startWeightKg = BigDecimal("61.40"),
                activityLevel = ActivityLevel.MODERATE,
            )
        val PROFILE_B = PROFILE_A.copy(heightCm = BigDecimal("164.00"), healthGoal = HealthGoal.MAINTAIN)
        val PROFILE_C = PROFILE_A.copy(heightCm = BigDecimal("165.00"), healthGoal = HealthGoal.GAIN)
    }
}
