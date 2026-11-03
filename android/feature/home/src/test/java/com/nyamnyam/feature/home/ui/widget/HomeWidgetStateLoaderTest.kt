package com.nyamnyam.feature.home.ui.widget

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.workout.TodayWorkout
import com.nyamnyam.core.workout.TodayWorkoutReader
import com.nyamnyam.feature.home.data.FakeHomeRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/** 위젯 상태 불러오기(플랜 S15P31E101-448 T16). 받은 값의 저장과 로그아웃 중 받은 값의 버림을 본다 */
class HomeWidgetStateLoaderTest {
    private val clock = Clock.fixed(Instant.parse("2026-10-21T03:05:00Z"), ZoneOffset.UTC)
    private val repository = FakeHomeRepository()

    @Test
    fun savesFreshValues() =
        runTest {
            val cache = FakeHomeWidgetCache()
            val loader = loader(SequenceMemberProvider(WidgetFixtures.MEMBER), cache)

            val state = loader.load()

            assertTrue(state is HomeWidgetState.Content)
            assertEquals(1, cache.writes)
            assertEquals(1280, cache.read()?.intakeKcal)
        }

    @Test
    fun usesCacheWhenOffline() =
        runTest {
            repository.error = ApiException(status = null, code = ApiException.NETWORK)
            val cache = FakeHomeWidgetCache(WidgetFixtures.snapshot(date = "2026-10-21", loadedAt = "2026-10-21T01:00:00Z"))
            val loader = loader(SequenceMemberProvider(WidgetFixtures.MEMBER), cache)

            val state = loader.load() as HomeWidgetState.Content

            assertEquals(0, cache.writes)
            assertEquals(java.time.LocalTime.of(10, 0), state.staleAt)
        }

    /** 로그아웃 정리기가 토큰을 지우기 전에 시작한 갱신이 이전 회원의 값을 다시 저장하지 않는다 */
    @Test
    fun discardsValuesFetchedDuringSignOut() =
        runTest {
            val cache = FakeHomeWidgetCache()
            val loader = loader(SequenceMemberProvider(WidgetFixtures.MEMBER, null), cache)

            val state = loader.load()

            assertEquals(HomeWidgetState.SignedOut, state)
            assertEquals(0, cache.writes)
        }

    /** 로그아웃 상태에서는 서버를 부르지 않는다 */
    @Test
    fun skipsFetchWhenSignedOut() =
        runTest {
            val loader = loader(SequenceMemberProvider(null), FakeHomeWidgetCache())

            assertEquals(HomeWidgetState.SignedOut, loader.load())
            assertEquals(0, repository.calls)
        }

    /** T8: 칼로리와 함께 이 폰의 오늘 운동을 담는다 */
    @Test
    fun contentCarriesWorkout() =
        runTest {
            val reader = FakeTodayWorkoutReader(TodayWorkout.Planned("가슴"))
            val loader = loader(SequenceMemberProvider(WidgetFixtures.MEMBER), FakeHomeWidgetCache(), reader)

            val state = loader.load() as HomeWidgetState.Content

            assertEquals(TodayWorkout.Planned("가슴"), state.workout)
        }

    /** T9: 오늘 운동을 읽지 못해도 칼로리와 스트릭은 보인다 */
    @Test
    fun workoutFailureKeepsContent() =
        runTest {
            val reader = FakeTodayWorkoutReader(error = IllegalStateException("db"))
            val loader = loader(SequenceMemberProvider(WidgetFixtures.MEMBER), FakeHomeWidgetCache(), reader)

            val state = loader.load() as HomeWidgetState.Content

            assertNull(state.workout)
            assertEquals(1, reader.reads)
        }

    /** 연결이 없어 저장된 칼로리를 보일 때도 오늘 운동은 이 폰에서 읽어 보인다 */
    @Test
    fun offlineStillReadsWorkout() =
        runTest {
            repository.error = ApiException(status = null, code = ApiException.NETWORK)
            val cache = FakeHomeWidgetCache(WidgetFixtures.snapshot(date = "2026-10-21", loadedAt = "2026-10-21T01:00:00Z"))
            val reader = FakeTodayWorkoutReader(TodayWorkout.InProgress("하체", 2, 9))
            val loader = loader(SequenceMemberProvider(WidgetFixtures.MEMBER), cache, reader)

            val state = loader.load() as HomeWidgetState.Content

            assertEquals(TodayWorkout.InProgress("하체", 2, 9), state.workout)
        }

    /** 읽는 동안 로그아웃했으면 읽은 오늘 운동을 보이지 않는다. 로그아웃 상태에서는 읽지도 않는다 */
    @Test
    fun dropsWorkoutReadDuringSignOut() =
        runTest {
            repository.error = ApiException(status = null, code = ApiException.NETWORK)
            val reader = FakeTodayWorkoutReader(TodayWorkout.Planned("가슴"))

            assertEquals(
                HomeWidgetState.SignedOut,
                loader(SequenceMemberProvider(WidgetFixtures.MEMBER, null), FakeHomeWidgetCache(), reader).load(),
            )
            assertEquals(HomeWidgetState.SignedOut, loader(SequenceMemberProvider(null), FakeHomeWidgetCache(), reader).load())
            assertEquals(1, reader.reads)
        }

    private fun loader(
        members: SequenceMemberProvider,
        cache: FakeHomeWidgetCache,
        reader: TodayWorkoutReader = FakeTodayWorkoutReader(TodayWorkout.None),
    ) = HomeWidgetStateLoader(members, FakeSessionStore(), repository, cache, reader, clock)
}
