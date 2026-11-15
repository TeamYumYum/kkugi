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
import com.nyamnyam.feature.workout.data.model.RoutineDraft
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
 * 시안 W8의 스트릭 문장·주 표시·수치 칸과 유지 기능(배지 시트, 루틴 반영, 전송 상태, 확인)을 본다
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
                    WorkoutFinishUiState(isLoading = false, result = SAVED.copy(newRecords = listOf(newRecord))),
                    onDone = {},
                )
            }
        }
        composeRule.onNodeWithText("새 기록 1개", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("벤치프레스 82.5kg × 8회", useUnmergedTree = true).assertExists()
        composeRule.onAllNodesWithText("올려 둘게요", substring = true, useUnmergedTree = true).assertCountEquals(0)
    }

    /** 화면 설계 2 W8′-1. 결과가 있으면 "기록 보기"로 이번 세션 상세를 연다 */
    @Test
    fun `기록_보기를_누르면_이번_세션_ID를_넘긴다`() {
        var opened: String? = null
        composeRule.setContent {
            GTheme {
                WorkoutFinishScreen(
                    WorkoutFinishUiState(isLoading = false, result = RESULT.copy(clientId = "session-1")),
                    onDone = {},
                    onOpenRecord = { opened = it },
                )
            }
        }
        composeRule.onNodeWithText("기록 보기").performScrollTo().performClick()
        assertEquals("session-1", opened)
    }

    @Test
    fun `기록_보기_진입점이_없으면_단추를_그리지_않는다`() {
        show(emptyList())
        composeRule.onAllNodesWithText("기록 보기").assertCountEquals(0)
    }

    @Test
    fun `새_기록이_없으면_그_칸을_그리지_않는다`() {
        composeRule.setContent { GTheme { WorkoutFinishScreen(WorkoutFinishUiState(isLoading = false, result = SAVED), onDone = {}) } }
        composeRule.onAllNodesWithText("새 기록", substring = true, useUnmergedTree = true).assertCountEquals(0)
    }

    /** 화면 설계 2 W8′-2. 올리기 전에는 새 기록 대신 올린 뒤에 알린다는 줄이다 */
    @Test
    fun `올리기_전에는_새_기록을_기다린다`() {
        show(emptyList())
        composeRule.onNodeWithText("새 기록은 기록을 올린 뒤에 알려 드려요", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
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
                        result = SAVED.copy(totalVolumeKg = 8250, elapsed = Duration.ofMinutes(52), totalSets = 4),
                        streak = FinishStreak(4, null, StreakStatus.SHOWN),
                        weeks = weeks,
                    ),
                    onDone = {},
                )
            }
        }

        composeRule.onNodeWithText("4주 연속 운동했어요!").assertIsDisplayed()
        composeRule.onNodeWithText("9/28", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("10/26", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("9월 28일 주, 목표 미달성").assertExists()
        composeRule.onNodeWithContentDescription("10월 5일 주, 판정 없음").assertExists()
        composeRule.onNodeWithContentDescription("10월 12일 주, 목표 달성").assertExists()
        composeRule.onNodeWithContentDescription("이번 주").assertExists()
        composeRule.onNodeWithText("52분", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("8,250kg", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("완료 세트 3 / 4").assertExists()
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
        composeRule.onAllNodesWithText("주 연속", substring = true).assertCountEquals(0)
        composeRule.onNodeWithContentDescription("이번 주").assertDoesNotExist()
    }

    /** 플랜 S15P31E101-668 T3(W8′-2). 연결이 없으면 마지막으로 확인한 스트릭에 받은 시각을 붙인다 */
    @Test
    fun `대기_중_스트릭은_확인한_시각을_적는다`() {
        val checkedAt = Instant.now()
        composeRule.setContent {
            GTheme {
                WorkoutFinishScreen(
                    WorkoutFinishUiState(
                        isLoading = false,
                        result = RESULT,
                        streak = FinishStreak(3, null, StreakStatus.WAITING, checkedAt),
                    ),
                    onDone = {},
                )
            }
        }

        composeRule.onNodeWithText("마지막으로 확인한 스트릭 · ${checkedAtText(checkedAt)}").assertIsDisplayed()
    }

    /** 플랜 S15P31E101-668 T4. 오늘 받은 값은 시각만, 다른 날 받은 값은 날짜와 시각을 적는다 */
    @Test
    fun `확인한_시각은_오늘이면_시각만_적는다`() {
        val zone = java.time.ZoneId.of("Asia/Seoul")
        val checkedAt = Instant.parse("2026-10-27T09:12:00Z")
        assertEquals("오후 6:12", checkedAtText(checkedAt, zone, LocalDate.parse("2026-10-27")))
        assertEquals("10월 27일 오후 6:12", checkedAtText(checkedAt, zone, LocalDate.parse("2026-10-28")))
    }

    /** T15, 화면 설계 2 W8′-2. 연결 없음 띠와 전송 대기 칩, 연결되면 할 일이 보인다 */
    @Test
    fun `전송_상태가_보인다`() {
        show(emptyList())

        composeRule.onNodeWithText("연결이 없어요. 기록은 이 폰에 저장했어요", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithContentDescription("전송 대기").assertExists()
        composeRule.onNodeWithText(PENDING_NOTE, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
    }

    /** 화면 설계 2 W8′-2·W42. 막힌 반영 줄은 이유를 줄 안에 적고 누를 수 없다 */
    @Test
    fun `막힌_반영_줄은_이유를_적는다`() {
        var applied = 0
        val state =
            mutableStateOf(
                WorkoutFinishUiState(
                    isLoading = false,
                    result = RESULT,
                    routineApply = RoutineApply(visible = true, routineName = "상체 A", blocked = RoutineApplyBlock.OFFLINE),
                ),
            )
        composeRule.setContent { GTheme { WorkoutFinishScreen(uiState = state.value, onDone = {}, onApplyToRoutine = { applied++ }) } }

        composeRule.onNodeWithText("연결되면 반영할 수 있어요", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("루틴에 반영하기", useUnmergedTree = true).performClick()
        assertEquals(0, applied)

        composeRule.runOnIdle {
            state.value =
                state.value.copy(
                    routineApply =
                        RoutineApply(
                            visible = true,
                            routineName = "상체 A",
                            notice = RoutineApplyNotice.GONE,
                            blocked = RoutineApplyBlock.DELETED,
                        ),
                )
        }
        composeRule.onNodeWithText("루틴에 반영할 수 없어요", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("운동하는 동안 상체 A가 삭제됐어요", useUnmergedTree = true).assertExists()
    }

    /** 화면 설계 2 W41·W40. 덮어쓰기 확인은 바뀌는 세트와 값을 적고, 반영 뒤 시트는 바뀐 목표와 그대로 둔 것을 적는다 */
    @Test
    fun `확인_창과_반영_결과_시트`() {
        val changes = listOf(RoutineChange("인클라인 덤벨 프레스", 2, "24", "26"), RoutineChange("인클라인 덤벨 프레스", 3, "24", "26"))
        val state =
            mutableStateOf(
                WorkoutFinishUiState(
                    isLoading = false,
                    result = SAVED.copy(routineName = "푸시 데이"),
                    routineApply = RoutineApply(visible = true, routineName = "푸시 데이", confirming = true, confirmChanges = changes),
                ),
            )
        composeRule.setContent { GTheme { WorkoutFinishScreen(uiState = state.value, onDone = {}) } }

        composeRule.onNodeWithText("푸시 데이가 그사이 바뀌었어요").assertIsDisplayed()
        composeRule
            .onNodeWithText("운동하는 동안 루틴이 수정됐어요. 반영하면 지금 루틴의 인클라인 덤벨 프레스 2·3세트 무게가 26kg으로 바뀌어요.")
            .assertIsDisplayed()

        val plan =
            RoutineApplyPlan(
                RoutineDraft(),
                RoutineDraft(),
                1,
                changes,
                listOf(RoutineKept("숄더 프레스", listOf(3)), RoutineKept("덤벨 플라이", emptyList())),
                unchangedOthers = true,
                addedExercises = false,
            )
        composeRule.runOnIdle {
            state.value =
                state.value.copy(
                    routineApply = RoutineApply(visible = true, routineName = "푸시 데이", notice = RoutineApplyNotice.APPLIED, applied = plan),
                )
        }
        composeRule.onNodeWithText("바뀐 목표").assertExists()
        composeRule.onNodeWithText("인클라인 덤벨 프레스 3세트").assertExists()
        composeRule
            .onNodeWithText(
                "횟수와 휴식은 그대로예요. 건너뛴 숄더 프레스 3세트와 덤벨 플라이도 그대로 두었어요. 다른 종목은 목표와 같은 무게를 들어서 바뀌지 않았어요.",
            ).assertExists()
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
                    WorkoutFinishUiState(isLoading = false, result = SAVED.copy(newRecords = listOf(newRecord))),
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
    fun `첫_운동을_완료하면_배지_시트가_뜬다`() {
        val state = mutableStateOf(WorkoutFinishUiState(isLoading = false, result = RESULT))
        composeRule.setContent { GTheme { WorkoutFinishScreen(uiState = state.value, onDone = {}) } }
        composeRule.onNodeWithText("새 배지").assertDoesNotExist()

        composeRule.runOnIdle {
            state.value = state.value.copy(result = RESULT.copy(uploadState = WorkoutSessionState.SAVED, newBadges = listOf(firstBadge)))
        }

        composeRule.onNodeWithText("${firstBadge.name} 배지를 받았어요").assertIsDisplayed()
        composeRule.onNodeWithText(firstBadge.description).assertIsDisplayed()
        composeRule.onNodeWithText("11월 10일").assertIsDisplayed()
    }

    @Test
    fun `배지가_없으면_시트가_뜨지_않는다`() {
        show(emptyList())

        composeRule.onNodeWithText("새 배지").assertDoesNotExist()
        composeRule.onNode(badgeDialog()).assertDoesNotExist()
        composeRule.onNodeWithText("운동을 마쳤어요").assertIsDisplayed()
    }

    @Test
    fun `시트를_닫아도_완료_화면은_남는다`() {
        var done = 0
        show(listOf(firstBadge), onDone = { done++ })

        sheetConfirm().performClick()

        composeRule.onNodeWithText("새 배지").assertDoesNotExist()
        composeRule.onNodeWithText("운동을 마쳤어요").assertIsDisplayed()
        composeRule.onNodeWithText(PENDING_NOTE, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        assertEquals(0, done)
    }

    @Test
    fun `배지가_둘이면_차례로_띄운다`() {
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
        composeRule.onNodeWithText("${firstBadge.name} 배지를 받았어요").assertIsDisplayed()
        composeRule.onNodeWithText("둘째 배지를 받았어요").assertDoesNotExist()

        sheetConfirm().performClick()
        restoration.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText("${firstBadge.name} 배지를 받았어요").assertDoesNotExist()
        composeRule.onNodeWithText("둘째 배지를 받았어요").assertIsDisplayed()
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

        composeRule.onNodeWithText("새 배지").assertDoesNotExist()
        composeRule.onNodeWithText("1주 연속 운동했어요!").assertIsDisplayed()

        // 세션이 바뀌면 이전 세션의 소비 순번을 쓰지 않는다.
        composeRule.runOnIdle { state.value = state.value.copy(result = RESULT.copy(clientId = "another-session", newBadges = badges)) }
        composeRule.onNodeWithText("${firstBadge.name} 배지를 받았어요").assertIsDisplayed()
    }

    @Test
    fun `보조_버튼_없이_확인만_그린다`() {
        show(listOf(firstBadge))

        composeRule.onAllNodesWithText("배지 모음 보기").assertCountEquals(0)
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
                routineApply = RoutineApply(visible = true, enabled = true, routineName = "상체 A"),
            )
        composeRule.setContent { GTheme { WorkoutFinishScreen(uiState = state, onDone = {}, onApplyToRoutine = { applied++ }) } }

        composeRule.onNodeWithText("상체 A에 반영하기", useUnmergedTree = true).performScrollTo().performClick()

        assertEquals(1, applied)
    }

    private fun badgeDialog() = isDialog() and hasAnyDescendant(hasText("새 배지"))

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
        val SAVED = RESULT.copy(uploadState = WorkoutSessionState.SAVED)
        const val PENDING_NOTE = "연결되면 자동으로 올리고, 이번 주 목표를 다시 확인해요"
    }
}
