package com.nyamnyam.feature.workout.ui.recorddetail

import androidx.compose.runtime.collectAsState
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.SavedStateHandle
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.generated.model.PersonalRecordListResponse
import com.nyamnyam.core.network.generated.model.PersonalRecordResponse
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.data.FakeWorkoutRecordRepository
import com.nyamnyam.feature.workout.data.PersonalRecordRepository
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.SessionExercise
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

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class GWorkoutRecordDetailScreenTest {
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
                GWorkoutRecordDetailScreen(
                    vm.uiState.collectAsState().value,
                    onExerciseClick = vm::onExerciseClick,
                    onPersonalRecordsDismiss = vm::onPersonalRecordsDismiss,
                    onPersonalRecordsRetry = vm::onPersonalRecordsRetry,
                )
            }
        }
    }
}
