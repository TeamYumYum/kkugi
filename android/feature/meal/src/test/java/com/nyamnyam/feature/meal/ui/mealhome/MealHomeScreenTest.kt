package com.nyamnyam.feature.meal.ui.mealhome

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.meal.data.FakeMealRepository.Companion.meal
import com.nyamnyam.feature.meal.data.model.DailyMeals
import com.nyamnyam.feature.meal.data.model.MacroGoals
import com.nyamnyam.feature.meal.data.model.MealFoodSummary
import com.nyamnyam.feature.meal.data.model.MealSummary
import com.nyamnyam.feature.meal.data.model.Nutrition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime

/** 식사 탭 M7(오늘)·M7-P(지난 날짜)와 M9(연결 없음)의 배치·동작, 들어올 때 게이지가 차는 효과 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
class MealHomeScreenTest {
    @get:Rule val composeRule = createComposeRule()

    /** 2026-10-27(화) */
    private val today = LocalDate.of(2026, 10, 27)

    private val breakfast =
        meal(1, "BREAKFAST", LocalTime.of(8, 10), listOf("그릭요거트볼"), kcal = 320)
            .copy(foods = listOf(MealFoodSummary("그릭요거트볼", BigDecimal(320))))
    private val lunch =
        meal(2, "LUNCH", LocalTime.of(12, 31), listOf("제육볶음", "공깃밥", "집 반찬"), kcal = 920).copy(
            foods =
                listOf(
                    MealFoodSummary("제육볶음", BigDecimal(480)),
                    MealFoodSummary("공깃밥", BigDecimal(300)),
                    // 음식 목록에 없는 음식은 kcal을 쓰지 않는다
                    MealFoodSummary("집 반찬", null),
                ),
        )

    private val weekStrip = SemanticsMatcher("요일 띠") { it.config.contains(SemanticsActions.CustomActions) }

    /** 머리 행의 오늘 알약. 날짜 띠의 `오늘` 글자와 구분하려고 누름 설명으로 찾는다 */
    private val todayChip =
        SemanticsMatcher("오늘 알약") { it.config.getOrElseNullable(SemanticsActions.OnClick) { null }?.label == "오늘로 가기" }

    private fun day(
        meals: List<MealSummary>,
        targetKcal: Int? = 1850,
        date: LocalDate = today,
        eaten: Int = meals.sumOf { it.nutrition.kcal.toInt() },
        macroGoals: MacroGoals? = MacroGoals(carbohydrateG = 230, proteinG = 110, fatG = 60),
    ) = DailyMeals(
        date = date,
        meals = meals,
        total = Nutrition(BigDecimal(eaten), carbohydrateG = BigDecimal(148), proteinG = BigDecimal(72), fatG = BigDecimal(38)),
        targetKcal = targetKcal?.let { BigDecimal(it) },
        macroGoals = macroGoals,
    )

    private fun setScreen(
        state: MealHomeUiState,
        actions: MealHomeActions = MealHomeActions(),
    ) {
        composeRule.setContent { GTheme { MealHomeScreen(uiState = state, actions = actions) } }
    }

    /** 바뀐 상태를 다시 그리는 프레임과 애니메이션이 시작하는 프레임까지 보낸다 */
    private fun advanceNewStateFirstFrame() {
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeByFrame()
    }

    private fun progress(tag: String): Float =
        composeRule
            .onNodeWithTag(tag, useUnmergedTree = true)
            .fetchSemanticsNode()
            .config[SemanticsProperties.ProgressBarRangeInfo]
            .current

    @Test
    fun todayShowsHeaderCardsAndTimeline() {
        setScreen(MealHomeUiState(today = today, now = LocalTime.of(13, 0), day = day(listOf(breakfast, lunch))))

        composeRule.onNodeWithText("식사").assertExists()
        composeRule.onNodeWithText("10월 27일 화요일").assertExists()
        // 달력 단추는 없고, 날짜 띠 아래 펼치기 단추와 오늘의 기록 단추가 있다(T3)
        composeRule.onNodeWithContentDescription("달력").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("달력 펼치기").assertExists()
        composeRule.onNodeWithContentDescription("식사 기록하기").assertExists()
        composeRule.onNodeWithText("오늘", useUnmergedTree = true).assertExists()
        composeRule.onNode(todayChip).assertDoesNotExist()
        composeRule.onNodeWithTag(MEAL_TODAY_ICON_TAG, useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithText("610").assertExists()
        composeRule.onNodeWithText("kcal 남음").assertExists()
        // 같은 수치를 한 화면에 되풀이하지 않는다. 남은 kcal은 카드 한 곳에만 쓴다
        composeRule.onNodeWithText("1,240 / 1,850kcal").assertDoesNotExist()
        composeRule.onAllNodesWithText("610", substring = true).assertCountEquals(1)
        composeRule.onNodeWithText("남았어요", substring = true).assertDoesNotExist()
        // 범례는 단백질, 탄수화물, 지방 순서로 섭취량 / 목표
        composeRule.onNodeWithText("72 / 110g").assertExists()
        composeRule.onNodeWithText("148 / 230g").assertExists()
        composeRule.onNodeWithText("38 / 60g").assertExists()
        composeRule.onNodeWithText("오늘 기록").assertExists()
        // 구역 제목 앞의 번호 알약(`01`)은 쓰지 않는다
        composeRule.onNodeWithText("01", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithText("합계 1,240kcal").assertExists()
        // 타임라인 시각은 24시간제
        composeRule.onNodeWithText("아침").assertExists()
        composeRule.onNodeWithText("8:10").assertExists()
        composeRule.onNodeWithText("12:31").assertExists()
        composeRule.onNodeWithText("그릭요거트볼", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("제육볶음", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("480", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("집 반찬", useUnmergedTree = true).assertExists()
        // 음식이 하나뿐인 식사는 음식 kcal을 따로 쓰지 않는다(카드의 큰 숫자 하나뿐)
        composeRule.onAllNodesWithText("320", useUnmergedTree = true).assertCountEquals(1)
        // 13:00의 기본 끼니(점심)는 기록했으므로 남은 끼니 줄이 없다
        composeRule.onNodeWithText("아직 기록 전이에요", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun pastDayShowsEatenAndGoalChip() {
        val yesterday = today.minusDays(1)
        var state by mutableStateOf(
            MealHomeUiState(today = today, selectedDate = yesterday, day = day(listOf(breakfast), date = yesterday, eaten = 1790)),
        )
        composeRule.setContent { GTheme { MealHomeScreen(uiState = state, actions = MealHomeActions()) } }

        composeRule.onNodeWithText("10월 26일 월요일").assertExists()
        composeRule.onNodeWithText("1,790").assertExists()
        composeRule.onNodeWithText("/ 1,850kcal").assertExists()
        composeRule.onNodeWithText("목표 달성").assertExists()
        composeRule.onNodeWithText("이날 기록").assertExists()
        composeRule.onNodeWithText("01", useUnmergedTree = true).assertDoesNotExist()
        // 지난 날에는 오늘 알약이 보이고, 글자 앞에 되돌림 화살표가 있다
        composeRule.onNode(todayChip).assertExists()
        composeRule.onNodeWithTag(MEAL_TODAY_ICON_TAG, useUnmergedTree = true).assertExists()

        state = state.copy(day = day(listOf(breakfast), date = yesterday, eaten = 2150))
        composeRule.onNodeWithText("300kcal 초과").assertExists()

        state = state.copy(day = day(listOf(breakfast), date = yesterday, eaten = 1500))
        composeRule.onNodeWithText("350kcal 미달").assertExists()
        composeRule.onNodeWithText("목표 달성").assertDoesNotExist()
    }

    @Test
    fun pastDayWithoutRecordShowsNoRecordInsteadOfShortfall() {
        val yesterday = today.minusDays(1)
        setScreen(MealHomeUiState(today = today, selectedDate = yesterday, day = day(emptyList(), date = yesterday, eaten = 0)))

        composeRule.onNodeWithText("기록 없음").assertExists()
        composeRule.onNodeWithText("1,850kcal 미달").assertDoesNotExist()
    }

    @Test
    fun withoutTargetOrPlanShowsEatenOnly() {
        setScreen(MealHomeUiState(today = today, day = day(listOf(lunch), targetKcal = null, macroGoals = null)))

        // 큰 숫자(먹은 kcal)와 끼니 카드의 kcal
        composeRule.onAllNodesWithText("920", useUnmergedTree = true).assertCountEquals(2)
        composeRule.onNodeWithText("kcal 먹음").assertExists()
        composeRule.onNodeWithText("kcal 남음").assertDoesNotExist()
        composeRule.onNodeWithText("/ ", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("72g").assertExists()
    }

    @Test
    fun mealCardOpensDetail() {
        val opened = mutableListOf<Long>()
        setScreen(MealHomeUiState(today = today, day = day(listOf(breakfast))), MealHomeActions(onOpenMeal = { opened += it }))

        composeRule.onNodeWithText("그릭요거트볼", substring = true).performClick()

        assertEquals(listOf(1L), opened)
    }

    @Test
    fun waitingRowOpensCapture() {
        var captured = 0
        // 18:00의 기본 끼니는 저녁이다
        setScreen(
            MealHomeUiState(today = today, now = LocalTime.of(18, 0), day = day(listOf(breakfast, lunch))),
            MealHomeActions(onCapture = { captured++ }),
        )

        composeRule.onNodeWithText("저녁").assertExists()
        composeRule.onNodeWithText("아직 기록 전이에요").performClick()

        assertEquals(1, captured)
    }

    @Test
    fun waitingRowHiddenOnPastDayOrWithoutRemaining() {
        val yesterday = today.minusDays(1)
        var state by mutableStateOf(
            MealHomeUiState(
                today = today,
                now = LocalTime.of(18, 0),
                selectedDate = yesterday,
                day = day(listOf(breakfast), date = yesterday),
            ),
        )
        composeRule.setContent { GTheme { MealHomeScreen(uiState = state, actions = MealHomeActions()) } }
        composeRule.onNodeWithText("아직 기록 전이에요", useUnmergedTree = true).assertDoesNotExist()

        // 오늘이어도 목표를 다 채웠거나 목표가 없으면 없다
        state = MealHomeUiState(today = today, now = LocalTime.of(18, 0), day = day(listOf(breakfast), eaten = 1900))
        composeRule.onNodeWithText("아직 기록 전이에요", useUnmergedTree = true).assertDoesNotExist()
        state = MealHomeUiState(today = today, now = LocalTime.of(18, 0), day = day(listOf(breakfast), targetKcal = null))
        composeRule.onNodeWithText("아직 기록 전이에요", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun pastDaySelectsAndFutureDayIsDisabled() {
        val selected = mutableListOf<LocalDate>()
        setScreen(MealHomeUiState(today = today, day = day(listOf(breakfast))), MealHomeActions(onDateSelected = { selected += it }))

        composeRule.onNodeWithText("26", substring = true).performClick()
        composeRule.onNodeWithText("28", substring = true).assertIsNotEnabled()

        assertEquals(listOf(LocalDate.of(2026, 10, 26)), selected)
    }

    @Test
    fun todayShowsAddButtonAndMenuOpensThreeWays() {
        val calls = mutableListOf<String>()
        setScreen(
            MealHomeUiState(today = today, day = day(listOf(breakfast))),
            MealHomeActions(
                onCapture = { calls += "camera" },
                onPickPhoto = { calls += "gallery" },
                onSearchFood = { calls += "search" },
            ),
        )

        composeRule.onNodeWithContentDescription("식사 기록하기").performClick()
        composeRule.onNodeWithText("사진 찍기").assertExists()
        composeRule.onNodeWithText("앨범에서 고르기").assertExists()
        composeRule.onNodeWithText("음식 이름으로 찾기").performClick()
        // 고르면 메뉴가 닫힌다
        composeRule.onNodeWithText("사진 찍기").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("식사 기록하기").performClick()
        composeRule.onNodeWithText("앨범에서 고르기").performClick()
        composeRule.onNodeWithContentDescription("식사 기록하기").performClick()
        composeRule.onNodeWithText("사진 찍기").performClick()

        assertEquals(listOf("search", "gallery", "camera"), calls)
    }

    @Test
    fun dateTapsRightAfterClosingMenuAreIgnored() {
        val selected = mutableListOf<LocalDate>()
        composeRule.mainClock.autoAdvance = false
        setScreen(
            MealHomeUiState(today = today, day = day(listOf(breakfast))),
            MealHomeActions(onCapture = {}, onDateSelected = { selected += it }),
        )

        composeRule.onNodeWithContentDescription("식사 기록하기").performClick()
        advanceNewStateFirstFrame()
        composeRule.onNodeWithText("사진 찍기").performClick()
        advanceNewStateFirstFrame()
        // 연타가 남긴 탭이 메뉴 뒤의 날짜 칩에 닿아도 날짜는 바뀌지 않는다
        composeRule.mainClock.advanceTimeBy(100)
        composeRule.onNodeWithText("26", substring = true).performClick()
        assertEquals(emptyList<LocalDate>(), selected)

        composeRule.mainClock.advanceTimeBy(DATE_INPUT_GUARD_MS + 100)
        composeRule.onNodeWithText("26", substring = true).performClick()
        assertEquals(listOf(LocalDate.of(2026, 10, 26)), selected)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun addMenuRowsAreTallAndFitNarrowScreen() {
        setScreen(MealHomeUiState(today = today, day = day(listOf(breakfast))))

        composeRule.onNodeWithContentDescription("식사 기록하기").performClick()
        listOf("사진 찍기", "앨범에서 고르기", "음식 이름으로 찾기").forEach { label ->
            val row = composeRule.onNodeWithText(label)
            row.assertHeightIsAtLeast(48.dp)
            val bounds = row.getUnclippedBoundsInRoot()
            assertTrue("$label 줄이 360dp 화면 안에 있어야 한다", bounds.left >= 0.dp && bounds.right <= 360.dp)
            val layouts = mutableListOf<TextLayoutResult>()
            composeRule
                .onNodeWithText(label, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertEquals("$label 글자는 한 줄이다", 1, layouts.single().lineCount)
            assertFalse(layouts.single().isLineEllipsized(0))
        }
    }

    @Test
    fun addMenuDimsBehindAndClosesOnScrimOrOpenButton() {
        val calls = mutableListOf<String>()
        setScreen(
            MealHomeUiState(today = today, day = day(listOf(breakfast))),
            MealHomeActions(onCapture = { calls += "camera" }),
        )
        composeRule.onNodeWithTag(MEAL_ADD_MENU_SCRIM_TAG).assertDoesNotExist()

        composeRule.onNodeWithContentDescription("식사 기록하기").performClick()
        composeRule.onNodeWithTag(MEAL_ADD_MENU_SCRIM_TAG).assertExists()
        composeRule.onNodeWithText("사진 찍기").assertExists()
        // 열린 동안에는 덮개 위에 눌린 + 단추가 있다
        composeRule.onNodeWithContentDescription("기록 메뉴 닫기").assertExists()

        // 어두운 곳을 누르면 아무 동작 없이 닫힌다
        composeRule.onNodeWithTag(MEAL_ADD_MENU_SCRIM_TAG).performTouchInput { click(bottomCenter.copy(y = bottom - 10f)) }
        composeRule.onNodeWithTag(MEAL_ADD_MENU_SCRIM_TAG).assertDoesNotExist()
        composeRule.onNodeWithText("사진 찍기").assertDoesNotExist()

        // 열린 + 단추를 다시 눌러도 닫힌다
        composeRule.onNodeWithContentDescription("식사 기록하기").performClick()
        composeRule.onNodeWithContentDescription("기록 메뉴 닫기").performClick()
        composeRule.onNodeWithTag(MEAL_ADD_MENU_SCRIM_TAG).assertDoesNotExist()

        assertTrue("닫기만 했으므로 기록 동작은 부르지 않는다", calls.isEmpty())
    }

    @Test
    fun pastDayHidesAddButton() {
        val yesterday = today.minusDays(1)
        setScreen(MealHomeUiState(today = today, selectedDate = yesterday, day = day(listOf(breakfast), date = yesterday)))

        composeRule.onNodeWithContentDescription("식사 기록하기").assertDoesNotExist()
    }

    @Test
    fun mealCardShowsChevron() {
        setScreen(MealHomeUiState(today = today, day = day(listOf(breakfast, lunch))))

        composeRule.onAllNodesWithTag(MEAL_CARD_CHEVRON_TAG, useUnmergedTree = true).assertCountEquals(2)
    }

    @Test
    fun swipingWeekKeepsSelectedDate() {
        val selected = mutableListOf<LocalDate>()
        setScreen(MealHomeUiState(today = today, day = day(listOf(breakfast))), MealHomeActions(onDateSelected = { selected += it }))

        composeRule.onNode(weekStrip).performTouchInput { swipeRight() }

        // 지난주(10-19~25)가 보이지만 고른 날짜와 기록은 그대로다
        composeRule.onNodeWithText("20", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("10월 27일 화요일").assertExists()
        composeRule.onNodeWithText("그릭요거트볼", useUnmergedTree = true).assertExists()
        assertTrue(selected.isEmpty())
        // 보이는 주에 오늘이 없으므로 오늘 알약이 보인다
        composeRule.onNode(todayChip).assertExists()
        // 오늘이 든 주보다 뒤로는 넘어가지 않는다
        composeRule.onNode(weekStrip).performTouchInput { swipeLeft() }
        composeRule.onNode(weekStrip).performTouchInput { swipeLeft() }
        composeRule.onNodeWithText("28", useUnmergedTree = true).assertExists()
    }

    /** 날짜 띠의 접근성 사용자 지정 동작 이름들. 보이는 주가 바뀌면 함께 바뀌어야 한다 */
    private fun weekActionLabels(): List<String> =
        composeRule
            .onNode(weekStrip)
            .fetchSemanticsNode()
            .config[SemanticsActions.CustomActions]
            .map { it.label }

    /** TalkBack이 하듯 이름으로 사용자 지정 동작을 꺼내 실행하고 넘김이 끝날 때까지 기다린다 */
    private fun runWeekAction(label: String) {
        val action =
            composeRule
                .onNode(weekStrip)
                .fetchSemanticsNode()
                .config[SemanticsActions.CustomActions]
                .first { it.label == label }
        composeRule.runOnIdle { assertTrue(action.action()) }
        composeRule.waitForIdle()
    }

    @Test
    fun weekAccessibilityActionsFollowVisibleWeek() {
        val selected = mutableListOf<LocalDate>()
        setScreen(MealHomeUiState(today = today, day = day(listOf(breakfast))), MealHomeActions(onDateSelected = { selected += it }))

        // 오늘이 든 주는 마지막 페이지라 다음 주로는 갈 수 없다
        assertEquals(listOf("이전 주"), weekActionLabels())

        runWeekAction("이전 주")
        // 지난주(10-19~25)가 보이고, 이제 다음 주로 돌아갈 수 있다. 고른 날짜는 그대로다
        composeRule.onNodeWithText("20", useUnmergedTree = true).assertExists()
        assertEquals(listOf("이전 주", "다음 주"), weekActionLabels())
        assertTrue(selected.isEmpty())

        runWeekAction("다음 주")
        composeRule.onNodeWithText("28", useUnmergedTree = true).assertExists()
        assertEquals(listOf("이전 주"), weekActionLabels())
    }

    @Test
    fun tappingDayInOtherWeekSelectsIt() {
        val selected = mutableListOf<LocalDate>()
        setScreen(MealHomeUiState(today = today, day = day(listOf(breakfast))), MealHomeActions(onDateSelected = { selected += it }))

        composeRule.onNode(weekStrip).performTouchInput { swipeRight() }
        composeRule.onNodeWithText("20", useUnmergedTree = true).performClick()

        assertEquals(listOf(LocalDate.of(2026, 10, 20)), selected)
    }

    @Test
    fun todayChipShowsAwayFromTodayAndReturns() {
        val selected = mutableListOf<LocalDate>()
        val yesterday = today.minusDays(1)
        setScreen(
            MealHomeUiState(today = today, selectedDate = yesterday, day = day(listOf(breakfast), date = yesterday)),
            MealHomeActions(onDateSelected = { selected += it }),
        )

        composeRule.onNode(todayChip).performClick()

        assertEquals(listOf(today), selected)
    }

    @Test
    fun expandShowsMonthAndPickingCollapses() {
        val selected = mutableListOf<LocalDate>()
        setScreen(MealHomeUiState(today = today, day = day(listOf(breakfast))), MealHomeActions(onDateSelected = { selected += it }))

        composeRule.onNodeWithContentDescription("달력 펼치기").performClick()
        composeRule.onNodeWithTag(MEAL_MONTH_CALENDAR_TAG).assertExists()
        composeRule.onNodeWithText("2026년 10월").assertExists()
        // 미래 날짜는 누를 수 없고, 오늘이 든 달이라 다음 달로 가지 않는다
        composeRule.onNodeWithContentDescription("10월 28일").assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("다음 달").assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("이전 달").performClick()
        composeRule.onNodeWithText("2026년 9월").assertExists()
        composeRule.onNodeWithContentDescription("9월 15일").performClick()

        assertEquals(listOf(LocalDate.of(2026, 9, 15)), selected)
        // 고르면 다시 접힌다
        composeRule.onNodeWithTag(MEAL_MONTH_CALENDAR_TAG).assertDoesNotExist()
        composeRule.onNodeWithContentDescription("달력 펼치기").assertExists()
    }

    @Test
    fun gaugesStartEmptyAndFillToFinalValues() {
        composeRule.mainClock.autoAdvance = false
        setScreen(MealHomeUiState(today = today, day = day(listOf(breakfast, lunch))))
        composeRule.mainClock.advanceTimeByFrame()

        assertTrue(progress(MEAL_KCAL_BAR_TAG) < 0.05f)
        assertTrue(progress(MEAL_RING_PROTEIN_TAG) < 0.05f)
        assertTrue(progress(MEAL_RING_CARB_TAG) < 0.05f)
        assertTrue(progress(MEAL_RING_FAT_TAG) < 0.05f)

        composeRule.mainClock.advanceTimeBy(FILL_DONE_MS)

        assertEquals(1240f / 1850f, progress(MEAL_KCAL_BAR_TAG), 0.001f)
        assertEquals(72f / 110f, progress(MEAL_RING_PROTEIN_TAG), 0.001f)
        assertEquals(148f / 230f, progress(MEAL_RING_CARB_TAG), 0.001f)
        assertEquals(38f / 60f, progress(MEAL_RING_FAT_TAG), 0.001f)
    }

    @Test
    fun gaugesRefillOnNewDateAndContinueOnReload() {
        composeRule.mainClock.autoAdvance = false
        var state by mutableStateOf(MealHomeUiState(today = today, day = day(listOf(breakfast, lunch))))
        composeRule.setContent { GTheme { MealHomeScreen(uiState = state, actions = MealHomeActions()) } }
        composeRule.mainClock.advanceTimeBy(FILL_DONE_MS)
        assertEquals(1240f / 1850f, progress(MEAL_KCAL_BAR_TAG), 0.001f)

        // 같은 날짜를 다시 불러와 값만 바뀌면 0으로 돌아가지 않고 지금 값에서 이어서 움직인다
        state = state.copy(day = day(listOf(breakfast, lunch), eaten = 1300))
        advanceNewStateFirstFrame()
        assertTrue(progress(MEAL_KCAL_BAR_TAG) > 0.6f)
        composeRule.mainClock.advanceTimeBy(FILL_DONE_MS)
        assertEquals(1300f / 1850f, progress(MEAL_KCAL_BAR_TAG), 0.001f)

        // 다른 날짜의 값이 들어오면 0에서 다시 찬다
        val yesterday = today.minusDays(1)
        state = state.copy(selectedDate = yesterday, day = day(listOf(breakfast), date = yesterday, eaten = 1790))
        advanceNewStateFirstFrame()
        assertTrue(progress(MEAL_KCAL_BAR_TAG) < 0.05f)
        composeRule.mainClock.advanceTimeBy(FILL_DONE_MS)
        assertEquals(1790f / 1850f, progress(MEAL_KCAL_BAR_TAG), 0.001f)
    }

    @Test
    fun loadFailureShowsErrorAndRetries() {
        var retried = 0
        setScreen(MealHomeUiState(today = today, failure = MealHomeFailure.OTHER), MealHomeActions(onRetry = { retried++ }))

        composeRule.onNodeWithText("잠깐 문제가 생겼어요").assertExists()
        composeRule.onNodeWithText("다시 시도").performClick()

        assertEquals(1, retried)
    }

    @Test
    fun offlineShowsM9WithLastLoadedTodayMeals() {
        setScreen(MealHomeUiState(today = today, now = LocalTime.of(18, 0), day = day(listOf(breakfast)), isOffline = true))

        composeRule.onNodeWithText("네트워크 연결을 확인해 주세요").assertExists()
        composeRule.onNodeWithText("지하철이었나 봐요! 연결되면 제가 마저 할게요").assertDoesNotExist()
        composeRule.onNodeWithText("오늘 기록").assertExists()
        composeRule.onNodeWithText("그릭요거트볼", useUnmergedTree = true).assertExists()
        // M9에는 날짜, 달력, 합계, 남은 끼니 줄, 보관 중인 사진 카드(데이터 없음)가 없다
        composeRule.onNodeWithText("10월", substring = true).assertDoesNotExist()
        composeRule.onNodeWithContentDescription("달력").assertDoesNotExist()
        composeRule.onNodeWithText("320", substring = true).assertExists()
        composeRule.onNodeWithText("아직 기록 전이에요", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithText("연결 대기").assertDoesNotExist()
    }

    @Test
    fun offlinePendingPhotoCardHasNoHintSentence() {
        val pending = MealPendingPhotos(count = 1, takenAt = LocalTime.of(18, 40), mealType = "DINNER")
        setScreen(MealHomeUiState(today = today, now = LocalTime.of(19, 0), isOffline = true, pendingPhotos = pending))

        composeRule.onNodeWithText("보관 중인 사진 1장").assertExists()
        composeRule.onNodeWithText("연결 대기").assertExists()
        composeRule.onNodeWithText("저녁", substring = true).assertExists()
        // 기다리는 상태는 `연결 대기` 표시로 드러내고 설명 문장은 두지 않는다
        composeRule.onNodeWithText("연결되면", substring = true).assertDoesNotExist()
    }

    @Test
    fun offlineWithoutLoadedDayShowsOnlyLabel() {
        setScreen(MealHomeUiState(today = today, failure = MealHomeFailure.NETWORK, isOffline = true))

        composeRule.onNodeWithText("오늘 기록").assertExists()
        composeRule.onNodeWithText("잠깐 문제가 생겼어요").assertDoesNotExist()
    }

    private companion object {
        /** 0.8초 + 마지막 고리의 0.16초 지연보다 넉넉히 */
        const val FILL_DONE_MS = 1_500L
    }
}
