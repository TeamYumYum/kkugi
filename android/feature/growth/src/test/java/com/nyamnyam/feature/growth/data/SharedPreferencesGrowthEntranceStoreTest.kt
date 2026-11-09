package com.nyamnyam.feature.growth.data

import com.nyamnyam.feature.growth.data.model.EntranceMemory
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.time.LocalDate

/** 플랜 S15P31E101-253 T23. 본 날과 축하한 주를 기기에 저장하고 다시 읽는다(설계 결정 19). */
@RunWith(RobolectricTestRunner::class)
class SharedPreferencesGrowthEntranceStoreTest {
    private val context = RuntimeEnvironment.getApplication()

    @Test
    fun remembersSeenDayAndCelebratedWeek() =
        runTest {
            assertEquals(
                EntranceMemory(lastSeenOn = null, celebratedWeek = null),
                SharedPreferencesGrowthEntranceStore(context).read(MEMBER_A),
            )

            SharedPreferencesGrowthEntranceStore(context).remember(
                memberId = MEMBER_A,
                seenOn = LocalDate.of(2026, 10, 21),
                celebratedWeek = LocalDate.of(2026, 10, 19),
                dietDays = 7,
                dietLongestDays = 7,
            )
            // 축하 없이 다시 보면 본 날만 바뀌고 축하한 주는 그대로다
            SharedPreferencesGrowthEntranceStore(context).remember(
                memberId = MEMBER_A,
                seenOn = LocalDate.of(2026, 10, 22),
                celebratedWeek = null,
                dietDays = 8,
                dietLongestDays = 8,
            )

            assertEquals(
                EntranceMemory(
                    lastSeenOn = LocalDate.of(2026, 10, 22),
                    celebratedWeek = LocalDate.of(2026, 10, 19),
                    lastSeenDietDays = 8,
                    lastSeenDietLongestDays = 8,
                ),
                SharedPreferencesGrowthEntranceStore(context).read(MEMBER_A),
            )
        }

    // 플랜 S15P31E101-260 T13. 이번에 보여 준 식단 일수와 최고 기록을 저장하고 그대로 다시 읽는다(설계 결정 4)
    @Test
    fun readsBackSeenDietValues() =
        runTest {
            SharedPreferencesGrowthEntranceStore(context).remember(
                memberId = MEMBER_A,
                seenOn = LocalDate.of(2026, 10, 21),
                celebratedWeek = null,
                dietDays = 9,
                dietLongestDays = 12,
            )

            val memory = SharedPreferencesGrowthEntranceStore(context).read(MEMBER_A)
            assertEquals(9, memory.lastSeenDietDays)
            assertEquals(12, memory.lastSeenDietLongestDays)
        }

    // 플랜 S15P31E101-260 T14. 이 기능이 생기기 전에 저장된 값에는 새 키가 없다. 그때는 "아직 본 적 없음"으로 읽어야 한다
    @Test
    fun missingNewKeysReadAsNull() =
        runTest {
            // 예전 판이 쓰던 키 두 개만 직접 넣는다. 주인은 지금 회원으로 맞춰 둔다
            context
                .getSharedPreferences("growth_entrance", android.content.Context.MODE_PRIVATE)
                .edit()
                .putLong("member_id", MEMBER_A)
                .putString("last_seen_on", "2026-10-21")
                .putString("celebrated_week", "2026-10-19")
                .commit()

            val memory = SharedPreferencesGrowthEntranceStore(context).read(MEMBER_A)
            assertEquals(LocalDate.of(2026, 10, 21), memory.lastSeenOn)
            assertEquals(LocalDate.of(2026, 10, 19), memory.celebratedWeek)
            assertNull(memory.lastSeenDietDays)
            assertNull(memory.lastSeenDietLongestDays)
        }

