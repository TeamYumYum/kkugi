package com.nyamnyam.feature.member.ui.start

import com.nyamnyam.feature.member.data.FakeMemberRepository
import com.nyamnyam.feature.member.data.model.StartDestination
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/** 시작 화면은 Repository가 고른 첫 화면을 그대로 알린다. 고르는 규칙은 `DefaultMemberRepositoryTest`가 확인한다. */
@OptIn(ExperimentalCoroutinesApi::class)
class StartViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun publishesDestinationOnceDecided() =
        runTest {
            val viewModel = StartViewModel(FakeMemberRepository(startDestination = StartDestination.ONBOARDING))
            assertNull(viewModel.destination.value)

            advanceUntilIdle()

            assertEquals(StartDestination.ONBOARDING, viewModel.destination.value)
        }
}
