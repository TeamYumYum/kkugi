package com.nyamnyam.feature.member.ui.profile

import androidx.lifecycle.SavedStateHandle
import com.nyamnyam.feature.member.data.FakeMemberRepository
import com.nyamnyam.feature.member.data.model.LatestWeightResult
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
import java.math.BigDecimal
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class GProfileWeightTest {
    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun resumeReadsCurrentWeightAndFailureDoesNotUseStartWeight() =
        runTest {
            val repository =
                FakeMemberRepository(
                    latestWeightResults = listOf(LatestWeightResult.Loaded(BigDecimal("59.2")), LatestWeightResult.Failure),
                )
            val model = ProfileViewModel(repository, SavedStateHandle()) { LocalDate.of(2026, 11, 2) }
            model.onGResumed()
            advanceUntilIdle()
            assertEquals(BigDecimal("59.2"), model.gLatestWeight.value)
            model.onGResumed()
            advanceUntilIdle()
            assertNull(model.gLatestWeight.value)
            assertEquals(2, repository.latestWeightLoads)
            assertEquals(0, repository.updatedProfiles.size)
        }

    @Test
    fun weightSessionFailureUsesExistingLoginExit() =
        runTest {
            val repository = FakeMemberRepository(latestWeightResults = listOf(LatestWeightResult.LoginRequired))
            val model = ProfileViewModel(repository, SavedStateHandle()) { LocalDate.of(2026, 11, 2) }
            model.onGResumed()
            advanceUntilIdle()
            assertEquals(ProfileExit.LOGIN, model.uiState.value.exit)
            assertNull(model.gLatestWeight.value)
        }
}