    // 플랜 S15P31E101-260 T25(리뷰 F1). 계정을 바꾸면 앞 회원의 값을 읽지 않는다
    @Test
    fun otherMemberDoesNotSeePreviousMemberValues() =
        runTest {
            SharedPreferencesGrowthEntranceStore(context).remember(
                memberId = MEMBER_A,
                seenOn = LocalDate.of(2026, 10, 21),
                celebratedWeek = LocalDate.of(2026, 10, 19),
                dietDays = 9,
                dietLongestDays = 12,
            )

            // 회원 B가 같은 기기에서 로그인하면 아무것도 기억하지 않은 상태여야 한다
            val forB = SharedPreferencesGrowthEntranceStore(context).read(MEMBER_B)
            assertNull(forB.lastSeenOn)
            assertNull(forB.lastSeenDietDays)
            assertNull(forB.lastSeenDietLongestDays)

            // 로그아웃 상태(회원 없음)에서도 읽히지 않는다
            assertNull(SharedPreferencesGrowthEntranceStore(context).read(null).lastSeenDietDays)

            // B가 보고 나면 A의 값은 사라진다
            SharedPreferencesGrowthEntranceStore(context).remember(
                memberId = MEMBER_B,
                seenOn = LocalDate.of(2026, 10, 22),
                celebratedWeek = null,
                dietDays = 0,
                dietLongestDays = 0,
            )
            assertEquals(0, SharedPreferencesGrowthEntranceStore(context).read(MEMBER_B).lastSeenDietDays)
            assertNull(SharedPreferencesGrowthEntranceStore(context).read(MEMBER_A).lastSeenDietDays)
        }

    /** 플랜 S15P31E101-286 T8. 탈퇴 정리는 그 회원의 기억을 지우고, 다른 회원으로는 지우지 않는다 */
    @Test
    fun clearForgetsMemory() =
        runTest {
            val store = SharedPreferencesGrowthEntranceStore(context)
            store.remember(
                memberId = MEMBER_A,
                seenOn = LocalDate.of(2026, 10, 21),
                celebratedWeek = LocalDate.of(2026, 10, 19),
                dietDays = 7,
                dietLongestDays = 7,
            )

            store.clear(memberId = MEMBER_A + 1)
            assertEquals(LocalDate.of(2026, 10, 21), store.read(MEMBER_A).lastSeenOn)

            store.clear(memberId = MEMBER_A)
            assertEquals(
                EntranceMemory(lastSeenOn = null, celebratedWeek = null),
                SharedPreferencesGrowthEntranceStore(context).read(MEMBER_A),
            )
        }

    // T11. 띄워 준 뱃지 종류를 적고 다시 읽는다. 여러 번 적으면 더해진다(S15P31E101-301 설계 결정 5)
    @Test
    fun remembersShownBadgeCodes() =
        runTest {
            // 적은 적이 없으면 null이다. "아직 아무것도 안 띄움"(빈 집합)과 구분해야 한다
            assertNull(SharedPreferencesGrowthEntranceStore(context).read(MEMBER_A).shownBadgeCodes)

            SharedPreferencesGrowthEntranceStore(context).rememberShownBadges(MEMBER_A, setOf("DIET_STREAK_3_DAYS"))
            SharedPreferencesGrowthEntranceStore(context).rememberShownBadges(MEMBER_A, setOf("DIET_STREAK_7_DAYS"))

            assertEquals(
                setOf("DIET_STREAK_3_DAYS", "DIET_STREAK_7_DAYS"),
                SharedPreferencesGrowthEntranceStore(context).read(MEMBER_A).shownBadgeCodes,
            )
        }

    // T12. 같은 기기에서 계정을 바꾸면 앞 회원이 본 기록이 뒤 회원에게 보이지 않는다
    @Test
    fun otherMemberDoesNotSeeShownBadges() =
        runTest {
            SharedPreferencesGrowthEntranceStore(context).rememberShownBadges(MEMBER_A, setOf("DIET_STREAK_3_DAYS"))

            assertNull(SharedPreferencesGrowthEntranceStore(context).read(MEMBER_B).shownBadgeCodes)

            // 뒤 회원이 적으면 앞 회원의 기록이 남지 않는다
            SharedPreferencesGrowthEntranceStore(context).rememberShownBadges(MEMBER_B, setOf("DIET_STREAK_7_DAYS"))
            assertEquals(setOf("DIET_STREAK_7_DAYS"), SharedPreferencesGrowthEntranceStore(context).read(MEMBER_B).shownBadgeCodes)
            assertNull(SharedPreferencesGrowthEntranceStore(context).read(MEMBER_A).shownBadgeCodes)
        }

