package com.nyamnyam.core.badge

import com.nyamnyam.core.auth.CurrentMemberProvider
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** S15P31E101-675. 식사·운동·성장이 함께 쓰는 "보여 준 뱃지" 기록 */
@RunWith(RobolectricTestRunner::class)
class SharedPreferencesShownBadgeStoreTest {
    private val context = RuntimeEnvironment.getApplication()

    private fun store(memberId: Long?) =
        SharedPreferencesShownBadgeStore(
            context,
            object : CurrentMemberProvider {
                override suspend fun currentMemberId(): Long? = memberId
            },
        )

    // 적은 적이 없으면 null이고, 여러 번 적으면 더해진다. 빈 집합도 "기록을 만들었음"으로 남는다
    @Test
    fun remembersAndAddsCodes() =
        runTest {
            assertNull(store(MEMBER_A).read())

            store(MEMBER_A).remember(emptySet())
            assertEquals(emptySet<String>(), store(MEMBER_A).read())

            store(MEMBER_A).remember(setOf("DIET_STREAK_3_DAYS"))
            store(MEMBER_A).remember(setOf("DIET_STREAK_7_DAYS"))
            assertEquals(setOf("DIET_STREAK_3_DAYS", "DIET_STREAK_7_DAYS"), store(MEMBER_A).read())
        }

    // 식사·운동 화면은 기록이 없으면 만들지 않는다. 먼저 만들면 성장 탭이 예전 뱃지를 줄줄이 띄우기 때문이다
    @Test
    fun rememberIfStartedDoesNotCreateRecord() =
        runTest {
            store(MEMBER_A).rememberIfStarted(setOf("FIRST_MEAL"))
            assertNull(store(MEMBER_A).read())
        }

    // 기록이 있으면 식사·운동 화면이 본 뱃지를 더한다. 그래서 성장 탭이 같은 뱃지를 다시 띄우지 않는다
    @Test
    fun rememberIfStartedAddsWhenRecordExists() =
        runTest {
            store(MEMBER_A).remember(setOf("FIRST_MEAL"))
            store(MEMBER_A).rememberIfStarted(setOf("DIET_STREAK_3_DAYS"))
            assertEquals(setOf("FIRST_MEAL", "DIET_STREAK_3_DAYS"), store(MEMBER_A).read())
        }

    // 같은 기기에서 계정을 바꾸면 앞 회원의 기록이 뒤 회원에게 보이지 않고, 뒤 회원이 적으면 앞 회원 기록은 남지 않는다
    @Test
    fun otherMemberDoesNotSeeRecord() =
        runTest {
            store(MEMBER_A).remember(setOf("FIRST_MEAL"))
            assertNull(store(MEMBER_B).read())

            store(MEMBER_B).rememberIfStarted(setOf("FIRST_WORKOUT"))
            assertNull(store(MEMBER_B).read())

            store(MEMBER_B).remember(setOf("FIRST_WORKOUT"))
            assertEquals(setOf("FIRST_WORKOUT"), store(MEMBER_B).read())
            assertNull(store(MEMBER_A).read())
        }

    @Test
    fun signedOutReadsAndWritesNothing() =
        runTest {
            store(null).remember(setOf("FIRST_MEAL"))
            assertNull(store(null).read())
            assertNull(store(MEMBER_A).read())
        }

    // 로그아웃하면 비우고, 탈퇴는 그 회원의 기록일 때만 비운다
    @Test
    fun cleanersClearRecord() =
        runTest {
            store(MEMBER_A).remember(setOf("FIRST_MEAL"))
            store(MEMBER_A).clearOnSignOut()
            assertNull(store(MEMBER_A).read())

            store(MEMBER_A).remember(setOf("FIRST_MEAL"))
            store(MEMBER_A).clear(MEMBER_B)
            assertEquals(setOf("FIRST_MEAL"), store(MEMBER_A).read())
            store(MEMBER_A).clear(MEMBER_A)
            assertNull(store(MEMBER_A).read())
        }

    private companion object {
        const val MEMBER_A = 1L
        const val MEMBER_B = 2L
    }
}
