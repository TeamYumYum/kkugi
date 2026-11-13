package com.nyamnyam.feature.workout.ui.schedule

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.data.model.ScheduleStatus
import com.nyamnyam.feature.workout.data.model.scheduleWindow
import com.nyamnyam.feature.workout.ui.workouthome.TodayTile
import com.nyamnyam.feature.workout.ui.workoutstart.PendingStart
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

/** 시안 W22b 한 달 일정과 W23·W24·W27 시트. 상태별 칩, 줄을 누르면 여는 시트, 오늘 이후에만 넣기 */
@RunWith(RobolectricTestRunner::class)
class WorkoutScheduleScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val today = LocalDate.of(2026, 10, 28)

    private fun state(
        date: LocalDate = today,
        items: List<ScheduleItem> = emptyList(),
        sheet: ScheduleSheet? = null,
        isSubmitting: Boolean = false,
        active: TodayTile.Active? = null,
    ) = WorkoutScheduleUiState(
        today = today,
        month = YearMonth.from(date),
        selectedDate = date,
        window = scheduleWindow(today),
        items = items,
        itemsDate = date,
        sheet = sheet,
        isSubmitting = isSubmitting,
        active = active,
    )

    private fun show(
        state: WorkoutScheduleUiState,
        actions: WorkoutScheduleActions,
    ) {
        composeRule.setContent { GTheme { GWorkoutScheduleScreen(state, actions, Instant.parse("2026-10-28T10:20:00Z")) } }
    }

    /** 상태마다 칩을 붙이고, 끝낸 일정은 수행일을 적는다. 하지 않은 일정 줄은 시트를, 끝낸 일정 줄은 기록을 연다 */
    @Test
    fun rowsFollowStatus() {
        val calls = mutableListOf<String>()
        show(
            state(
                items =
                    listOf(
                        ScheduleItem(1, "가슴", 1, 3, ScheduleStatus.MISSED, null),
                        ScheduleItem(2, "하체", 2, 6, ScheduleStatus.IN_PROGRESS, null, sessionClientId = "s2"),
                        ScheduleItem(3, "코어", 2, 4, ScheduleStatus.COMPLETED, LocalDate.of(2026, 10, 27), sessionClientId = "s3"),
                        ScheduleItem(4, "등", 3, 9, ScheduleStatus.PLANNED, null),
                    ),
            ),
            WorkoutScheduleActions(
                onScheduleClick = { calls += "click:$it" },
                onOpenRecord = { clientId, serverId -> calls += "record:$clientId:$serverId" },
            ),
        )

        // 28일 일정을 27일에 했다(REQ-WORKOUT-03). 예정일과 다른 날이라 "했어요"로 적는다
        composeRule.onNodeWithText("10월 27일에 했어요").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("가슴").performScrollTo().performClick()
        composeRule.onNodeWithText("코어").performScrollTo().performClick()
        composeRule.onNodeWithText("등").performScrollTo().performClick()

        assertEquals(listOf("click:1", "record:s3:null", "click:4"), calls)
    }

    /**
     * REQ-WORKOUT-03, 시안 W24. 10월 24일 일정을 26일에 했으면 26일에는 그 기록이 "10월 24일 일정"을 단 완료 줄로 보이고 누르면 기록을 연다.
     * 24일에는 일정 줄이 "10월 26일에 했어요"로 남고, 서버에만 있는 기록이면 서버 ID로 연다. 예정일에 한 일정은 지금처럼 "에 수행"이다
     */
    @Test
    fun offDateScheduleShowsOnBothDates() {
        val calls = mutableListOf<String>()
        val performed = LocalDate.of(2026, 10, 26)
        val start = Instant.parse("2026-10-26T01:00:00Z")
        val late = DayRecord("late", 77, "상체 A", start, start.plusSeconds(52 * 60), 3, performed, LocalDate.of(2026, 10, 24))
        val actions = WorkoutScheduleActions(onOpenRecord = { clientId, serverId -> calls += "record:$clientId:$serverId" })
        var current by mutableStateOf(state(date = performed).copy(records = listOf(late)))
        composeRule.setContent { GTheme { GWorkoutScheduleScreen(current, actions, Instant.parse("2026-10-28T10:20:00Z")) } }

        composeRule.onNodeWithText("10월 24일 일정 · 52분 · 3종목").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("상체 A").performScrollTo().performClick()

        current =
            state(
                date = LocalDate.of(2026, 10, 24),
                items =
                    listOf(
                        ScheduleItem(2, "상체 A", 2, 4, ScheduleStatus.COMPLETED, performed, "late", sessionServerId = 77),
                        ScheduleItem(3, "하체", 2, 4, ScheduleStatus.COMPLETED, LocalDate.of(2026, 10, 24), "same"),
                    ),
            )
        composeRule.onNodeWithText("10월 26일에 했어요").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("10월 24일에 수행").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("10월 24일 일정", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("상체 A").performScrollTo().performClick()

        assertEquals(listOf("record:late:77", "record:late:77"), calls)
    }

    /** 시안 W22b 메모: 분홍 점은 그날 한 운동이다. 일정 없이 한 운동도 점과 그날 목록에 "완료" 줄로 보이고, 누르면 그 기록 상세를 연다 */
    @Test
    fun unscheduledRecordsShowDotAndOpenDetail() {
        val calls = mutableListOf<String>()
        val start = Instant.parse("2026-10-28T10:02:00Z")
        val records =
            listOf(
                DayRecord("free-1", null, null, start, start.plusSeconds(52 * 60), 3, today),
                DayRecord("routine-2", 77, "푸시 데이", start, start.plusSeconds(20), 1, today),
            )
        show(
            state().copy(records = records, marks = mapOf(today to listOf(ScheduleStatus.COMPLETED, ScheduleStatus.COMPLETED))),
            WorkoutScheduleActions(onOpenRecord = { clientId, serverId -> calls += "record:$clientId:$serverId" }),
        )

        composeRule.onNodeWithText("이 날짜에는 일정이 없어요.").assertDoesNotExist()
        composeRule.onNodeWithText("52분 · 3종목").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("1분 미만 · 1종목").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("자유 운동").performScrollTo().performClick()
        composeRule.onNodeWithText("푸시 데이").performScrollTo().performClick()

        assertEquals(listOf("record:free-1:null", "record:routine-2:77"), calls)
    }

    /** W24. 하지 않은 일정 시트의 "지금 늦게 시작하기"는 그 일정을 시작하고, "날짜 옮기기"는 W25로 간다 */
    @Test
    fun missedSheetStartsLateOrMoves() {
        val missed = ScheduleItem(1, "가슴", 1, 3, ScheduleStatus.MISSED, null)
        val calls = mutableListOf<String>()
        show(
            state(items = listOf(missed), sheet = ScheduleSheet.Edit(missed, today.minusDays(1))),
            WorkoutScheduleActions(
                onStartSchedule = { calls += "start:$it" },
                onMoveClick = { calls += "move" },
            ),
        )

        composeRule.onNodeWithText("지난 일정은 그 날짜에 그대로 남아요. 지금 해도 되고, 다른 날로 옮겨도 돼요.").assertIsDisplayed()
        composeRule.onNodeWithText("날짜 옮기기").performClick()
        composeRule.onNodeWithText("지금 늦게 시작하기").performClick()
        composeRule.waitForIdle()

        assertEquals(listOf("move", "start:1"), calls)
    }

    /** 플랜 S15P31E101-365 T3. 진행 중 줄은 선택 시트를 열고, 세 선택지가 각 경로를 부른다 */
    @Test
    fun inProgressRowOpensChoiceSheet() {
        val calls = mutableListOf<String>()
        show(
            state(items = listOf(ScheduleItem(2, "하체", 2, 6, ScheduleStatus.IN_PROGRESS, null, sessionClientId = "s2"))),
            WorkoutScheduleActions(
                onResumeSession = { calls += "resume" },
                onFinishSession = { calls += "finish:$it" },
                onCancelSession = { calls += "cancel:$it" },
            ),
        )

        listOf("이어 하기", "끝내고 저장하기", "기록 버리기").forEach { choice ->
            composeRule.onNodeWithText("하체").performScrollTo().performClick()
            composeRule.onNodeWithText("진행 중인 운동이 있어요").assertIsDisplayed()
            composeRule.onNodeWithText(choice).performClick()
            composeRule.waitForIdle()
        }

        assertEquals(listOf("resume", "finish:s2", "cancel:s2"), calls)
    }

    /** D49. 빈 미래 날짜에는 "루틴 넣기"가 있고, 지난 날짜에는 없다 */
    @Test
    fun addOnlyFromToday() {
        var added = 0
        var current by mutableStateOf(state(date = LocalDate.of(2026, 10, 30)))
        composeRule.setContent {
            GTheme { GWorkoutScheduleScreen(current, WorkoutScheduleActions(onAddClick = { added++ }), Instant.EPOCH) }
        }

        composeRule.onNodeWithText("이 날짜에는 일정이 없어요.").assertIsDisplayed()
        composeRule.onNodeWithText("10월 30일에 루틴 넣기").performScrollTo().performClick()
        assertEquals(1, added)

        current = state(date = today.minusDays(1))
        composeRule.onNodeWithText("10월 27일에 루틴 넣기").assertDoesNotExist()
    }

    /** W23. 그날 이미 있는 루틴에 "이미 있어요"를 붙이고, 고른 뒤에야 넣기 단추가 켜진다 */
    @Test
    fun addSheetPicksThenConfirms() {
        val options = listOf(RoutineOption(1, "푸시 데이", 5, 17), RoutineOption(2, "풀 데이", 4, 14))
        val calls = mutableListOf<String>()
        var current by mutableStateOf(state(sheet = ScheduleSheet.Add(today, options, existing = setOf(2L))))
        composeRule.setContent {
            GTheme {
                GWorkoutScheduleScreen(
                    current,
                    WorkoutScheduleActions(
                        onRoutinePicked = { id ->
                            calls += "pick:$id"
                            current = current.copy(sheet = (current.sheet as ScheduleSheet.Add).copy(selected = id))
                        },
                        onAddConfirm = { calls += "confirm" },
                    ),
                    Instant.EPOCH,
                )
            }
        }

        composeRule.onNodeWithText("10월 28일(수)에 넣을 루틴").assertIsDisplayed()
        composeRule.onNodeWithText("이미 있어요").assertIsDisplayed()
        composeRule.onNodeWithText("루틴을 골라 주세요").assertIsNotEnabled()
        composeRule.onNodeWithText("푸시 데이").performClick()
        composeRule.onNodeWithText("푸시 데이 넣기").performClick()

        assertEquals(listOf("pick:1", "confirm"), calls)
    }

    /** W27. 다른 운동이 진행 중이면 늦게 시작이 바로 시작하지 않고 고르는 시트를 연다 */
    @Test
    fun startWithActiveWorkoutAsksFirst() {
        val missed = ScheduleItem(1, "가슴", 1, 3, ScheduleStatus.MISSED, null)
        val active = TodayTile.Active("a", "푸시 데이", 1, 5, Instant.parse("2026-10-28T10:02:00Z"), 2, 9, null)
        val calls = mutableListOf<String>()
        var current by mutableStateOf(state(items = listOf(missed), sheet = ScheduleSheet.Edit(missed, today), active = active))
        composeRule.setContent {
            GTheme {
                GWorkoutScheduleScreen(
                    current,
                    WorkoutScheduleActions(
                        onStartSchedule = { calls += "start:$it" },
                        onSaveAndStart = { id, next -> calls += "save:$id:$next" },
                        onSheetDismissed = { current = current.copy(sheet = null) },
                    ),
                    Instant.parse("2026-10-28T10:20:00Z"),
                )
            }
        }

        composeRule.onNodeWithText("지금 늦게 시작하기").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("진행 중인 운동이 있어요").assertIsDisplayed()
        composeRule.onNodeWithText("푸시 데이 저장하고 가슴 시작").performClick()
        composeRule.waitForIdle()

        assertEquals(listOf("save:a:${PendingStart.Schedule(1)}"), calls)
    }

    /** 리뷰 F1. 쓰기를 보내는 중에는 시트의 시작 단추가 꺼져 시작하지 않는다 */
    @Test
    fun startDisabledWhileSubmitting() {
        val planned = ScheduleItem(1, "가슴", 1, 3, ScheduleStatus.PLANNED, null)
        val started = mutableListOf<Long>()
        show(
            state(items = listOf(planned), sheet = ScheduleSheet.Edit(planned, today), isSubmitting = true),
            WorkoutScheduleActions(onStartSchedule = { started += it }),
        )

        composeRule.onNodeWithText("지금 시작하기").assertIsNotEnabled().performClick()
        assertEquals(emptyList<Long>(), started)
    }

    /** 플랜 S15P31E101-670 T7. W24b 앞으로의 일정 시트에는 시작 단추가 없고 옮기기·지우기만 있다 */
    @Test
    fun futureSheetHasNoStart() {
        val planned = ScheduleItem(1, "가슴", 1, 3, ScheduleStatus.PLANNED, null)
        show(state(items = listOf(planned), sheet = ScheduleSheet.Edit(planned, today.plusDays(1))), WorkoutScheduleActions())

        composeRule.onNodeWithText("지금 시작하기").assertDoesNotExist()
        composeRule.onNodeWithText("지금 늦게 시작하기").assertDoesNotExist()
        composeRule.onNodeWithText("날짜 옮기기").assertIsDisplayed()
        composeRule.onNodeWithText("일정 지우기").assertIsDisplayed()
        composeRule.onNodeWithText("그날이 되면 운동 탭에서 시작할 수 있어요", substring = true).assertIsDisplayed()
    }

    /** 플랜 S15P31E101-670 T8. W24c 오늘 일정 시트에는 시작·옮기기·지우기가 있다 */
    @Test
    fun todaySheetStartsMovesOrDeletes() {
        val planned = ScheduleItem(1, "가슴", 1, 3, ScheduleStatus.PLANNED, null)
        show(state(items = listOf(planned), sheet = ScheduleSheet.Edit(planned, today)), WorkoutScheduleActions())

        composeRule.onNodeWithText("지금 시작하기").assertIsDisplayed()
        composeRule.onNodeWithText("날짜 옮기기").assertIsDisplayed()
        composeRule.onNodeWithText("일정 지우기").assertIsDisplayed()
    }

    /** 플랜 S15P31E101-670 T9. W24 지난 일정 시트에는 늦게 시작·옮기기가 있고 지우기가 없다 */
    @Test
    fun missedSheetHasNoDelete() {
        val missed = ScheduleItem(1, "가슴", 1, 3, ScheduleStatus.MISSED, null)
        show(state(items = listOf(missed), sheet = ScheduleSheet.Edit(missed, today.minusDays(1))), WorkoutScheduleActions())

        composeRule.onNodeWithText("지금 늦게 시작하기").assertIsDisplayed()
        composeRule.onNodeWithText("날짜 옮기기").assertIsDisplayed()
        composeRule.onNodeWithText("일정 지우기").assertDoesNotExist()
    }
}
