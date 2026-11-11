package com.nyamnyam.feature.growth.ui.badges

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnySibling
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.growth.data.model.GrowthBadge
import com.nyamnyam.feature.growth.data.model.GrowthSamples
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class GBadgeCollectionScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun showsCollectionTitleAndHint() {
        composeRule.setContent {
            GTheme { GBadgeCollectionScreen(BadgeCollectionUiState(false, GrowthSamples.ongoing.toBadges()), {}, {}) }
        }
        // 앱바 제목에는 heading을 두지 않는다. GAppBar에 걸면 뒤로가기 버튼이 한 노드로 합쳐진다
        composeRule.onNodeWithText(BadgeTexts.COLLECTION_TITLE).assertIsDisplayed()
        composeRule
            .onNodeWithText("뱃지는 이렇게 받아요")
            .performScrollTo()
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Heading, Unit))
        composeRule.onNodeWithText(BadgeTexts.COLLECTION_HINT).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun staleValueTellsHowToRetry() {
        var refreshed = 0
        composeRule.setContent {
            GTheme {
                GBadgeCollectionScreen(BadgeCollectionUiState(false, GrowthSamples.ongoing.toBadges(), true), {}, { refreshed++ })
            }
        }
        composeRule
            .onNodeWithText(
                "최신 기록을 불러오지 못해 이전 값을 보여 드려요. 새로고침으로 다시 확인해 주세요.",
            ).performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("다시 시도").performScrollTo().performClick()
        assertEquals(1, refreshed)
    }

    @Test
    fun serverBadgesAndRetry() {
        val badges = GrowthSamples.ongoing.toBadges()
        var refreshed = 0
        composeRule.setContent {
            GTheme {
                GBadgeCollectionScreen(BadgeCollectionUiState(false, badges, true), {}, { refreshed++ })
            }
        }
        badges.forEach { composeRule.onAllNodesWithContentDescription(BadgeTexts.description(it, withDate = true)).assertCountEquals(1) }
        composeRule.onNodeWithText("다시 시도").performScrollTo().performClick()
        assertEquals(1, refreshed)
    }

    // T1~T3(S15P31E101-469). 메달을 고르는 판단을 값으로 확인한다. 색과 아이콘은 이 값으로만 갈린다
    @Test
    fun medalKindSplitsByCategoryAndEarned() {
        val earnedDiet = badgeOf(category = "DIET", earned = true)
        val earnedWorkout = badgeOf(category = "WORKOUT", earned = true)
        val earnedRecord = badgeOf(category = "FIRST_RECORD", earned = true)

        assertEquals(BadgeMedalKind.DIET, medalKindOf(earnedDiet))
        assertEquals(BadgeMedalKind.WORKOUT, medalKindOf(earnedWorkout))
        assertEquals(BadgeMedalKind.RECORD, medalKindOf(earnedRecord))
        // 받지 못했으면 묶음과 상관없이 잠긴 메달이다
        assertEquals(BadgeMedalKind.LOCKED, medalKindOf(earnedDiet.copy(earnedOn = null)))
        assertEquals(BadgeMedalKind.LOCKED, medalKindOf(earnedWorkout.copy(earnedOn = null)))
    }

    // T4(S15P31E101-469, 리뷰 F2). 묶음마다 받은 개수를 따로 세고, 제목과 같은 줄에 둔다
    @Test
    fun showsEarnedCountNextToSectionTitle() {
        // 식단은 둘 중 하나, 운동은 셋 중 둘을 받아 묶음별 계산이 섞이면 드러나게 한다
        val badges =
            listOf(
                badgeOf("DIET", earned = true),
                badgeOf("DIET", earned = false),
                badgeOf("WORKOUT", earned = true),
                badgeOf("WORKOUT", earned = true),
                badgeOf("WORKOUT", earned = false),
            )
        composeRule.setContent {
            GTheme { GBadgeCollectionScreen(BadgeCollectionUiState(false, badges), {}, {}) }
        }

        composeRule.onNodeWithText("식단 스트릭").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("1 / 2").assertIsDisplayed()
        composeRule.onNodeWithText("운동 스트릭").assertIsDisplayed()
        composeRule.onNodeWithText("2 / 3").assertIsDisplayed()

        // 제목과 개수가 같은 줄에 있다. 개수를 아래 줄로 내리면 세로 위치가 어긋나 이 단언이 깨진다
        val title = composeRule.onNodeWithText("식단 스트릭").getBoundsInRoot()
        val count = composeRule.onNodeWithText("1 / 2").getBoundsInRoot()
        assertTrue(
            "제목과 개수가 같은 줄이어야 한다. title=${title.top} count=${count.top}",
            kotlin.math.abs((title.top - count.top).value) < (title.bottom - title.top).value,
        )
    }

    @Test
    fun emptyAndFailureStates() {
        var state by mutableStateOf(BadgeCollectionUiState(isLoading = false, badges = emptyList()))
        var refreshed = 0
        composeRule.setContent {
            GTheme { GBadgeCollectionScreen(state, {}, { refreshed++ }) }
        }
        composeRule.onNodeWithText(BadgeTexts.COLLECTION_EMPTY).assertIsDisplayed()
        composeRule.runOnIdle { state = BadgeCollectionUiState(isLoading = false, hasError = true) }
        composeRule.onNodeWithText("뱃지를 불러오지 못했어요.").assertIsDisplayed()
        composeRule.onNodeWithText("다시 시도").performClick()
        assertEquals(1, refreshed)
    }

    @Test
    fun `PR_뱃지가_운동_스트릭_칸에_섞이지_않는다`() {
        showBadges(streaks + prs)
        val counts = composeRule.onAllNodesWithText("0 / 4").assertCountEquals(2)
        val title = composeRule.onNodeWithText("운동 스트릭").getBoundsInRoot()
        val count = counts[0].getBoundsInRoot()
        assertTrue(kotlin.math.abs((title.top - count.top).value) < (title.bottom - title.top).value)
        prs.forEach { composeRule.onNodeWithContentDescription(BadgeTexts.description(it, true)).assertExists() }
    }

    @Test
    fun `PR_뱃지를_개인_최고_기록_칸에_보여_준다`() {
        showBadges(prs)
        composeRule.onNodeWithText("개인 최고 기록").assertIsDisplayed()
        composeRule.onNode(hasText("0 / 4") and hasAnySibling(hasText("개인 최고 기록"))).assertIsDisplayed()
        prs.forEach { composeRule.onNodeWithContentDescription(BadgeTexts.description(it, true)).assertExists() }
    }

    @Test
    fun `PR_뱃지가_없으면_그_칸을_그리지_않는다`() {
        showBadges(streaks)
        composeRule.onNodeWithText("개인 최고 기록").assertDoesNotExist()
    }

    @Test
    fun `받은_PR_뱃지는_받은_날짜를_보여_준다`() {
        showBadges(listOf(prs.first().copy(earnedOn = LocalDate.of(2026, 11, 10))))
        composeRule.onNodeWithContentDescription("첫 PR 뱃지, 11월 10일에 받았어요").assertIsDisplayed()
        composeRule.onNodeWithText("11월 10일", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `잠긴_PR_뱃지는_아직이에요로_보인다`() {
        showBadges(prs)
        prs.forEach { composeRule.onNodeWithContentDescription("${it.name} 뱃지, 아직이에요").assertExists() }
        composeRule.onAllNodesWithContentDescription("뱃지, 아직이에요", substring = true).assertCountEquals(4)
    }

    @Test
    fun `첫_기록_뱃지가_스트릭_칸에_섞이지_않는다`() {
        val first = GrowthBadge("FIRST", "첫 운동", "조건", "WORKOUT", "FIRST_RECORD", 1, LocalDate.of(2026, 11, 10))
        showBadges(listOf(first).toItems(0, 0) + streaks + listOf(prs.first().copy(earnedOn = first.earnedOn)))
        composeRule.onNodeWithText("첫 기록").assertIsDisplayed()
        composeRule.onNode(hasText("0 / 4") and hasAnySibling(hasText("운동 스트릭"))).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("첫 운동 뱃지, 11월 10일에 받았어요").assertExists()
        composeRule.onNodeWithText("뱃지 2개 받았어요").assertIsDisplayed()
    }

    private val streaks =
        listOf(1, 4, 12, 26)
            .map {
                GrowthBadge("W$it", "운동 ${it}주", "조건", "WORKOUT", "STREAK_WEEKS", it, null)
            }.toItems(0, 0)

    private val prs =
        listOf(1, 5, 20, 50)
            .map {
                GrowthBadge("PR$it", if (it == 1) "첫 PR" else "PR ${it}회", "조건", "WORKOUT", "PR_COUNT", it, null)
            }.toItems(0, 0)

    private fun showBadges(badges: List<BadgeItem>) {
        composeRule.setContent {
            GTheme { GBadgeCollectionScreen(BadgeCollectionUiState(false, badges), {}, {}) }
        }
    }

    private var serial = 0

    // 받은 날짜가 화면에 보이는 것은 단위 테스트로 못 잡는다. BadgeCell이 clearAndSetSemantics로
    // 안쪽 글자의 의미 정보를 지우기 때문이다. 그래서 화면 확인으로 본다(플랜 3장 대체 검증)
    private fun badgeOf(
        category: String,
        earned: Boolean,
    ) = BadgeItem(
        code = "${category}_${serial++}",
        name = "표본 $serial",
        earnedOn = if (earned) LocalDate.of(2026, 10, 21) else null,
        remaining = null,
        top = false,
        category = category,
        conditionKind =
            when (category) {
                "DIET" -> "STREAK_DAYS"
                "WORKOUT" -> "STREAK_WEEKS"
                else -> "FIRST_RECORD"
            },
    )
}
