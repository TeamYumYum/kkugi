package com.nyamnyam.feature.workout.ui.airecommend

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.filter
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onParent
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.data.model.AiGoal
import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.DiscomfortArea
import com.nyamnyam.feature.workout.data.model.Experience
import com.nyamnyam.feature.workout.data.model.SessionLength
import com.nyamnyam.feature.workout.ui.routinerecommend.FCHIP_CHECK_TAG
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** 시안 화면 설계 2 W48a(안 A)·W50·W51과 409 안내. 플랜 S15P31E101-575의 T12 */
@RunWith(RobolectricTestRunner::class)
class AiRoutineSurveyScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    /**
     * W48a 안내 카드. 처음에는 비어 있는 경력 카드만 펼치고 나머지는 지금 값만 적은 한 줄이다.
     * 카드를 펼치면 가져온 값 안내, 고른 칩, 막힌 부위와 그 이유, 글자 수가 보인다
     */
    @Test
    fun `안내_카드의_값과_막힌_칩과_글자_수`() {
        show(
            AiRoutineSurveyUiState(
                input = AiSurveyInput(timesPerWeek = 3, goal = AiGoal.CUSTOM, goalNote = "허리", focus = setOf(BodyPart.LOWER_BODY)),
                weeklyTimes = 3,
                profileGoal = AiGoal.WEIGHT_LOSS,
                remainingCount = 3,
            ),
        )

        composeRule.onNodeWithText("이번 주 3번 남음").assertExists()
        composeRule.onNodeWithContentDescription("운동 경력, 필수").assertExists()
        composeRule.onNodeWithText("45~60분").assertExists()
        composeRule.onNodeWithText("방식 상관없음 · 허리").assertExists()
        composeRule.onNodeWithText("1개 골랐어요").assertExists()

        open("운동 일정")
        composeRule.onNodeWithText("45~60분").assertIsSelected()
        composeRule.onNodeWithText("3일").assertDoesNotExist()

        open("운동 목표")
        // 목표를 바꿨으므로 건강 목표에서 가져왔다는 말은 없다
        composeRule.onNodeWithText("건강 목표에서 가져왔어요").assertDoesNotExist()
        composeRule.onNodeWithText("2 / 30자").assertExists()

        // 집중 하체를 골랐으므로 제외하고 싶은 부위의 하체는 막힌다(S15P31E101-731 T1)
        open("더 자세히 알려 주기")
        composeRule.onNodeWithText("상체 전체").assertDoesNotExist()
        composeRule.onNodeWithText("빼고 싶은 부위").assertDoesNotExist()
        open("제외하고 싶은 부위")
        val checkbox = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox)
        composeRule.onNode(hasText("하체") and checkbox).assertIsNotEnabled()
        composeRule.onNodeWithText("상체 전체").assertIsEnabled()
        composeRule.onNodeWithText("하체는 집중할 부위로 골라서 제외할 수 없어요").assertExists()
        open("자유 입력")
        composeRule.onNodeWithText("0 / 200자").assertExists()
    }

    /** S15P31E101-731 T2·T3. 접힌 통증 줄은 목표 줄처럼 "직접 입력" 대신 적은 글을 보이고, 글이 비면 이름을 보인다 */
    @Test
    fun `통증_줄은_직접_적은_글을_보인다`() {
        val input =
            AiSurveyInput(
                timesPerWeek = 3,
                goal = AiGoal.WEIGHT_LOSS,
                discomfort = setOf(DiscomfortArea.KNEE, DiscomfortArea.CUSTOM),
                discomfortNote = " Left knee surgery ",
            )
        show(AiRoutineSurveyUiState(input = input))
        open("더 자세히 알려 주기")
        composeRule.onNodeWithText("무릎, Left knee surgery").assertExists()
        composeRule.onNodeWithText("무릎, 직접 입력").assertDoesNotExist()

        update(AiRoutineSurveyUiState(input = input.copy(discomfort = setOf(DiscomfortArea.CUSTOM), discomfortNote = "")))
        composeRule.onNodeWithText("직접 입력").assertExists()
    }

    /** S15P31E101-746 T1·T2. 접힌 목표 줄과 기다림 화면 요약은 직접 적은 목표의 앞뒤 공백을 잘라 보인다 */
    @Test
    fun `목표_줄은_적은_글의_앞뒤_공백을_자른다`() {
        val input = AiSurveyInput(timesPerWeek = 3, goal = AiGoal.CUSTOM, goalNote = " Marathon ")
        show(AiRoutineSurveyUiState(input = input))
        composeRule.onNodeWithText("방식 상관없음 · Marathon").assertExists()
        composeRule.onNodeWithText("방식 상관없음 ·  Marathon ").assertDoesNotExist()

        update(AiRoutineSurveyUiState(input = input, phase = SurveyPhase.SUBMITTING))
        composeRule.onNodeWithText("Marathon · ").assertExists()
    }

    /** S15P31E101-731 T4·T5. 목표·통증 직접 입력칸 아래에 자유 입력칸처럼 흐린 예시와 글자 수를 함께 보인다 */
    @Test
    fun `직접_입력칸에_예시와_글자_수를_보인다`() {
        show(
            AiRoutineSurveyUiState(
                input =
                    AiSurveyInput(
                        timesPerWeek = 3,
                        goal = AiGoal.CUSTOM,
                        discomfort = setOf(DiscomfortArea.CUSTOM),
                    ),
            ),
        )
        open("운동 목표")
        composeRule.onNodeWithText("예: 마라톤 완주").assertExists()
        composeRule.onNodeWithText("0 / 30자").assertExists()

        open("더 자세히 알려 주기")
        open("통증이나 불편한 곳")
        composeRule.onNodeWithText("예: 왼쪽 무릎 수술").assertExists()
        composeRule.onNodeWithText("0 / 30자").assertExists()
    }

    /** 접힌 카드나 줄을 연다. 작은 테스트 화면에서 바닥 단추에 가려도 누를 수 있게 의미 동작으로 누른다 */
    private fun open(title: String) {
        composeRule.onNodeWithText(title).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.mainClock.advanceTimeBy(1_000)
    }

    /** W48a-1·2. 막힌 이유는 단추 위에 적고, 열리면 남은 횟수와 줄어드는 때를 적는다 */
    @Test
    fun `제출_버튼_상태`() {
        val input = AiSurveyInput(timesPerWeek = 3, goal = AiGoal.WEIGHT_LOSS)
        show(AiRoutineSurveyUiState(input = input, remainingCount = 3))
        composeRule.onNodeWithText("운동 경력을 골라야 추천받을 수 있어요").assertExists()
        composeRule.onNodeWithText("추천받기").assertIsNotEnabled()

        update(AiRoutineSurveyUiState(input = input.copy(experience = Experience.FROM_6_MONTHS_TO_2_YEARS), remainingCount = 3))
        composeRule.onNodeWithText("추천을 받으면 이번 주 남은 횟수가 1번 줄어요").assertExists()
        composeRule.onNodeWithText("추천받기(이번 주 3번 남음)").assertIsEnabled()

        update(
            AiRoutineSurveyUiState(
                input = input.copy(experience = Experience.NONE),
                remainingCount = 0,
                limitReached = true,
                resetsOn = LocalDate.of(2026, 11, 16),
            ),
        )
        composeRule.onNodeWithText("이번 주 횟수를 다 썼어요. 11월 16일(월)부터 다시 받을 수 있어요").assertExists()
        composeRule.onNodeWithText("추천받기").assertIsNotEnabled()

        // 서버가 400으로 거절했으면 다시 시도 대신 설문을 고치라고 한다(리뷰 F5)
        update(AiRoutineSurveyUiState(input = input.copy(experience = Experience.NONE), invalid = true))
        composeRule.onNodeWithText("설문을 다시 확인해 주세요.", substring = true).assertExists()

        update(AiRoutineSurveyUiState(input = input.copy(experience = Experience.NONE, discomfort = setOf(DiscomfortArea.CUSTOM))))
        composeRule.onNodeWithText("불편한 곳을 직접 적어야 추천받을 수 있어요").assertExists()
    }

    /** W50·W51·409 */
    @Test
    fun `기다림과_실패`() {
        val input =
            AiSurveyInput(
                timesPerWeek = 3,
                goal = AiGoal.WEIGHT_LOSS,
                focus = setOf(BodyPart.CHEST),
                discomfort = setOf(DiscomfortArea.KNEE),
            )
        show(AiRoutineSurveyUiState(input = input, phase = SurveyPhase.SUBMITTING))
        composeRule.onNodeWithText("꾸기가 루틴을 짜고 있어요").assertExists()
        composeRule.onNodeWithContentDescription("노트북을 보는 꾸기").assertExists()
        composeRule.onNodeWithText("길면 1분쯤 걸려요").assertExists()
        // 고른 내용은 항목마다 따로 그린다("무릎 불/편"처럼 항목 안에서 줄이 갈리지 않게)
        listOf("주 3회 · ", "체중 감량 · ", "45~60분 · ", "집중 가슴 · ", "무릎 불편").forEach { composeRule.onNodeWithText(it).assertExists() }

        update(AiRoutineSurveyUiState(input = input, phase = SurveyPhase.FAILED, remainingCount = 3))
        composeRule.onNodeWithText("이번엔 루틴을 짜지 못했어요").assertExists()
        composeRule.onNodeWithText("이번 주 횟수는 그대로예요(3번 남음).\n다시 받거나, 규칙 추천을 쓸 수 있어요.").assertExists()
        composeRule.onNodeWithText("규칙 추천 보기").assertIsEnabled()
        composeRule.onNodeWithText("루틴 직접 만들기").assertExists()

        // 만들어졌는지 모르면 횟수 이야기를 하지 않는다(리뷰 F1)
        update(AiRoutineSurveyUiState(input = input, phase = SurveyPhase.FAILED, failure = SurveyFailure.UNCONFIRMED))
        composeRule.onNodeWithText("추천을 받았는지 확인하지 못했어요").assertExists()
        composeRule.onNodeWithText("이번 주 횟수는 그대로예요", substring = true).assertDoesNotExist()

        update(AiRoutineSurveyUiState(input = input, phase = SurveyPhase.FAILED, failure = SurveyFailure.IN_PROGRESS))
        composeRule.onNodeWithText("이미 추천을 만들고 있어요").assertExists()
        composeRule.onNodeWithText("다시 확인").assertIsEnabled()
    }

    @Test
    fun `주간_운동_일수는_선택_창에서_확정할_때만_전달된다`() {
        val submissions = mutableListOf<Int>()
        state.value =
            AiRoutineSurveyUiState(
                input = AiSurveyInput(timesPerWeek = 3, goal = AiGoal.WEIGHT_LOSS, experience = Experience.NONE),
                weeklyTimes = 3,
            )
        composeRule.setContent {
            GTheme { GAiRoutineSurveyScreen(uiState = state.value, actions = AiRoutineSurveyActions(onSubmit = { submissions.add(it) })) }
        }

        composeRule.onNodeWithText("일주일에 며칠 운동할까요?").assertDoesNotExist()
        composeRule.onNodeWithText("추천받기").performClick()
        composeRule.onNodeWithText("일주일에 며칠 운동할까요?").assertExists()
        composeRule.onNodeWithText("주간 목표에서 가져왔어요").assertExists()
        composeRule.onNodeWithText("3일").assertIsSelected()
        assertCheck("3일", shown = true)
        composeRule.onNodeWithText("7일").performClick().assertIsSelected()
        composeRule.onNodeWithText("3일").assertIsNotSelected()
        assertCheck("7일", shown = true)
        composeRule.onNodeWithText("주 7일로 추천받기").assertIsEnabled()
        composeRule.runOnIdle { assertEquals(emptyList<Int>(), submissions) }
        composeRule.onNodeWithText("취소").performClick()
        composeRule.onNodeWithText("일주일에 며칠 운동할까요?").assertDoesNotExist()

        composeRule.onNodeWithText("추천받기").performClick()
        composeRule.onNodeWithText("3일").assertIsSelected()
        composeRule.onNodeWithText("1일").performClick()
        composeRule.onNodeWithText("주 1일로 추천받기").performClick()
        composeRule.onNodeWithText("일주일에 며칠 운동할까요?").assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(listOf(1), submissions) }
    }

    /**
     * S15P31E101-734 T2. 같은 칩과 다른 칩을 화면이 다시 그려지기 전에 연달아 눌러도,
     * 다 그린 뒤에는 마지막으로 고른 칩만 선택이고 그 칩에만 체크가 있다
     */
    @Test
    fun `칩을_빠르게_여러_번_눌러도_선택과_체크가_일치한다`() {
        state.value = AiRoutineSurveyUiState(input = AiSurveyInput(timesPerWeek = 3))
        val actions =
            AiRoutineSurveyActions(
                onSessionLengthSelected = { length ->
                    state.value = state.value.copy(input = state.value.input.copy(sessionLength = length))
                },
            )
        composeRule.setContent { GTheme { GAiRoutineSurveyScreen(uiState = state.value, actions = actions) } }
        open("운동 일정")

        composeRule.mainClock.autoAdvance = false
        listOf("30분 이하", "30~45분", "30분 이하", "60분 이상").forEach { composeRule.onNodeWithText(it).performClick() }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        SessionLength.entries.forEach { assertCheck(sessionText(it), shown = it == SessionLength.OVER_60) }
        composeRule.onNodeWithText("60분 이상").assertIsSelected()
    }

    /** 칩 글자의 부모(칩 줄) 안에 체크가 있는지 본다 */
    private fun assertCheck(
        chipText: String,
        shown: Boolean,
    ) {
        composeRule
            .onNodeWithText(chipText, useUnmergedTree = true)
            .onParent()
            .onChildren()
            .filter(hasTestTag(FCHIP_CHECK_TAG))
            .assertCountEquals(if (shown) 1 else 0)
    }

    private fun sessionText(length: SessionLength) =
        when (length) {
            SessionLength.UP_TO_30 -> "30분 이하"
            SessionLength.FROM_30_TO_45 -> "30~45분"
            SessionLength.FROM_45_TO_60 -> "45~60분"
            SessionLength.OVER_60 -> "60분 이상"
        }

    /** 플랜 S15P31E101-735 T6. 키보드가 떠 있으면 바닥의 안내와 추천받기 단추를 그리지 않아 입력 칸을 가리지 않는다 */
    @Test
    fun `키보드가_뜨면_바닥_단추를_숨긴다`() {
        val imeVisible = mutableStateOf(false)
        state.value =
            AiRoutineSurveyUiState(
                input = AiSurveyInput(timesPerWeek = 3, goal = AiGoal.CUSTOM, goalNote = "", experience = Experience.NONE),
            )
        composeRule.setContent {
            GTheme {
                GAiRoutineSurveyScreen(uiState = state.value, actions = AiRoutineSurveyActions(), imeVisible = imeVisible.value)
            }
        }
        composeRule.onNodeWithText("추천받기").assertExists()

        composeRule.runOnIdle { imeVisible.value = true }
        composeRule.onNodeWithText("추천받기").assertDoesNotExist()
        composeRule.onNodeWithText("목표를 직접 적어야 추천받을 수 있어요").assertDoesNotExist()

        composeRule.runOnIdle { imeVisible.value = false }
        composeRule.onNodeWithText("추천받기").assertExists()
    }

    /** 플랜 S15P31E101-735 T8. 초안으로 다시 연 설문은 이미 채운 필수 카드를 마친 카드로 접는다 */
    @Test
    fun `초안으로_다시_열면_채운_카드가_마침이다`() {
        show(
            AiRoutineSurveyUiState(
                input = AiSurveyInput(timesPerWeek = 3, goal = AiGoal.CUSTOM, goalNote = "마라톤", experience = Experience.NONE),
            ),
        )

        listOf("운동 경력", "운동 일정", "운동 목표").forEach { title ->
            composeRule.onNodeWithText(title).assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "마침"))
        }
    }

    /** 플랜 S15P31E101-735 T9. 처음 여는 설문은 지금처럼 경력 카드부터 펼치고 뒤 카드는 남은 카드다 */
    @Test
    fun `처음_열면_뒤_카드는_남음이다`() {
        show(AiRoutineSurveyUiState(input = AiSurveyInput(timesPerWeek = 3, goal = AiGoal.WEIGHT_LOSS)))

        composeRule.onNodeWithText("운동 일정").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "남음"))
    }

    private val state = mutableStateOf(AiRoutineSurveyUiState(input = AiSurveyInput(timesPerWeek = 3)))

    /** 화면을 다시 띄우지 않고 상태만 바꾼다 */
    private fun update(next: AiRoutineSurveyUiState) {
        composeRule.runOnIdle { state.value = next }
        composeRule.waitForIdle()
    }

    private fun show(initial: AiRoutineSurveyUiState) {
        state.value = initial
        composeRule.setContent {
            GTheme { GAiRoutineSurveyScreen(uiState = state.value, actions = AiRoutineSurveyActions()) }
        }
    }
}
