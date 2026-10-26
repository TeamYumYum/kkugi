package com.nyamnyam.feature.growth.data

import com.nyamnyam.feature.growth.data.model.EntranceMemory
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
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
            assertEquals(EntranceMemory(lastSeenOn = null, celebratedWeek = null), SharedPreferencesGrowthEntranceStore(context).read())

            SharedPreferencesGrowthEntranceStore(
                context,
            ).remember(seenOn = LocalDate.of(2026, 10, 21), celebratedWeek = LocalDate.of(2026, 10, 19))
            // 축하 없이 다시 보면 본 날만 바뀌고 축하한 주는 그대로다
            SharedPreferencesGrowthEntranceStore(context).remember(seenOn = LocalDate.of(2026, 10, 22), celebratedWeek = null)

            assertEquals(
                EntranceMemory(lastSeenOn = LocalDate.of(2026, 10, 22), celebratedWeek = LocalDate.of(2026, 10, 19)),
                SharedPreferencesGrowthEntranceStore(context).read(),
            )
        }
}
