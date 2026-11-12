package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.generated.model.WeeklyWorkoutGoalPutRequest
import com.nyamnyam.feature.workout.data.FakeWeeklyCoachingService.Companion.goalError
import com.nyamnyam.feature.workout.data.FakeWeeklyCoachingService.Companion.goalJson
import com.nyamnyam.feature.workout.data.FakeWeeklyCoachingService.Companion.goalResponse
import com.nyamnyam.feature.workout.data.FakeWeeklyCoachingService.Companion.historyResponse
import com.nyamnyam.feature.workout.data.model.GoalHistoryWeek
import com.nyamnyam.feature.workout.data.model.GoalProgress
import com.nyamnyam.feature.workout.data.model.GoalWeek
import com.nyamnyam.feature.workout.data.model.WeeklyGoal
import com.nyamnyam.feature.workout.data.model.WorkoutStreak
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** 플랜 S15P31E101-358 T1-T3과 리뷰 F1·F3. 응답을 붙잡아 두는 대역으로 요청 중 회원 전환과 조회·저장 순서 역전을 만든다 */
class DefaultWeeklyWorkoutRepositoryTest {
    private var memberId: Long? = 1L
    private val coaching = FakeWeeklyCoachingService()
    private val growth = FakeWeeklyGrowthService()
    private val checkedAt = Instant.parse("2026-10-27T09:12:00Z")
    private val repository = DefaultWeeklyWorkoutRepository(coaching, growth, Clock.fixed(checkedAt, ZoneOffset.UTC)) { memberId }

    /** T1: 처음 정하면 이번 주 1회(첫 주), 다음 주 고른 횟수다. 보낸 본문과 보관 값을 본다 */
    @Test
    fun setGoalMapsResponse() =
        runTest {
            coaching.put = { goalResponse(goalJson(thisWeek = 1, nextWeek = 4, firstWeek = true)) }

            val goal = repository.setGoal(4)

            val expected =
                WeeklyGoal(
                    configured = true,
                    thisWeek = GoalWeek(LocalDate.parse("2026-10-26"), 1, firstWeek = true),
                    nextWeek = GoalWeek(LocalDate.parse("2026-11-02"), 4, firstWeek = false),
                    progress = GoalProgress(0, achieved = false),
                )
            assertEquals(expected, goal)
            assertEquals(listOf(WeeklyWorkoutGoalPutRequest(4)), coaching.putBodies)
            assertEquals(expected, repository.lastGoal())
        }

    /** 플랜 S15P31E101-644 T9: 이력의 주별 목표와 달성 여부를 그대로 옮기고, 판정이 없는 주는 null이다 */
    @Test
    fun historyMapsTargetCount() =
        runTest {
            coaching.history = {
                historyResponse(
                    """{"from":"2026-09-28","to":"2026-10-28","weeks":[""" +
                        """{"weekStartDate":"2026-10-19","achieved":true,"achievedOn":"2026-10-23","targetCount":3},""" +
                        """{"weekStartDate":"2026-10-26","achieved":null,"achievedOn":null,"targetCount":null}]}""",
                )
            }

            val history = repository.getHistory()

            assertEquals(LocalDate.parse("2026-10-28"), history.to)
            assertEquals(
                listOf(
                    GoalHistoryWeek(LocalDate.parse("2026-10-19"), achieved = true, targetCount = 3),
                    GoalHistoryWeek(LocalDate.parse("2026-10-26"), achieved = null, targetCount = null),
                ),
                history.weeks,
            )
        }

    /** T2: 범위 오류 코드를 그대로 던지고 보관 값은 바꾸지 않는다 */
    @Test
    fun setGoalOutOfRangeThrows() =
        runTest {
            val before = repository.getGoal()
            coaching.put = { goalError(400, "WEEKLY_WORKOUT_GOAL_OUT_OF_RANGE") }

            assertFails("WEEKLY_WORKOUT_GOAL_OUT_OF_RANGE") { repository.setGoal(8) }
            assertEquals(before, repository.lastGoal())
            assertEquals(false, before.configured)
            assertNull(before.progress)
        }

    /** T3: 마지막 스트릭은 받은 회원에게만 보인다. 계정이 바뀌거나 로그아웃하면 null이다. 받은 시각을 함께 둔다(S15P31E101-668 T1) */
    @Test
    fun streakKeepsLastServerValuePerMember() =
        runTest {
            assertNull(repository.lastStreak())

            assertEquals(WorkoutStreak(3, LocalDate.parse("2026-10-19"), checkedAt), repository.getStreak())
            assertEquals(WorkoutStreak(3, LocalDate.parse("2026-10-19"), checkedAt), repository.lastStreak())

            memberId = 2L
            assertNull(repository.lastStreak())
            memberId = null
            assertNull(repository.lastStreak())
        }

    /** 리뷰 F1: 요청 중 다른 회원으로 바뀌거나 로그아웃하면 응답을 버리고 실패로 알린다. 새 회원에게 앞 회원의 값이 보이지 않는다 */
    @Test
    fun responseForPreviousMemberIsDiscarded() =
        runTest {
            for (next in listOf(2L, null)) {
                memberId = 1L
                val gate = CompletableDeferred<Unit>()
                growth.before = { gate.await() }
                coaching.get = {
                    gate.await()
                    goalResponse(goalJson(3, 3))
                }
                val streak = async { runCatching { repository.getStreak() } }
                val goal = async { runCatching { repository.getGoal() } }
                runCurrent()

                memberId = next
                gate.complete(Unit)

                assertEquals(ApiException.UNKNOWN, (streak.await().exceptionOrNull() as ApiException).code)
                assertEquals(ApiException.UNKNOWN, (goal.await().exceptionOrNull() as ApiException).code)
                assertNull(repository.lastStreak())
                assertNull(repository.lastGoal())
                memberId = 1L
                assertNull(repository.lastStreak())
                assertNull(repository.lastGoal())
            }
        }

    /** 리뷰 F3: 저장보다 먼저 시작한 조회가 늦게 끝나면 저장 결과를 돌려주고 보관 값도 저장 결과로 남는다 */
    @Test
    fun staleGoalReadDoesNotOverwriteSave() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            coaching.get = {
                gate.await()
                goalResponse(goalJson(3, 3))
            }
            coaching.put = { goalResponse(goalJson(3, 5)) }

            val read = async { repository.getGoal() }
            runCurrent()
            val saved = repository.setGoal(5)
            gate.complete(Unit)

            assertEquals(saved, read.await())
            assertEquals(5, repository.lastGoal()?.nextWeek?.targetCount)
        }

    private suspend fun assertFails(
        code: String,
        block: suspend () -> Unit,
    ) {
        try {
            block()
            fail("$code 오류가 나지 않았다")
        } catch (e: ApiException) {
            assertEquals(code, e.code)
        }
    }
}
