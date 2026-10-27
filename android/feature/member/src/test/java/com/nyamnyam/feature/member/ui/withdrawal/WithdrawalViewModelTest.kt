package com.nyamnyam.feature.member.ui.withdrawal

import com.nyamnyam.feature.member.data.FakeMemberRepository
import com.nyamnyam.feature.member.data.model.WithdrawalResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 탈퇴 ViewModel(REQ-MEMBER-10, 플랜 S15P31E101-286 설계 결정 1·3·11). Hilt 없이 생성자로 만들고 Fake를 넘긴다(ADR-06). */
@OptIn(ExperimentalCoroutinesApi::class)
class WithdrawalViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /** 플랜 T16. 안내 화면의 "탈퇴하기"는 대화상자만 열고, "계속 쓸게요"는 닫는다. 그동안 서버를 부르지 않는다 */
    @Test
    fun doesNotWithdrawBeforeConfirm() =
        runTest(dispatcher) {
            val repository = FakeMemberRepository()
            val viewModel = WithdrawalViewModel(repository)

            // 대화상자가 열리기 전의 확정은 무시한다
            viewModel.onConfirm()
            viewModel.onWithdrawClicked()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.confirming)

            viewModel.onDismissConfirm()
            advanceUntilIdle()

            assertFalse(viewModel.uiState.value.confirming)
            assertEquals(0, repository.withdrawCalls)
        }

    /** 플랜 T17. 대화상자에서 확정하면 한 번만 부르고, 진행 중에는 다시 부르지 않는다 */
    @Test
    fun confirmWithdrawsOnce() =
        runTest(dispatcher) {
            val gate = CompletableDeferred<Unit>()
            val repository = FakeMemberRepository(withdrawGate = gate)
            val viewModel = WithdrawalViewModel(repository)
            viewModel.onWithdrawClicked()

            viewModel.onConfirm()
            viewModel.onConfirm()
            runCurrent()

            assertTrue(viewModel.uiState.value.isWithdrawing)
            assertFalse(viewModel.uiState.value.confirming)
            // 진행 중에는 대화상자를 다시 열지 않는다
            viewModel.onWithdrawClicked()
            assertFalse(viewModel.uiState.value.confirming)

            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(1, repository.withdrawCalls)
            assertEquals(WithdrawalUiState(finished = true), viewModel.uiState.value)
        }

    /** 플랜 T18. 실패하면 안내하고 진행 중을 풀며, 다시 확인하면 다시 부른다 */
    @Test
    fun failureShowsRetryableMessage() =
        runTest(dispatcher) {
            val repository = FakeMemberRepository(withdrawalResults = listOf(WithdrawalResult.Failure, WithdrawalResult.Withdrawn))
            val viewModel = WithdrawalViewModel(repository)
            viewModel.onWithdrawClicked()
            viewModel.onConfirm()
            advanceUntilIdle()

            assertEquals(WithdrawalUiState(failed = true), viewModel.uiState.value)

            viewModel.onWithdrawClicked()
            viewModel.onConfirm()
            advanceUntilIdle()

            assertEquals(2, repository.withdrawCalls)
            assertEquals(WithdrawalUiState(finished = true), viewModel.uiState.value)
        }
}
