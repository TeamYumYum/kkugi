package com.nyamnyam.feature.coaching.data

import com.nyamnyam.core.auth.CurrentMemberProvider
import com.nyamnyam.feature.coaching.data.model.WeeklyReportLoad
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.time.LocalDate

/** 플랜 S15P31E101-461 T17·T20(리뷰 W1·W4). 저장소가 지금 회원 기준으로 열어 본 주를 읽고 쓴다 */
class DefaultWeeklyReportRepositoryTest {
    private val store = InMemoryWeeklyReportSeenStore()

    private fun repository(member: () -> Long?) =
        DefaultWeeklyReportRepository(
            source = FixedSource(),
            seenStore = store,
            currentMember =
                object : CurrentMemberProvider {
                    override suspend fun currentMemberId(): Long? = member()
                },
            healthGoals = { null },
        )

    /** T20. 지금 회원 ID로 기억을 쓰고 읽는다 */
    @Test
    fun readsAndWritesWithCurrentMember() =
        runTest {
            val repository = repository { MEMBER }

            repository.rememberOpened(WEEK)

            assertEquals(listOf(MEMBER to WEEK), store.writes)
            assertEquals(WEEK, repository.lastOpenedWeek())
            assertEquals(listOf<Long?>(MEMBER, MEMBER), store.reads)
        }

    /** T20. 회원 ID를 읽지 못하거나 로그아웃 상태이면 기억이 없는 것으로 보고 쓰지 않는다 */
    @Test
    fun memberLookupFailure_treatedAsNoMemory() =
        runTest {
            store.values[MEMBER] = WEEK
            val failing = repository { throw IOException("저장소를 읽지 못함") }
            val signedOut = repository { null }

            assertNull(failing.lastOpenedWeek())
            assertNull(signedOut.lastOpenedWeek())
            failing.rememberOpened(WEEK.plusWeeks(1))
            signedOut.rememberOpened(WEEK.plusWeeks(1))

            assertTrue(store.writes.isEmpty())
            assertEquals(listOf<Long?>(null, null), store.reads)
        }

    /** T17(리뷰 W1). 지난 알림으로 이전 리포트를 열어도 기억한 최신 주는 바뀌지 않는다 */
    @Test
    fun olderWeek_doesNotOverwriteLaterMemory() =
        runTest {
            val repository = repository { MEMBER }
            repository.rememberOpened(WEEK.plusWeeks(1))

            repository.rememberOpened(WEEK)
            repository.rememberOpened(WEEK.plusWeeks(1))

            assertEquals(WEEK.plusWeeks(1), repository.lastOpenedWeek())
            assertEquals(listOf(MEMBER to WEEK.plusWeeks(1)), store.writes)
        }

    private class FixedSource : WeeklyReportSource {
        override suspend fun latest(): WeeklyReportLoad = WeeklyReportLoad.Loaded(FakeWeeklyReportRepository.report(WEEK.plusWeeks(1)))

        override suspend fun ofWeek(weekStartDate: LocalDate): WeeklyReportLoad =
            WeeklyReportLoad.Loaded(FakeWeeklyReportRepository.report(weekStartDate))
    }

    companion object {
        const val MEMBER = 7L
        val WEEK: LocalDate = LocalDate.of(2026, 11, 9)

        /** 다른 테스트가 같은 조립을 쓰도록 둔다(T18) */
        fun repositoryWith(
            store: WeeklyReportSeenStore,
            latestWeek: LocalDate,
        ) = DefaultWeeklyReportRepository(
            source =
                object : WeeklyReportSource {
                    override suspend fun latest(): WeeklyReportLoad = WeeklyReportLoad.Loaded(FakeWeeklyReportRepository.report(latestWeek))

                    override suspend fun ofWeek(weekStartDate: LocalDate): WeeklyReportLoad =
                        WeeklyReportLoad.Loaded(FakeWeeklyReportRepository.report(weekStartDate))
                },
            seenStore = store,
            currentMember =
                object : CurrentMemberProvider {
                    override suspend fun currentMemberId(): Long = MEMBER
                },
            healthGoals = { null },
        )
    }
}
