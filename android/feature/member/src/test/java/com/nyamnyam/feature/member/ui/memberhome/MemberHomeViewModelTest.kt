package com.nyamnyam.feature.member.ui.memberhome

import com.nyamnyam.feature.member.data.FakeMemberRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * ViewModel 단위 테스트는 Hilt 없이 생성자로 만든다(ADR-06). Repository를 받게 되면 테스트 소스의 Fake 구현을 넘긴다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MemberHomeViewModelTest {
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

    @Test
    fun initialStateIsNotLoading() {
        runTest {
            val viewModel = MemberHomeViewModel(FakeMemberRepository())

            assertFalse(viewModel.uiState.value.isLoading)
        }
    }

    @Test
    fun refreshFinishesLoading() {
        // 자리표시 테스트: 지금 ViewModel은 중단 지점 없이 로딩을 켜고 끄므로 끝 상태만 본다.
        // Repository 호출을 넣으면 Fake를 지연시켜 isLoading이 true였다가 false가 되는 전이를 단언하도록 바꾼다
        runTest {
            val viewModel = MemberHomeViewModel(FakeMemberRepository())

            viewModel.onRefresh()
            advanceUntilIdle()

            assertFalse(viewModel.uiState.value.isLoading)
        }
    }

    /** 로그아웃은 한 번만 부르고, 진행 중 상태를 거쳐 완료 상태가 된다(S15P31E101-134 설계 결정 9) */
    @Test
    fun logoutSignalsLoggedOutAndBlocksDoubleTap() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val repository = FakeMemberRepository(logoutGate = gate)
            val viewModel = MemberHomeViewModel(repository)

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
}
