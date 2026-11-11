package com.nyamnyam.feature.workout.ui.exercisesearch

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.intercept.Interceptor
import coil3.request.ErrorResult
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.Equipment
import com.nyamnyam.feature.workout.data.model.Exercise
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.WeightType
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.util.Collections

/**
 * 플랜 S15P31E101-265의 T2·T3(S15P31E101-645에서 G 화면으로 옮김), S15P31E101-490 T15, S15P31E101-487 T10, S15P31E101-645 T11.
 * 무상태 [ExerciseSearchScreen]을 Robolectric으로 그려 운동마다 썸네일 자리가 있는지, 시작 자세 URL로 그림을
 * 요청하는지, 출처 문구가 있는지 본다. Coil 싱글톤 로더를 요청만 기록하고 실패를 돌려주는 로더로 바꿔 네트워크를 쓰지 않는다.
 */
@OptIn(DelicateCoilApi::class)
@RunWith(RobolectricTestRunner::class)
class ExerciseSearchScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val requested: MutableList<Any> = Collections.synchronizedList(mutableListOf())

    @Before
    fun recordImageRequests() {
        SingletonImageLoader.setUnsafe(
            ImageLoader
                .Builder(RuntimeEnvironment.getApplication())
                .components {
                    add(
                        Interceptor { chain ->
                            requested += chain.request.data
                            ErrorResult(null, chain.request, IllegalStateException("테스트는 네트워크로 그림을 받지 않는다"))
                        },
                    )
                }.build(),
        )
    }

    @After
    fun resetImageLoader() = SingletonImageLoader.reset()

    @Test
    fun showsThumbnailForEachExercise() {
        setScreen()

        composeRule.onNodeWithText("바벨 벤치프레스").assertIsDisplayed()
        composeRule.onNodeWithText("머신 숄더 프레스").assertIsDisplayed()
        // REQ-WORKOUT-04: 줄마다 부위와 장비가 보인다(리뷰 F1)
        composeRule.onNodeWithText("Bench Press: Barbell · 가슴 · 바벨 · 무게 · 횟수", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Seated Shoulder Press Machine · 어깨 · 머신 · 무게 · 횟수", useUnmergedTree = true).assertIsDisplayed()
        // 줄이 의미를 하나로 합치므로 썸네일은 합치기 전 트리에서 찾는다
        composeRule.onAllNodesWithTag(EXERCISE_THUMBNAIL_TAG, useUnmergedTree = true).assertCountEquals(2)
    }

    @Test
    fun requestsStartImageUrlOnly() {
        setScreen()

        composeRule.waitUntil(timeoutMillis = 5_000) { requested.any { it is String } }

        assertEquals(listOf(START_IMAGE_URL), requested.filterIsInstance<String>())
    }

    @Test
    fun attributionMentionsImages() {
        setScreen()
        val attribution = "운동 데이터와 그림: Everkinetic (CC BY-SA 4.0), 한국어 이름·분류 수정. 유산소 기구 그림은 팀 제작"

        // 목록 맨 아래 행이라 Robolectric 기본 화면 밖에 있다. 목록을 그 행까지 내린 뒤 본다
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(attribution))

        composeRule.onNodeWithText(attribution).assertIsDisplayed()
    }

    @Test
    fun selectsSingleExercise() {
        val selected = mutableListOf<Long>()
        show(ExerciseSearchUiState(isLoading = false, hasCatalog = true, exercises = exercises), onSelected = { selected += it })
        composeRule.onNodeWithText("바벨 벤치프레스").performClick()
        assertEquals(listOf(42L), selected)
    }

    /** 플랜 S15P31E101-490 T15. 부위가 고정이면 부위 칩이 없고 유산소 안내가 보인다 */
    @Test
    fun lockedBodyPartHidesChips() {
        show(ExerciseSearchUiState(bodyPart = BodyPart.CARDIO, bodyPartLocked = true, isLoading = false, hasCatalog = true))
        composeRule.onNodeWithText("전체").assertDoesNotExist()
        composeRule.onNodeWithText("유산소").assertDoesNotExist()
        composeRule.onNodeWithText("유산소 자리는 유산소 운동으로만 바꿀 수 있어요", substring = true).assertExists()
    }

    /** 플랜 S15P31E101-487의 T10. 칩은 시안처럼 줄을 바꿔 쌓으므로 끝의 유산소 칩도 바로 누른다 */
    @Test
    fun cardioChipShown() {
        val selected = mutableListOf<BodyPart?>()
        show(ExerciseSearchUiState(isLoading = false, hasCatalog = true), onBodyPart = { selected += it })
        composeRule.onNodeWithText("유산소").performClick()
        assertEquals(listOf(BodyPart.CARDIO), selected)
    }

    /** 플랜 S15P31E101-645 T11. 복수 선택 줄은 checkbox이고, "N개 추가"가 결과를 돌려준다. 고른 것이 없으면 버튼이 꺼진다 */
    @Test
    fun multiSelectRowsAndAddButton() {
        val toggled = mutableListOf<Long>()
        var added = 0
        var state by mutableStateOf(
            ExerciseSearchUiState(isLoading = false, hasCatalog = true, exercises = exercises, multiSelect = true),
        )
        composeRule.setContent {
            GTheme {
                ExerciseSearchScreen(
                    uiState = state,
                    onBack = {},
                    onKeywordChanged = {},
                    onBodyPartSelected = {},
                    onRefresh = {},
                    onExerciseSelected = { error("복수 선택은 바로 돌려주지 않는다") },
                    onExerciseToggled = { toggled += it },
                    onAddSelected = { added++ },
                )
            }
        }
        composeRule.onNodeWithText("종목 추가").assertExists()
        composeRule.onNodeWithText("추가할 종목을 골라 주세요").assertIsNotEnabled()
        composeRule
            .onNode(hasText("바벨 벤치프레스") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox))
            .assertIsOff()
            .performClick()
        assertEquals(listOf(42L), toggled)

        state = state.copy(selectedIds = listOf(42L))
        composeRule.onNode(hasText("바벨 벤치프레스") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox)).assertIsOn()
        composeRule.onNodeWithText("1개 추가").assertIsEnabled().performClick()
        assertEquals(1, added)
    }

    private fun show(
        state: ExerciseSearchUiState,
        onSelected: (Long) -> Unit = {},
        onBodyPart: (BodyPart?) -> Unit = {},
    ) {
        composeRule.setContent {
            GTheme {
                ExerciseSearchScreen(
                    uiState = state,
                    onBack = {},
                    onKeywordChanged = {},
                    onBodyPartSelected = onBodyPart,
                    onRefresh = {},
                    onExerciseSelected = onSelected,
                )
            }
        }
    }

    private fun setScreen() {
        composeRule.setContent {
            GTheme {
                ExerciseSearchScreen(
                    uiState = ExerciseSearchUiState(hasCatalog = true, isLoading = false, exercises = exercises),
                    onBack = {},
                    onKeywordChanged = {},
                    onBodyPartSelected = {},
                    onRefresh = {},
                    onExerciseSelected = {},
                )
            }
        }
    }

    private val exercises =
        listOf(
            Exercise(
                42,
                "바벨 벤치프레스",
                "Bench Press: Barbell",
                BodyPart.CHEST,
                Equipment.BARBELL,
                RecordType.WEIGHT_REPS,
                WeightType.EXTERNAL,
                startImageUrl = START_IMAGE_URL,
            ),
            Exercise(
                3,
                "머신 숄더 프레스",
                "Seated Shoulder Press Machine",
                BodyPart.SHOULDER,
                Equipment.MACHINE,
                RecordType.WEIGHT_REPS,
                WeightType.EXTERNAL,
            ),
        )

    private companion object {
        const val START_IMAGE_URL = "https://kkugi-storage.s3.ap-northeast-2.amazonaws.com/exercise-images/0042-relaxation.png"
    }
}
