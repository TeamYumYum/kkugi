package com.nyamnyam.feature.member.ui.notification

import com.nyamnyam.feature.member.data.NotificationPromptRepository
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

/** 알림 권한 안내(Q-MEMBER-16, 플랜 S15P31E101-363 T20-T22). Hilt 없이 생성자로 만들고 가짜 Repository를 넘긴다(ADR-06). */
@OptIn(ExperimentalCoroutinesApi::class)
class NotificationPermissionPromptViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeNotificationPromptRepository()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /** T20 */
    @Test
    fun showsPromptTheFirstTime() =
        runTest(dispatcher) {
            val viewModel = NotificationPermissionPromptViewModel(repository)

            viewModel.onEntered(sdkInt = 33, granted = false)
            advanceUntilIdle()

            assertTrue(viewModel.visible.value)
        }

    /** T21. 허용·거절·"나중에"는 화면에서 모두 onAnswered로 온다. 기록한 뒤 다시 들어와도 묻지 않는다 */
    @Test
    fun doesNotAskAgainAfterAnswer() =
        runTest(dispatcher) {
            val first = NotificationPermissionPromptViewModel(repository)
            first.onEntered(sdkInt = 34, granted = false)
            advanceUntilIdle()

            first.onAnswered()
            advanceUntilIdle()

            assertFalse(first.visible.value)
            assertEquals(1, repository.marks)
            val again = NotificationPermissionPromptViewModel(repository)
            again.onEntered(sdkInt = 34, granted = false)
            advanceUntilIdle()
            assertFalse(again.visible.value)
        }

    /** T22 */
    @Test
    fun doesNotAskWhenGrantedOrBelowApi33() =
        runTest(dispatcher) {
            val granted = NotificationPermissionPromptViewModel(repository)
            granted.onEntered(sdkInt = 33, granted = true)
            val old = NotificationPermissionPromptViewModel(repository)
            old.onEntered(sdkInt = 32, granted = false)
            advanceUntilIdle()

            assertFalse(granted.visible.value)
            assertFalse(old.visible.value)
            assertEquals(0, repository.reads)
        }

    private class FakeNotificationPromptRepository : NotificationPromptRepository {
        private var asked = false
        var reads = 0
        var marks = 0

        override suspend fun asked(): Boolean {
            reads += 1
            return asked
        }

        override suspend fun markAsked() {
            marks += 1
            asked = true
        }
    }
}
