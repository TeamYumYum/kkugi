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

/** 플랜 S15P31E101-491 T24. Route와 같이 [GTheme]로 감싼 [GWorkoutFinishScreen]의 "루틴에 반영하기"가 콜백을 한 번 부른다 */
@RunWith(RobolectricTestRunner::class)
class GWorkoutFinishScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val firstBadge: NewBadgeResponse =
        NetworkJson.decodeFromString(
            """{"code":"FIRST_WORKOUT","name":"서버가 준 첫 운동 이름","description":"첫 운동 기록","category":"WORKOUT",
                "conditionKind":"FIRST_RECORD","threshold":1,"earnedAt":"2026-11-10T10:00:00+09:00"}""",
        )

    private val newRecord =
        NewRecordResponse(42, "스쿼트", 8, java.math.BigDecimal("110.00"))

    @Test
    fun `새_기록이_있으면_종목과_횟수와_무게를_보인다`() {
        composeRule.setContent {
            GTheme {
                GWorkoutFinishScreen(
                    WorkoutFinishUiState(isLoading = false, result = RESULT.copy(newRecords = listOf(newRecord))),
                    onDone = {},
                )
            }
        }
        composeRule.onNodeWithText("새 기록!").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("스쿼트", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("8회 · 110.00 kg", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `새_기록이_없으면_그_칸을_그리지_않는다`() {
        show(emptyList())
        composeRule.onNodeWithText("새 기록!").assertDoesNotExist()
    }

    @Test
    fun `새_기록을_한_문장으로_읽어_준다`() {
        composeRule.setContent {
            GTheme {
                GWorkoutFinishScreen(
                    WorkoutFinishUiState(isLoading = false, result = RESULT.copy(newRecords = listOf(newRecord))),
                    onDone = {},
                )
            }
        }
        composeRule
            .onNode(
                SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("스쿼트, 8회, 110.00킬로그램의 새 기록을 세웠어요.")),
            ).performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun `첫_운동을_완료하면_뱃지_시트가_뜬다`() {
        val state = mutableStateOf(WorkoutFinishUiState(isLoading = false, result = RESULT))
        composeRule.setContent { GTheme { GWorkoutFinishScreen(uiState = state.value, onDone = {}) } }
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
        composeRule.onNodeWithText("상체 A").assertIsDisplayed()
    }

    @Test
    fun `시트를_닫아도_완료_화면은_남는다`() {
        var done = 0
        show(listOf(firstBadge), onDone = { done++ })

        sheetConfirm().performClick()

        composeRule.onNodeWithText("새 뱃지").assertDoesNotExist()
        composeRule.onNodeWithText("상체 A").assertIsDisplayed()
        composeRule.onNodeWithText("벤치프레스").performScrollTo().assertIsDisplayed()
        assertEquals(0, done)
    }

    @Test
    fun `뱃지가_둘이면_차례로_띄운다`() {
        val second = firstBadge.copy(code = "SECOND", name = "둘째", description = "둘째 설명")
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            GTheme {
                GWorkoutFinishScreen(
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
        restoration.setContent { GTheme { GWorkoutFinishScreen(uiState = state.value, onDone = {}) } }
        repeat(2) { sheetConfirm().performClick() }

        composeRule.runOnIdle { state.value = state.value.copy(streak = FinishStreak(1, null, StreakStatus.SHOWN)) }
        restoration.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText("새 뱃지").assertDoesNotExist()
        composeRule.onNodeWithText("상체 A").assertIsDisplayed()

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
        composeRule.setContent { GTheme { GWorkoutFinishScreen(uiState = state, onDone = {}, onApplyToRoutine = { applied++ }) } }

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
                GWorkoutFinishScreen(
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
