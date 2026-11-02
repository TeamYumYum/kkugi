package com.nyamnyam.feature.home.data

import com.nyamnyam.feature.home.ui.widget.WidgetFixtures
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class SharedPreferencesHomeWidgetCacheTest {
    private val context = RuntimeEnvironment.getApplication()
    private val cache = SharedPreferencesHomeWidgetCache(context)

    @Test
    fun roundTripsAndClears() =
        runTest {
            val snapshot = WidgetFixtures.snapshot()
            cache.write(snapshot)
            assertEquals(snapshot, cache.read())
            cache.clear()
            assertNull(cache.read())
        }

    @Test
    fun roundTripsMissingTarget() =
        runTest {
            val snapshot = WidgetFixtures.snapshot().copy(targetKcal = null)
            cache.write(snapshot)
            assertEquals(snapshot, cache.read())
        }

    @Test
    fun ignoresIncompleteEntry() =
        runTest {
            context
                .getSharedPreferences("home_widget", 0)
                .edit()
                .clear()
                .putLong("member_id", WidgetFixtures.MEMBER)
                .commit()
            assertNull(cache.read())
        }
}
