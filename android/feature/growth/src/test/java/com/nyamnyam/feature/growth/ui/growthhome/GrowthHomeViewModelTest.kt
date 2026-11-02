package com.nyamnyam.feature.growth.ui.growthhome

import com.nyamnyam.feature.growth.data.FakeGrowthRepository
import com.nyamnyam.feature.growth.data.model.EntranceMemory
import com.nyamnyam.feature.growth.data.model.GrowthSamples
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.time.LocalDate

/**
 * ViewModel 단위 테스트는 Hilt 없이 생성자로 만든다(ADR-06). Repository는 테스트 소스의 Fake 구현을 넘긴다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class GrowthHomeViewModelTest {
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
    fun loadsStreaksWhenCreated() {
        runTest {
            val viewModel = GrowthHomeViewModel(FakeGrowthRepository(summary = GrowthSamples.ongoing))
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertFalse(state.isLoading)
            assertFalse(state.hasError)
            val content = checkNotNull(state.content)
            assertEquals(7, content.dietStreakDays)
            assertEquals(2, content.workoutStreakWeeks)
        }
    }

    @Test
    fun showsLoadingUntilStreaksArrive() {
        runTest {
            val gate = CompletableDeferred<Unit>()
            val viewModel = GrowthHomeViewModel(FakeGrowthRepository(gate = gate))
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.isLoading)
            assertNull(viewModel.uiState.value.content)

            gate.complete(Unit)
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.isLoading)
            assertNotNull(viewModel.uiState.value.content)
        }
    }

    @Test
    fun showsErrorWhenLoadingFails() {
        runTest {
            val viewModel = GrowthHomeViewModel(FakeGrowthRepository(error = IOException("network")))
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertFalse(state.isLoading)
            assertTrue(state.hasError)
            assertNull(state.content)
        }
    }

    @Test
    fun refreshAfterErrorShowsStreaks() {
        runTest {
            val repository = FakeGrowthRepository(error = IOException("network"))
            val viewModel = GrowthHomeViewModel(repository)
            advanceUntilIdle()

            repository.error = null
            viewModel.onRefresh()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertFalse(state.hasError)
            assertEquals(7, checkNotNull(state.content).dietStreakDays)
        }
    }

    @Test
    fun refreshFailureKeepsShownStreaks() {
        runTest {
            val repository = FakeGrowthRepository()
            val viewModel = GrowthHomeViewModel(repository)
            advanceUntilIdle()

            repository.error = IOException("network")
            viewModel.onRefresh()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertTrue(state.hasError)
            assertEquals(7, checkNotNull(state.content).dietStreakDays)
        }
    }

    @Test
    fun justStartedMemberSeesZeroStreaks() {
        runTest {
            val viewModel = GrowthHomeViewModel(FakeGrowthRepository(summary = GrowthSamples.justStarted))
            advanceUntilIdle()

            val content = checkNotNull(viewModel.uiState.value.content)
            assertEquals(0, content.dietStreakDays)
            assertEquals(0, content.workoutStreakWeeks)
            // 오늘 시작했으므로 블럭 길은 시작 깃발과 오늘 블럭뿐이다(플랜 S15P31E101-253 설계 결정 9)
            assertEquals(listOf(PathBlock(LocalDate.of(2026, 10, 21), BlockKind.TODAY)), content.path)
            assertTrue(content.pathStartsAtBeginning)
        }
    }

    @Test
    fun pathEndsWithTodayAfterCurrentRun() {
        runTest {
            // 식단 스트릭 7일째, 오늘 수요일 10/21
            val viewModel = GrowthHomeViewModel(FakeGrowthRepository(summary = GrowthSamples.ongoing))
            advanceUntilIdle()

            val path = checkNotNull(viewModel.uiState.value.content).path
            assertEquals(PathBlock(LocalDate.of(2026, 10, 21), BlockKind.TODAY), path.last())
            assertEquals(List(7) { BlockKind.DONE }, path.dropLast(1).takeLast(7).map { it.kind })
        }
    }

    @Test
    fun pathShowsAchievedMissedAndToday() {
        runTest {
            // 월 달성, 화 놓침, 수 달성, 오늘 목요일
            val viewModel = GrowthHomeViewModel(FakeGrowthRepository(summary = GrowthSamples.afterMiss))
            advanceUntilIdle()

            val path = checkNotNull(viewModel.uiState.value.content).path
            // 길 기간은 스트릭과 무관하게 성장 시작일부터이므로(S15P31E101-441) 이번 주 네 칸만 떼어 본다
            assertEquals(listOf(BlockKind.DONE, BlockKind.MISSED, BlockKind.DONE, BlockKind.TODAY), path.takeLast(4).map { it.kind })
            assertEquals(LocalDate.of(2026, 10, 19), path.takeLast(4).first().date)
            assertEquals(LocalDate.of(2026, 9, 28), path.first().date)
        }
    }

    // 플랜 S15P31E101-260 T11. 새 소식을 띄울 때 이번에 보여 준 식단 값을 한 번만 기억한다(설계 결정 6)
    @Test
    fun remembersSeenDietValuesOnce() {
        runTest {
            // 지난번에 7일 전인 6일째까지 봤고, 오늘 7일째가 되어 최고 기록을 새로 쓴 회원
            val repository =
                FakeGrowthRepository(
                    summary = GrowthSamples.ongoing,
                    memory =
                        EntranceMemory(
                            lastSeenOn = LocalDate.of(2026, 10, 20),
                            celebratedWeek = null,
                            lastSeenDietDays = 6,
                            lastSeenDietLongestDays = 6,
                        ),
                )
            val viewModel = GrowthHomeViewModel(repository)
            advanceUntilIdle()

            assertEquals(GrowthNews.DietNewRecord, viewModel.uiState.value.news)
            assertEquals(7, repository.memory.lastSeenDietDays)
            assertEquals(7, repository.memory.lastSeenDietLongestDays)

            viewModel.onRefresh()
            advanceUntilIdle()

            assertEquals(1, repository.rememberCount)
        }
    }

    // 플랜 S15P31E101-260 T12. 새 소식을 열면 화면에서 사라진다. 본 값은 띄울 때 이미 기억했다
    @Test
    fun dismissingNewsHidesIt() {
        runTest {
            val repository =
                FakeGrowthRepository(
                    summary = GrowthSamples.ongoing,
                    memory =
                        EntranceMemory(
                            lastSeenOn = LocalDate.of(2026, 10, 20),
                            celebratedWeek = null,
                            lastSeenDietDays = 6,
                            lastSeenDietLongestDays = 6,
                        ),
                )
            val viewModel = GrowthHomeViewModel(repository)
            advanceUntilIdle()
            assertNotNull(viewModel.uiState.value.news)

            viewModel.onNewsDismissed()

            assertNull(viewModel.uiState.value.news)
        }
    }

    /** 플랜 S15P31E101-253 T20. 연출은 처음 불러올 때 한 번만 정하고, 정하자마자 본 날과 축하한 주를 기억한다(설계 결정 17·20) */
    @Test
    fun entranceIsDecidedOnceAndRemembered() {
        runTest {
            // 오늘은 목요일 10/22, 어제(10/21) 보고 이번 주 운동 목표를 채운 회원
            val repository =
                FakeGrowthRepository(
                    summary = GrowthSamples.workoutAchievedThisWeek,
                    memory = EntranceMemory(lastSeenOn = LocalDate.of(2026, 10, 21), celebratedWeek = null),
                )
            val viewModel = GrowthHomeViewModel(repository)
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(checkNotNull(state.content).path.lastIndex - 1, state.walkFrom)
            assertTrue(state.celebrating)
            // 플랜 S15P31E101-260 설계 결정 4. 이번에 보여 준 식단 일수와 최고 기록도 함께 기억한다
            assertEquals(
                EntranceMemory(
                    lastSeenOn = LocalDate.of(2026, 10, 22),
                    celebratedWeek = LocalDate.of(2026, 10, 19),
                    lastSeenDietDays = 8,
                    lastSeenDietLongestDays = 8,
                ),
                repository.memory,
            )

            viewModel.onWalkFinished()
            viewModel.onCelebrationDismissed()
            viewModel.onRefresh()
            advanceUntilIdle()

            assertNull(viewModel.uiState.value.walkFrom)
            assertFalse(viewModel.uiState.value.celebrating)
            assertEquals(1, repository.rememberCount)
        }
    }

    /** 플랜 S15P31E101-253 T21. 걷기가 끝나면 출발점이, 컷신을 닫으면 컷신이 사라진다 */
    @Test
    fun walkAndCelebrationClearWhenDone() {
        runTest {
            val repository =
                FakeGrowthRepository(
                    summary = GrowthSamples.workoutAchievedThisWeek,
                    memory = EntranceMemory(lastSeenOn = LocalDate.of(2026, 10, 21), celebratedWeek = null),
                )
            val viewModel = GrowthHomeViewModel(repository)
            advanceUntilIdle()

            viewModel.onWalkFinished()
            assertNull(viewModel.uiState.value.walkFrom)
            assertTrue(viewModel.uiState.value.celebrating)

            viewModel.onCelebrationDismissed()
            assertFalse(viewModel.uiState.value.celebrating)
        }
    }
}
