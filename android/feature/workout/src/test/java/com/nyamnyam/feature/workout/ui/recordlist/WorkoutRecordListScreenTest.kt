package com.nyamnyam.feature.workout.ui.recordlist

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.data.model.WorkoutRecordSummary
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.OffsetDateTime

/** 플랜 S15P31E101-644 T25-T27. 시안 W10의 주 머리·줄·새 기록 배지와 W15 빈 상태 */
@RunWith(RobolectricTestRunner::class)
class WorkoutRecordListScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val today = LocalDate.parse("2026-10-28")

    /**
     * T25. 이번 주 머리는 "3회 중 2회"로 읽히고, 줄에 "52분 · 5종목", PR 기록에만 종목 이름이 든 "새 기록"이 붙는다(리뷰 R1 F5·R2 F6).
     * 줄을 누르면 그 기록을 연다
     */
    @Test
    fun weekHeaderRowAndPrBadge() {
        val push = record("push", "푸시 데이", "2026-10-27T19:02:00+09:00", 52, 5, listOf("벤치프레스"))
        val pull = record("pull", "풀 데이", "2026-10-26T19:00:00+09:00", 47, 4)
        var opened: WorkoutRecordSummary? = null
        show(
            WorkoutRecordListUiState(
                today = today,
                isLoading = false,
                items = listOf(push, pull),
                goals = mapOf(LocalDate.parse("2026-10-26") to RecordWeekGoal(3, achieved = null)),
            ),
            onOpen = { opened = it },
        )

        composeRule.onNodeWithContentDescription("이번 주, 10월 26일부터 11월 1일까지, 3회 중 2회").assertIsDisplayed()
        composeRule.onNodeWithText("52분 · 5종목", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("47분 · 4종목", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("새 기록: 벤치프레스", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithContentDescription("새 기록", substring = true, useUnmergedTree = true).assertCountEquals(1)
        composeRule.onAllNodesWithText("kcal", substring = true, useUnmergedTree = true).assertCountEquals(0)

        composeRule.onNodeWithText("푸시 데이", useUnmergedTree = true).performClick()
        assertEquals(push, opened)
    }

    /** T26. 목표를 모르면 횟수만 읽고, 서버가 달성으로 판정한 지난주는 "목표 달성"을 함께 읽는다 */
    @Test
    fun goalNullOmitsTarget() {
        val last =
            listOf(
                record("a", "푸시 데이", "2026-10-23T19:00:00+09:00", 45, 4),
                record("b", "풀 데이", "2026-10-21T19:00:00+09:00", 50, 5),
                record("c", "하체", "2026-10-19T19:00:00+09:00", 49, 5),
            )
        val older = record("d", "푸시 데이", "2026-10-14T19:00:00+09:00", 51, 5)
        show(
            WorkoutRecordListUiState(
                today = today,
                isLoading = false,
                items = last + older,
                goals = mapOf(LocalDate.parse("2026-10-19") to RecordWeekGoal(3, achieved = true)),
            ),
        )

        composeRule.onNodeWithContentDescription("지난주, 10월 19일부터 10월 25일까지, 3회 중 3회, 목표 달성").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("2주 전, 10월 12일부터 10월 18일까지, 1회").assertExists()
    }

    /** S15P31E101-705. 이번 주는 서버가 센 인정 횟수를 쓰고, 목표를 넘으면 분수 대신 문장으로 적는다 */
    @Test
    fun currentWeekUsesServerCountAndOverTargetReadsAsSentence() {
        val week =
            listOf(
                record("a", "푸시 데이", "2026-10-28T09:00:00+09:00", 45, 4),
                record("b", "풀 데이", "2026-10-27T19:00:00+09:00", 50, 5),
                record("c", "하체", "2026-10-26T19:00:00+09:00", 49, 5),
            )
        show(
            WorkoutRecordListUiState(
                today = today,
                isLoading = false,
                items = week,
                goals = mapOf(LocalDate.parse("2026-10-26") to RecordWeekGoal(1, achieved = true, counted = 2)),
            ),
        )

        composeRule.onNodeWithText("목표 1회 · 2회 했어요", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("이번 주, 10월 26일부터 11월 1일까지, 목표 1회, 2회 했어요, 목표 달성").assertIsDisplayed()
    }

    /** 기록 수가 목표 이상이어도 서버 판정이 미달성이면 체크를 붙이지 않는다(리뷰 R1 F1) */
    @Test
    fun countReachingTargetWithoutServerAchievementHasNoCheck() {
        val week =
            listOf(
                record("a", "푸시 데이", "2026-10-23T19:00:00+09:00", 45, 4),
                record("b", "풀 데이", "2026-10-21T19:00:00+09:00", 50, 5),
                record("c", "하체", "2026-10-19T19:00:00+09:00", 49, 5),
            )
        show(
            WorkoutRecordListUiState(
                today = today,
                isLoading = false,
                items = week,
                goals = mapOf(LocalDate.parse("2026-10-19") to RecordWeekGoal(3, achieved = false)),
            ),
        )

        composeRule.onNodeWithContentDescription("지난주, 10월 19일부터 10월 25일까지, 3회 중 3회").assertIsDisplayed()
        composeRule.onAllNodesWithContentDescription("목표 달성", substring = true).assertCountEquals(0)
    }

    /** T28(리뷰 R2 F2). 읽은 범위에만 기록이 없고 더 앞을 읽을 수 있으면 "이 기간"으로 말하고 더 보기를 둔다 */
    @Test
    fun emptyRangeWithOlderRecordsOffersLoadMore() {
        var more = 0
        show(WorkoutRecordListUiState(today = today, isLoading = false, canLoadMore = true), onMore = { more++ })

        composeRule.onNodeWithText("이 기간에는 운동 기록이 없어요").assertIsDisplayed()
        composeRule.onNodeWithText("아직 운동 기록이 없어요").assertDoesNotExist()
        composeRule.onNodeWithText("이전 기록 더 보기").performClick()
        assertEquals(1, more)
    }

    /** T31(리뷰 R2 F4). 앞 구간을 읽지 못하면 안내와 함께 다시 누를 수 있는 더 보기가 남는다 */
    @Test
    fun moreFailedShowsNoticeAndRetry() {
        val pending = record("p", "푸시 데이", "2026-10-27T19:02:00+09:00", 52, 5)
        show(WorkoutRecordListUiState(today = today, isLoading = false, items = listOf(pending), canLoadMore = true, moreFailed = true))

        composeRule.onNodeWithText("이전 기록을 불러오지 못했어요.", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("이전 기록 더 보기").assertExists()
    }

    /** T27. 기록이 하나도 없으면 잠자는 꾸기와 두 줄만 보이고 버튼이 없다(W15) */
    @Test
    fun emptyShowsSleepingKkugiWithoutButton() {
        show(WorkoutRecordListUiState(today = today, isLoading = false))

        composeRule.onNodeWithText("아직 운동 기록이 없어요").assertIsDisplayed()
        composeRule.onNodeWithText("운동을 마치면 날짜별로 여기에 쌓여요").assertIsDisplayed()
        composeRule.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)).assertCountEquals(1)
        composeRule.onNodeWithText("이전 기록 더 보기").assertDoesNotExist()
    }

    /** 폰에만 있는 기록은 전송 상태를 글자로 보이고, 더 읽을 수 있으면 더 보기 버튼이 있다 */
    @Test
    fun pendingRecordShowsStateAndLoadMoreCallsBack() {
        var more = 0
        val pending = record("p", "푸시 데이", "2026-10-27T19:02:00+09:00", 52, 5).copy(state = WorkoutSessionState.PENDING_UPLOAD)
        show(WorkoutRecordListUiState(today = today, isLoading = false, items = listOf(pending), canLoadMore = true), onMore = { more++ })

        composeRule.onNodeWithText("전송 대기", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("이전 기록 더 보기").performClick()
        assertEquals(1, more)
    }

    private fun show(
        state: WorkoutRecordListUiState,
        onOpen: (WorkoutRecordSummary) -> Unit = {},
        onMore: () -> Unit = {},
    ) {
        composeRule.setContent { GTheme { WorkoutRecordListScreen(state, onLoadMore = onMore, onOpenRecord = onOpen) } }
    }

    private fun record(
        id: String,
        name: String,
        startedAt: String,
        minutes: Long,
        exercises: Int,
        newRecords: List<String> = emptyList(),
    ): WorkoutRecordSummary {
        val start = OffsetDateTime.parse(startedAt).toInstant()
        return WorkoutRecordSummary(
            clientId = id,
            serverId = 1,
            routineName = name,
            startedAt = start,
            endedAt = start.plusSeconds(minutes * 60),
            state = WorkoutSessionState.SAVED,
            exerciseCount = exercises,
            newRecordExercises = newRecords,
        )
    }
}
