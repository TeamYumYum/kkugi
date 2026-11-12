package com.nyamnyam.feature.workout.ui.workoutfinish

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.nyamnyam.core.network.NetworkJson
import com.nyamnyam.core.network.generated.model.NewBadgeResponse
import com.nyamnyam.core.network.generated.model.NewRecordResponse
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

/**
 * 플랜 S15P31E101-491 T24, S15P31E101-102 T7, S15P31E101-644 T12-T15. Route와 같이 [GTheme]로 감싼 [WorkoutFinishScreen]을 그린다.
 * 시안 W8의 스트릭 문장·주 표시·수치 칸과 유지 기능(뱃지 시트, 루틴 반영, 전송 상태, 확인)을 본다
 */
@RunWith(RobolectricTestRunner::class)
class WorkoutFinishScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val firstBadge: NewBadgeResponse =
        NetworkJson.decodeFromString(
            """{"code":"FIRST_WORKOUT","name":"서버가 준 첫 운동 이름","description":"첫 운동 기록","category":"WORKOUT",
                "conditionKind":"FIRST_RECORD","threshold":1,"earnedAt":"2026-11-10T10:00:00+09:00"}""",
        )

    private val newRecord =
        NewRecordResponse(42, "벤치프레스", 8, java.math.BigDecimal("82.50"))

    /** T13. "벤치프레스 새 기록 82.5kg"과 횟수만 보이고 다음 무게 제안 문구는 없다 */
    @Test
    fun `새_기록이_있으면_종목과_무게를_보이고_코칭_문구는_없다`() {
        composeRule.setContent {
            GTheme {
                WorkoutFinishScreen(
                    WorkoutFinishUiState(isLoading = false, result = RESULT.copy(newRecords = listOf(newRecord))),
                    onDone = {},
                )
            }
        }
        composeRule.onNodeWithText("벤치프레스 새 기록 82.5kg", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("8회로 세운 기록이에요", useUnmergedTree = true).assertExists()
        composeRule.onAllNodesWithText("올려 둘게요", substring = true, useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun `새_기록이_없으면_그_칸을_그리지_않는다`() {
        show(emptyList())
        composeRule.onAllNodesWithText("새 기록", substring = true, useUnmergedTree = true).assertCountEquals(0)
    }

    /** T12. 불꽃 숫자와 "N주째" 문장, 최근 5주 표시, 운동 시간·총 볼륨만 보이고 소모 칼로리는 없다 */
    @Test
    fun `스트릭_문장과_주_표시와_수치_칸을_보이고_칼로리는_없다`() {
        val monday = LocalDate.parse("2026-10-26")
        val weeks =
            (4 downTo 0).map { back ->
                FinishWeek(
                    monday.minusWeeks(back.toLong()),
                    when (back) {
                        0 -> FinishWeekState.CURRENT
                        4 -> FinishWeekState.MISSED
                        3 -> FinishWeekState.NONE
                        else -> FinishWeekState.DONE
                    },
                )
            }
        composeRule.setContent {
            GTheme {
                WorkoutFinishScreen(
                    WorkoutFinishUiState(
                        isLoading = false,
                        result = RESULT.copy(totalVolumeKg = 8250, elapsed = Duration.ofMinutes(52)),
                        streak = FinishStreak(4, null, StreakStatus.SHOWN),
                        weeks = weeks,
                    ),
                    onDone = {},
                )
            }
        }

        composeRule.onNodeWithText("4주째 꾸준히 운동하고 있어요!").assertIsDisplayed()
        composeRule.onNodeWithText("9/28", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("10/26", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("9월 28일 주, 목표 미달성").assertExists()
        composeRule.onNodeWithContentDescription("10월 5일 주, 판정 없음").assertExists()
        composeRule.onNodeWithContentDescription("10월 12일 주, 목표 달성").assertExists()
        composeRule.onNodeWithContentDescription("이번 주").assertExists()
        composeRule.onNodeWithText("52분", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("8,250kg", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithText("kcal", substring = true, useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("소모", substring = true, useUnmergedTree = true).assertCountEquals(0)
    }

    /** 스트릭을 모르면 숫자 없이 "운동을 마쳤어요"와 연결 안내를 보이고, 이력이 없으면 주 표시를 그리지 않는다 */
    @Test
    fun `스트릭을_모르면_마침_문장과_안내만_보인다`() {
        composeRule.setContent {
            GTheme {
                WorkoutFinishScreen(
                    WorkoutFinishUiState(isLoading = false, result = RESULT, streak = FinishStreak(null, null, StreakStatus.WAITING)),
                    onDone = {},
                )
            }
        }

        composeRule.onNodeWithText("운동을 마쳤어요").assertIsDisplayed()
        composeRule.onNodeWithText("연결되면 스트릭을 확인할 수 있어요.").assertIsDisplayed()
        composeRule.onAllNodesWithText("주째", substring = true).assertCountEquals(0)
        composeRule.onNodeWithContentDescription("이번 주").assertDoesNotExist()
    }

    /** T15. 전송 대기 상태와 안내가 남아 있다 */
    @Test
    fun `전송_상태가_보인다`() {
        show(emptyList())

        composeRule.onNodeWithText("서버 전송 · 전송 대기", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("연결되면 자동으로 올려요. 기록은 폰에 남아 있어요.", useUnmergedTree = true).assertExists()
    }

    /** S15P31E101-102 T7. "확인"과 찾을 수 없음의 "운동 홈으로"가 모두 onDone을 한 번 부른다 */
    @Test
    fun `확인과_운동_홈으로가_onDone을_부른다`() {
        val state = mutableStateOf(WorkoutFinishUiState(isLoading = false, result = RESULT))
        var done = 0
        composeRule.setContent { GTheme { WorkoutFinishScreen(uiState = state.value, onDone = { done++ }) } }

        composeRule.onNodeWithText("확인").performScrollTo().performClick()
        assertEquals(1, done)

        composeRule.runOnIdle { state.value = WorkoutFinishUiState(isLoading = false) }
        composeRule.onNodeWithText("기록을 찾을 수 없어요.").assertExists()
        composeRule.onNodeWithText("운동 홈으로").performClick()
        assertEquals(2, done)
    }

    @Test
    fun `새_기록을_한_문장으로_읽어_준다`() {
        composeRule.setContent {
            GTheme {
                WorkoutFinishScreen(
                    WorkoutFinishUiState(isLoading = false, result = RESULT.copy(newRecords = listOf(newRecord))),
                    onDone = {},
                )
            }
        }
        composeRule
            .onNode(
                SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("벤치프레스, 8회, 82.5킬로그램의 새 기록을 세웠어요.")),
            ).performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun `첫_운동을_완료하면_뱃지_시트가_뜬다`() {
        val state = mutableStateOf(WorkoutFinishUiState(isLoading = false, result = RESULT))
        composeRule.setContent { GTheme { WorkoutFinishScreen(uiState = state.value, onDone = {}) } }
        composeRule.onNodeWithText("새 뱃지").assertDoesNotExist()

        composeRule.runOnIdle {
            state.value = state.value.copy(result = RESULT.copy(uploadState = WorkoutSessionState.SAVED, newBadges = listOf(firstBadge)))
        }

        composeRule.onNodeWithText("${firstBadge.name} 뱃지를 받았어요").assertIsDisplayed()
        composeRule.onNodeWithText(firstBadge.description).assertIsDisplayed()
        composeRule.onNodeWithText("11월 10일").assertIsDisplayed()
    }

    @Test
    fun `뱃지가_없으면_시트가_뜨지_않는다`() {
        show(emptyList())

        composeRule.onNodeWithText("새 뱃지").assertDoesNotExist()
        composeRule.onNode(badgeDialog()).assertDoesNotExist()
        composeRule.onNodeWithText("운동을 마쳤어요").assertIsDisplayed()
    }

    @Test
    fun `시트를_닫아도_완료_화면은_남는다`() {
        var done = 0
        show(listOf(firstBadge), onDone = { done++ })

        sheetConfirm().performClick()

        composeRule.onNodeWithText("새 뱃지").assertDoesNotExist()
        composeRule.onNodeWithText("운동을 마쳤어요").assertIsDisplayed()
        composeRule.onNodeWithText("서버 전송 · 전송 대기", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        assertEquals(0, done)
    }

    @Test
    fun `뱃지가_둘이면_차례로_띄운다`() {
        val second = firstBadge.copy(code = "SECOND", name = "둘째", description = "둘째 설명")
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            GTheme {
                WorkoutFinishScreen(
                    uiState = WorkoutFinishUiState(isLoading = false, result = RESULT.copy(newBadges = listOf(firstBadge, second))),
                    onDone = {},
                )
            }
        }
        composeRule.onNodeWithText("${firstBadge.name} 뱃지를 받았어요").assertIsDisplayed()
        composeRule.onNodeWithText("둘째 뱃지를 받았어요").assertDoesNotExist()

        sheetConfirm().performClick()
        restoration.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText("${firstBadge.name} 뱃지를 받았어요").assertDoesNotExist()
        composeRule.onNodeWithText("둘째 뱃지를 받았어요").assertIsDisplayed()
        composeRule.onNodeWithText("둘째 설명").assertIsDisplayed()
    }

    @Test
    fun `모두_닫은_뒤_다시_뜨지_않는다`() {
        val badges = listOf(firstBadge, firstBadge.copy(code = "SECOND", name = "둘째"))
        val state = mutableStateOf(WorkoutFinishUiState(isLoading = false, result = RESULT.copy(newBadges = badges)))
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent { GTheme { WorkoutFinishScreen(uiState = state.value, onDone = {}) } }
        repeat(2) { sheetConfirm().performClick() }

        composeRule.runOnIdle { state.value = state.value.copy(streak = FinishStreak(1, null, StreakStatus.SHOWN)) }
        restoration.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText("새 뱃지").assertDoesNotExist()
        composeRule.onNodeWithText("1주째 꾸준히 운동하고 있어요!").assertIsDisplayed()

        // 세션이 바뀌면 이전 세션의 소비 순번을 쓰지 않는다.
        composeRule.runOnIdle { state.value = state.value.copy(result = RESULT.copy(clientId = "another-session", newBadges = badges)) }
        composeRule.onNodeWithText("${firstBadge.name} 뱃지를 받았어요").assertIsDisplayed()
    }

    @Test
    fun `보조_버튼_없이_확인만_그린다`() {
        show(listOf(firstBadge))

        composeRule.onAllNodesWithText("뱃지 모음 보기").assertCountEquals(0)
        composeRule
            .onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button) and hasAnyAncestor(badgeDialog()))
            .assertCountEquals(1)
        sheetConfirm().assertIsDisplayed()
    }

    @Test
    fun applyButtonCallsBack() {
        var applied = 0
        val state =
            WorkoutFinishUiState(
                isLoading = false,
                result = RESULT,
                routineApply = RoutineApply(visible = true, enabled = true),
            )
        composeRule.setContent { GTheme { WorkoutFinishScreen(uiState = state, onDone = {}, onApplyToRoutine = { applied++ }) } }

        composeRule.onNodeWithText("루틴에 반영하기").performScrollTo().performClick()

        assertEquals(1, applied)
    }

    private fun badgeDialog() = isDialog() and hasAnyDescendant(hasText("새 뱃지"))

    private fun sheetConfirm() = composeRule.onNode(hasText("확인") and hasAnyAncestor(badgeDialog()))

    private fun show(
        badges: List<NewBadgeResponse>,
        onDone: () -> Unit = {},
    ) {
        composeRule.setContent {
            GTheme {
                WorkoutFinishScreen(
                    uiState = WorkoutFinishUiState(isLoading = false, result = RESULT.copy(newBadges = badges)),
                    onDone = onDone,
                )
            }
        }
    }

    private companion object {
        val RESULT =
            FinishResult(
                routineName = "상체 A",
                startedAt = Instant.parse("2026-10-28T01:00:00Z"),
                endedAt = Instant.parse("2026-10-28T01:45:00Z"),
                elapsed = Duration.ofMinutes(45),
                exercises = listOf(FinishedExercise("벤치프레스", 3)),
                uploadState = WorkoutSessionState.PENDING_UPLOAD,
                clientId = "finished",
            )
    }
}
