package com.nyamnyam.feature.home.ui.widget

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 로그아웃·탈퇴 때 위젯 표시값 지우기(플랜 S15P31E101-448 T11, D5) */
class HomeWidgetCleanerTest {
    private val cache = FakeHomeWidgetCache(WidgetFixtures.snapshot())
    private val updater = CountingUpdater(cache)
    private val cleaner = HomeWidgetCleaner(updater)

    @Test
    fun clearOnSignOut() =
        runTest {
            cleaner.clearOnSignOut()

            assertNull(cache.read())
            assertEquals(1, updater.requests)
        }

    @Test
    fun clear() =
        runTest {
            cleaner.clear(memberId = WidgetFixtures.MEMBER)

            assertNull(cache.read())
            assertEquals(1, updater.requests)
        }

    /** 여러 번 불러도 결과가 같다(MemberLocalDataCleaner 계약) */
    @Test
    fun repeatedCallsAreSafe() =
        runTest {
            cleaner.clearOnSignOut()
            cleaner.clearOnSignOut()

            assertNull(cache.read())
            assertEquals(2, updater.requests)
        }
}

internal class CountingUpdater(
    private val cache: FakeHomeWidgetCache,
) : HomeWidgetUpdater {
    var requests = 0
        private set

    override fun requestUpdate() {
        requests++
    }

    override suspend fun clearAndUpdate() {
        cache.clear()
        requestUpdate()
    }

    override suspend fun resumeAfterSignIn() = Unit

    override suspend fun updateNow() = Unit
}