    @Test
    fun emptyBadgeMemorySurvivesEntranceWrite() =
        runTest {
            val store = SharedPreferencesGrowthEntranceStore(context)
            store.rememberShownBadges(MEMBER_A, emptySet())
            store.remember(MEMBER_A, LocalDate.of(2026, 10, 21), null, 0, 0)

            assertEquals(emptySet<String>(), SharedPreferencesGrowthEntranceStore(context).read(MEMBER_A).shownBadgeCodes)
        }

    // T1. 로그아웃하면 연출 기억이 남지 않는다(S15P31E101-306)
    @Test
    fun signOutClearsEntranceMemory() =
        runTest {
            SharedPreferencesGrowthEntranceStore(context).remember(
                memberId = MEMBER_A,
                seenOn = LocalDate.of(2026, 10, 21),
                celebratedWeek = LocalDate.of(2026, 10, 19),
                dietDays = 7,
                dietLongestDays = 9,
            )

            SharedPreferencesGrowthEntranceStore(context).clearOnSignOut()

            assertEquals(
                EntranceMemory(lastSeenOn = null, celebratedWeek = null),
                SharedPreferencesGrowthEntranceStore(context).read(MEMBER_A),
            )
        }

    // T2. 띄운 뱃지 기록도 지운다. 빈 집합이 아니라 null이어야 과거 뱃지를 다시 띄우지 않는다(S15P31E101-301 설계 결정 3)
    @Test
    fun signOutClearsShownBadges() =
        runTest {
            SharedPreferencesGrowthEntranceStore(context).rememberShownBadges(MEMBER_A, setOf("DIET_STREAK_3_DAYS"))

            SharedPreferencesGrowthEntranceStore(context).clearOnSignOut()

            assertNull(SharedPreferencesGrowthEntranceStore(context).read(MEMBER_A).shownBadgeCodes)
        }

    // T3. 로그아웃한 뒤 다른 회원으로 로그인해도 앞 회원의 기억이 남지 않는다
    @Test
    fun signOutLeavesNothingForNextMember() =
        runTest {
            SharedPreferencesGrowthEntranceStore(context).remember(
                memberId = MEMBER_A,
                seenOn = LocalDate.of(2026, 10, 21),
                celebratedWeek = LocalDate.of(2026, 10, 19),
                dietDays = 7,
                dietLongestDays = 9,
            )

            SharedPreferencesGrowthEntranceStore(context).clearOnSignOut()

            assertEquals(
                EntranceMemory(lastSeenOn = null, celebratedWeek = null),
                SharedPreferencesGrowthEntranceStore(context).read(MEMBER_B),
            )
        }

    // T4. 여러 번 불려도 결과가 같아야 한다(MemberLocalDataCleaner 규약)
    @Test
    fun repeatedSignOutIsSafe() =
        runTest {
            SharedPreferencesGrowthEntranceStore(context).clearOnSignOut()
            SharedPreferencesGrowthEntranceStore(context).clearOnSignOut()

            assertEquals(
                EntranceMemory(lastSeenOn = null, celebratedWeek = null),
                SharedPreferencesGrowthEntranceStore(context).read(MEMBER_A),
            )
        }

    private companion object {
        const val MEMBER_A = 1L
        const val MEMBER_B = 2L
    }

    @Test
    fun readsBackSeenWorkoutValues() =
        runTest {
            val store = SharedPreferencesGrowthEntranceStore(context)
            store.remember(MEMBER_A, LocalDate.of(2026, 11, 6), null, 7, 9, 3, 4)
            val memory = SharedPreferencesGrowthEntranceStore(context).read(MEMBER_A)
            assertEquals(3, memory.lastSeenWorkoutWeeks)
            assertEquals(4, memory.lastSeenWorkoutLongestWeeks)
            assertNull(store.read(MEMBER_A + 1).lastSeenWorkoutWeeks)
            store.clearOnSignOut()
            assertNull(store.read(MEMBER_A).lastSeenWorkoutLongestWeeks)
        }

    @Test
    fun missingWorkoutKeysReadAsNull() =
        runTest {
            SharedPreferencesGrowthEntranceStore(context).remember(MEMBER_A, LocalDate.of(2026, 11, 6), null, 7, 9)
            val memory = SharedPreferencesGrowthEntranceStore(context).read(MEMBER_A)
            assertNull(memory.lastSeenWorkoutWeeks)
            assertNull(memory.lastSeenWorkoutLongestWeeks)
        }
}
