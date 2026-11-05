package com.nyamnyam.feature.coaching.data

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.time.LocalDate

/** 플랜 S15P31E101-461 T10. 열어 본 주는 회원별로 기억한다(설계 결정 D7) */
@RunWith(RobolectricTestRunner::class)
class SharedPreferencesWeeklyReportSeenStoreTest {
    private val context = RuntimeEnvironment.getApplication()
    private val week = LocalDate.of(2026, 11, 9)

    /** T10 */
    @Test
    fun memberScoped() =
        runTest {
            SharedPreferencesWeeklyReportSeenStore(context).remember(MEMBER_1, week)

            assertEquals(week, SharedPreferencesWeeklyReportSeenStore(context).read(MEMBER_1))
            assertNull(SharedPreferencesWeeklyReportSeenStore(context).read(MEMBER_2))
            assertNull(SharedPreferencesWeeklyReportSeenStore(context).read(null))
        }

    @Test
    fun nullMember_notRemembered_and_clearRemovesOwnerOnly() =
        runTest {
            val store = SharedPreferencesWeeklyReportSeenStore(context)
            store.remember(null, week)
            assertNull(store.read(MEMBER_1))

            store.remember(MEMBER_1, week)
            store.clear(MEMBER_2)
            assertEquals(week, store.read(MEMBER_1))
            store.clear(MEMBER_1)
            assertNull(store.read(MEMBER_1))
        }

    private companion object {
        const val MEMBER_1 = 1L
        const val MEMBER_2 = 2L
    }
}
