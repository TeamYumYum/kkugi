package com.nyamnyam.feature.workout.ui.exercisesearch

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.intercept.Interceptor
import coil3.request.ErrorResult
import com.nyamnyam.designsystem.theme.KkugiTheme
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
 * 플랜 S15P31E101-265의 T2·T3. 무상태 [ExerciseSearchScreen]을 Robolectric으로 그려 운동마다 썸네일 자리가 있는지, 시작 자세 URL로 그림을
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
        // KkugiListItem이 행의 의미를 하나로 합치므로 썸네일은 합치기 전 트리에서 찾는다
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

    private fun setScreen() {
        composeRule.setContent {
            KkugiTheme {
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
