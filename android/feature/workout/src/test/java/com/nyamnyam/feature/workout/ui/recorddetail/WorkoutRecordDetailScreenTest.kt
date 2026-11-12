package com.nyamnyam.feature.workout.ui.recorddetail

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.SavedStateHandle
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.generated.model.PersonalRecordListResponse
import com.nyamnyam.core.network.generated.model.PersonalRecordResponse
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.data.FakeWorkoutRecordRepository
import com.nyamnyam.feature.workout.data.PersonalRecordRepository
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.SessionExercise
import com.nyamnyam.feature.workout.data.model.SessionSet
import com.nyamnyam.feature.workout.data.model.SessionSource
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.SetValues
import com.nyamnyam.feature.workout.data.model.WeightType
import com.nyamnyam.feature.workout.data.model.WorkoutRecordDetail
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal
import java.time.Instant

/** 횟수별 최고 기록 시트와 플랜 S15P31E101-644 T17-T19(시안 W9) */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class WorkoutRecordDetailScreenTest {
    @get:Rule val composeRule = createComposeRule()
    private val records =
        listOf(
            PersonalRecordResponse(12, BigDecimal("90"), PersonalRecordResponse.Kind.RECORD, "2026-11-11T10:00:00+09:00", 7L),
            PersonalRecordResponse(8, BigDecimal("110.00"), PersonalRecordResponse.Kind.BASELINE, "2026-11-11T10:00:00+09:00", 7L),
            PersonalRecordResponse(10, BigDecimal("100"), PersonalRecordResponse.Kind.RECORD, "2026-11-11T10:00:00+09:00", 7L),
        )
    private val session =
        WorkoutSession(
            clientId = "record",
            startedAt = Instant.parse("2026-11-11T01:00:00Z"),
            source = null,
            startExercises = emptyList(),
            performedExercises =
                listOf(
                    SessionExercise(1, null, 42, "벤치프레스", RecordType.WEIGHT_REPS, WeightType.EXTERNAL, 90, false, emptyList()),
                ),
            state = WorkoutSessionState.SAVED,
            endedAt = Instant.parse("2026-11-11T02:00:00Z"),
        )

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `종목을_누르면_횟수별_기록이_뜬다`() {
        var requested: Long? = null
        show(
            PersonalRecordRepository { id ->
                requested = id
                PersonalRecordListResponse(id, "벤치프레스", records)
            },
        )
        composeRule.onNodeWithText("횟수별 최고 기록").assertDoesNotExist()
        composeRule.onNodeWithText("벤치프레스").performScrollTo().performClick()
        assertEquals(42L, requested)
        val positions =
            listOf("8회 · 110.00 kg", "10회 · 100 kg", "12회 · 90 kg").map {
                composeRule
                    .onNodeWithText(it, useUnmergedTree = true)
                    .performScrollTo()
                    .assertIsDisplayed()
                    .fetchSemanticsNode()
                    .positionInRoot.y
            }
        assertTrue(positions.zipWithNext().all { (a, b) -> a < b })
    }

    @Test
    fun `기준선은_깬_기록과_다르게_보인다`() {
        showRecords(records.take(2))
        composeRule.onNodeWithText("이전 최고 무게를 넘은 기록이에요", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule
            .onNodeWithText("처음 든 무게를 기준선으로 보관했어요. 이전 기록을 깬 것은 아니에요.", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun `깬_기록을_서버_종목과_횟수와_무게가_담긴_한_문장으로_읽어_준다`() {
        show(PersonalRecordRepository { PersonalRecordListResponse(it, "서버의 벤치프레스", records.take(1)) })
        composeRule.onNodeWithText("벤치프레스").performScrollTo().performClick()
        composeRule
            .onNode(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.ContentDescription,
                    listOf("서버의 벤치프레스, 12회, 90킬로그램으로 이전 최고 무게를 넘었어요."),
                ),
            ).performScrollTo()
            .assertIsDisplayed()
        composeRule.onAllNodesWithText("12회 · 90 kg").assertCountEquals(0)
        composeRule.onAllNodesWithText("이전 최고 무게를 넘은 기록이에요").assertCountEquals(0)
    }

    @Test
    fun `기준선을_서버_종목과_횟수와_무게가_담긴_한_문장으로_읽어_준다`() {
        show(PersonalRecordRepository { PersonalRecordListResponse(it, "서버의 벤치프레스", listOf(records[1])) })
        composeRule.onNodeWithText("벤치프레스").performScrollTo().performClick()
        composeRule
            .onNode(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.ContentDescription,
                    listOf("서버의 벤치프레스, 8회, 110.00킬로그램은 처음 든 무게를 보관한 기준선이며 이전 기록을 깬 것은 아니에요."),
                ),
            ).performScrollTo()
            .assertIsDisplayed()
        composeRule.onAllNodesWithText("8회 · 110.00 kg").assertCountEquals(0)
        composeRule.onAllNodesWithText("처음 든 무게를 기준선으로 보관했어요. 이전 기록을 깬 것은 아니에요.").assertCountEquals(0)
    }

    @Test
    fun `기록이_없으면_안내를_보인다`() {
        showRecords(emptyList())
        composeRule.onNodeWithText("아직 기록이 없어요").assertIsDisplayed()
        composeRule.onNodeWithText("다시 시도").assertDoesNotExist()
    }

    @Test
    fun `통신이_실패하면_다시_시도를_안내한다`() {
        var calls = 0
        show(
            PersonalRecordRepository {
                calls++
                if (calls == 1) throw ApiException(500, "UNKNOWN", "서버 오류")
                PersonalRecordListResponse(it, "벤치프레스", records.take(1))
            },
        )
        composeRule.onNodeWithText("벤치프레스").performScrollTo().performClick()
        composeRule.onNodeWithText("기록을 불러오지 못했어요. 다시 시도해 주세요.").assertIsDisplayed()
        composeRule.onNodeWithText("아직 기록이 없어요").assertDoesNotExist()
        composeRule.onNodeWithText("다시 시도").performClick()
        composeRule.onNodeWithText("12회 · 90 kg", useUnmergedTree = true).assertIsDisplayed()
        assertEquals(2, calls)
    }

    @Test
    fun `시트를_닫아도_종목_카드와_총_볼륨이_남는다`() {
        showRecords(emptyList())
        composeRule.onNodeWithText("닫기").performClick()
        composeRule.onNodeWithText("횟수별 최고 기록").assertDoesNotExist()
        composeRule.onNodeWithText("벤치프레스").assertIsDisplayed()
        composeRule.onNodeWithText("600kg", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
    }

    /** 플랜 S15P31E101-644 T17. 머리에 "10월 27일 화요일 · 오후 7:02 – 7:54"와 루틴 이름, 수치 칸은 시간·볼륨뿐이다 */
    @Test
    fun headerShowsDateTimeRangeAndRoutine() {
        showState(pushDay())

        composeRule.onNodeWithText("10월 27일 화요일 · 오후 7:02 – 7:54").assertIsDisplayed()
        composeRule.onNodeWithText("푸시 데이").assertIsDisplayed()
        composeRule.onNodeWithText("52분", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("8,250kg", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithText("kcal", substring = true, useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("서버 저장 완료", useUnmergedTree = true).assertCountEquals(0)
    }

    /** T18. 값이 다른 세트가 있는 종목은 세트·무게·횟수 표, 모든 세트가 같은 종목은 한 줄 요약이다 */
    @Test
    fun uniformSetsCollapseAndVariedSetsShowTable() {
        showState(pushDay())

        // 표의 줄은 보조기술이 "세트, 무게, 횟수" 한 문장으로 읽는다
        composeRule.onNodeWithContentDescription("1세트, 82.5kg, 8회").assertExists()
        composeRule.onNodeWithContentDescription("5세트, 80kg, 8회").assertExists()
        composeRule.onAllNodesWithText("82.5kg × 8 · 5세트", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("숄더 프레스"))
        composeRule.onNodeWithText("30kg × 10 · 3세트", useUnmergedTree = true).assertIsDisplayed()
    }

    /** T19. 새 PR을 세운 종목에만 "새 기록"이 붙고, 계획 보기에는 붙지 않는다 */
    @Test
    fun newRecordBadgeOnlyOnPrExercise() {
        showState(pushDay())

        composeRule.onAllNodesWithText("새 기록", useUnmergedTree = true).assertCountEquals(1)
        val bench =
            composeRule
                .onNodeWithText("벤치프레스", useUnmergedTree = true)
                .fetchSemanticsNode()
                .positionInRoot.y
        val badge =
            composeRule
                .onNodeWithText("새 기록", useUnmergedTree = true)
                .fetchSemanticsNode()
                .positionInRoot.y
        assertTrue(kotlin.math.abs(bench - badge) < 40f)

        showPlan.value = true
        composeRule.onAllNodesWithText("새 기록", useUnmergedTree = true).assertCountEquals(0)
    }

    private val showPlan = mutableStateOf(false)

    private fun showState(state: WorkoutRecordDetailUiState) {
        composeRule.setContent { GTheme { WorkoutRecordDetailScreen(state.copy(showPlan = showPlan.value)) } }
    }

    private fun pushDay(): WorkoutRecordDetailUiState {
        val bench =
            SessionExercise(
                1,
                1,
                42,
                "벤치프레스",
                RecordType.WEIGHT_REPS,
                WeightType.EXTERNAL,
                90,
                false,
                listOf("82.5", "82.5", "82.5", "82.5", "80").mapIndexed { index, kg -> done(index + 1, kg, 8) },
            )
        val shoulder =
            SessionExercise(2, 2, 7, "숄더 프레스", RecordType.WEIGHT_REPS, WeightType.EXTERNAL, 90, false, (1..3).map { done(it, "30", 10) })
        val pushSession =
            WorkoutSession(
                clientId = "push",
                startedAt = Instant.parse("2026-10-27T10:02:00Z"),
                source = SessionSource(1, "푸시 데이"),
                startExercises = listOf(bench, shoulder),
                performedExercises = listOf(bench, shoulder),
                state = WorkoutSessionState.SAVED,
                endedAt = Instant.parse("2026-10-27T10:54:00Z"),
            )
        return WorkoutRecordDetailUiState(isLoading = false, session = pushSession, totalVolumeKg = 8250, newRecordExerciseIds = setOf(42L))
    }

    private fun done(
        setNo: Int,
        kg: String,
        reps: Int,
    ) = SessionSet(setNo, setNo, SetValues(BigDecimal(kg), reps), SetValues(BigDecimal(kg), reps), SetStatus.COMPLETED, Instant.EPOCH)

    private fun showRecords(records: List<PersonalRecordResponse>) {
        show(PersonalRecordRepository { PersonalRecordListResponse(it, "벤치프레스", records) })
        composeRule.onNodeWithText("벤치프레스").performScrollTo().performClick()
    }

    private fun show(personal: PersonalRecordRepository) {
        val vm =
            WorkoutRecordDetailViewModel(
                FakeWorkoutRecordRepository(detail = WorkoutRecordDetail.Found(session, totalVolumeKg = 600)),
                SavedStateHandle(mapOf(WorkoutRecordDetailNavigation.ARG_CLIENT_ID to "record")),
                personal,
            )
        composeRule.setContent {
            GTheme {
                WorkoutRecordDetailScreen(
                    vm.uiState.collectAsState().value,
                    onExerciseClick = vm::onExerciseClick,
                    onPersonalRecordsDismiss = vm::onPersonalRecordsDismiss,
                    onPersonalRecordsRetry = vm::onPersonalRecordsRetry,
                )
            }
        }
    }
}
