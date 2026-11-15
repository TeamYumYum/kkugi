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
                    shownBadgeCodes = setOf("DIET_STREAK_3_DAYS", "DIET_STREAK_7_DAYS"),
                    lastSeenWorkoutWeeks = 3,
                    lastSeenWorkoutLongestWeeks = 3,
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

    // S15P31E101-704. 배지 알림으로 들어온 입장에서는 배지를 이미 본 경우에도 주간 운동 축하를 미루고, 축하한 주로 적지 않아 다음 입장에서 뜬다
    @Test
    fun badgeNoticeEntranceDefersWeeklyCelebration() {
        runTest {
            val repository =
                FakeGrowthRepository(
                    summary = GrowthSamples.workoutAchievedThisWeek,
                    memory = EntranceMemory(lastSeenOn = LocalDate.of(2026, 10, 21), celebratedWeek = null),
                )
            val viewModel = GrowthHomeViewModel(repository)
            viewModel.onEnteredFromBadgeNotice()
            advanceUntilIdle()

            assertFalse(viewModel.uiState.value.celebrating)
            assertNull(repository.memory.celebratedWeek)
        }
    }

    // S15P31E101-704. 배지 알림이 아닌 입장에서는 새 배지가 있어도 주간 운동 축하를 미루지 않는다
    @Test
    fun otherEntranceKeepsWeeklyCelebration() {
        runTest {
            val repository =
                FakeGrowthRepository(
                    summary = GrowthSamples.workoutAchievedThisWeek,
                    memory = EntranceMemory(lastSeenOn = LocalDate.of(2026, 10, 21), celebratedWeek = null, shownBadgeCodes = emptySet()),
                )
            val viewModel = GrowthHomeViewModel(repository)
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.celebrating)
        }
    }

    // T6. 성장 탭을 열면 아직 띄우지 않은 배지가 시트로 올라온다(REQ-GROWTH-08)
    @Test
    fun announcesUnseenBadgeOnOpen() {
        runTest {
            val viewModel = GrowthHomeViewModel(repositoryWithUnseenBadges())
            advanceUntilIdle()

            // ongoing 표본은 식단 3일(10/17)과 7일(10/21)을 받았다. 먼저 받은 쪽이 올라온다
            assertEquals(
                "DIET_STREAK_3_DAYS",
                viewModel.uiState.value.earnedBadge
                    ?.code,
            )
        }
    }

    // T7. 띄우는 하나만 기억한다. 도중에 탭을 떠나도 나머지는 다음에 띄운다(설계 결정 5)
    @Test
    fun remembersOnlyAnnouncedBadge() {
        runTest {
            val repository = repositoryWithUnseenBadges()
            GrowthHomeViewModel(repository)
            advanceUntilIdle()

            assertEquals(listOf(setOf("DIET_STREAK_3_DAYS")), repository.rememberedBadgeCodes)
        }
    }

    // T8. 시트를 닫으면 남은 배지가 이어서 올라온다. 더 없으면 사라진다
    @Test
    fun nextBadgeFollowsAfterDismiss() {
        runTest {
            val viewModel = GrowthHomeViewModel(repositoryWithUnseenBadges())
            advanceUntilIdle()

            viewModel.onEarnedBadgeDismissed()
            advanceUntilIdle()
            assertEquals(
                "DIET_STREAK_7_DAYS",
                viewModel.uiState.value.earnedBadge
                    ?.code,
            )

            viewModel.onEarnedBadgeDismissed()
            advanceUntilIdle()
            assertNull(viewModel.uiState.value.earnedBadge)
        }
    }

    // T9. 성장 조회가 실패하면 획득 사실을 모르므로 아무것도 띄우지 않는다(설계 결정 6)
    @Test
    fun loadFailureAnnouncesNothing() {
        runTest {
            val repository = repositoryWithUnseenBadges().apply { error = IOException("네트워크") }
            val viewModel = GrowthHomeViewModel(repository)
            advanceUntilIdle()

            assertNull(viewModel.uiState.value.earnedBadge)
            assertTrue(viewModel.uiState.value.hasError)
            assertEquals(emptyList<Set<String>>(), repository.rememberedBadgeCodes)
        }
    }

    // T10. 기억을 읽지 못하면 띄우지도, 본 것으로 적지도 않는다. 읽기 실패를 첫 실행으로 보면 안 보여 준 배지를 적어 버린다
    @Test
    fun memoryFailureAnnouncesNothing() {
        runTest {
            val repository = repositoryWithUnseenBadges().apply { memoryError = IOException("저장소") }
            val viewModel = GrowthHomeViewModel(repository)
            advanceUntilIdle()

            assertNotNull(viewModel.uiState.value.content)
            assertNull(viewModel.uiState.value.earnedBadge)
            assertEquals(emptyList<Set<String>>(), repository.rememberedBadgeCodes)
        }
    }

    @Test
    fun firstBadgeIsAnnouncedAfterEmptyFirstVisit() =
        runTest {
            val repository = FakeGrowthRepository(summary = GrowthSamples.justStarted)
            GrowthHomeViewModel(repository)
            advanceUntilIdle()
            assertEquals(emptySet<String>(), repository.memory.shownBadgeCodes)

            repository.summary = GrowthSamples.ongoing
            val reopened = GrowthHomeViewModel(repository)
            advanceUntilIdle()
            assertEquals(
                "DIET_STREAK_3_DAYS",
                reopened.uiState.value.earnedBadge
                    ?.code,
            )
        }

    @Test
    fun consecutiveDismissalsDoNotRepeatBadges() =
        runTest {
            val repository = repositoryWithUnseenBadges()
            val viewModel = GrowthHomeViewModel(repository)
            advanceUntilIdle()

            viewModel.onEarnedBadgeDismissed()
            viewModel.onEarnedBadgeDismissed()
            advanceUntilIdle()

            assertNull(viewModel.uiState.value.earnedBadge)
            assertEquals(listOf(setOf("DIET_STREAK_3_DAYS"), setOf("DIET_STREAK_7_DAYS")), repository.rememberedBadgeCodes)
        }

    @Test
    fun collectionNavigationLeavesUnshownBadgeForNextVisit() =
        runTest {
            val repository = repositoryWithUnseenBadges()
            val viewModel = GrowthHomeViewModel(repository)
            advanceUntilIdle()

            viewModel.onBadgeCollectionOpened()
            advanceUntilIdle()
            assertNull(viewModel.uiState.value.earnedBadge)
            assertEquals(listOf(setOf("DIET_STREAK_3_DAYS")), repository.rememberedBadgeCodes)

            val reopened = GrowthHomeViewModel(repository)
            advanceUntilIdle()
            assertEquals(
                "DIET_STREAK_7_DAYS",
                reopened.uiState.value.earnedBadge
                    ?.code,
            )
        }

    /** 받은 배지가 둘 있고 아직 하나도 띄우지 않은 상태. 빈 집합이라 "적은 적 없음"(null)과 다르다 */
    private fun repositoryWithUnseenBadges() =
        FakeGrowthRepository(
            summary = GrowthSamples.ongoing,
            memory = EntranceMemory(lastSeenOn = LocalDate.of(2026, 10, 21), celebratedWeek = null, shownBadgeCodes = emptySet()),
        )

    @Test
    fun remembersBothWorkoutValuesAndDiscardsLowerPriorityNews() =
        runTest {
            val summary = GrowthSamples.ongoing
            val updated =
                summary.copy(
                    dietStreak = summary.dietStreak.copy(days = 0),
                    workoutStreak = summary.workoutStreak.copy(weeks = 4, longestWeeks = 4),
                )
            val repository =
                FakeGrowthRepository(
                    summary = updated,
                    memory = EntranceMemory(null, null, lastSeenDietDays = 7, lastSeenWorkoutWeeks = 3, lastSeenWorkoutLongestWeeks = 3),
                )
            val first = GrowthHomeViewModel(repository)
            advanceUntilIdle()
            assertEquals(GrowthNews.WorkoutNewRecord, first.uiState.value.news)
            assertEquals(4, repository.memory.lastSeenWorkoutWeeks)
            assertEquals(4, repository.memory.lastSeenWorkoutLongestWeeks)
            first.onNewsDismissed()
            first.onRefresh()
            advanceUntilIdle()
            assertNull(first.uiState.value.news)
            val next = GrowthHomeViewModel(repository)
            advanceUntilIdle()
            assertNull(next.uiState.value.news)
        }
}
