package com.nyamnyam.feature.growth.ui.sample

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.component.KkugiAppBar
import com.nyamnyam.designsystem.component.KkugiAppBarTextAction
import com.nyamnyam.designsystem.component.KkugiChip
import com.nyamnyam.feature.growth.data.model.DayResult
import com.nyamnyam.feature.growth.data.model.GrowthSamples
import com.nyamnyam.feature.growth.data.model.GrowthSummary
import com.nyamnyam.feature.growth.ui.badges.BadgeCollectionScreen
import com.nyamnyam.feature.growth.ui.badges.BadgeCollectionUiState
import com.nyamnyam.feature.growth.ui.badges.toBadges
import com.nyamnyam.feature.growth.ui.growthhome.GrowthHomeScreen
import com.nyamnyam.feature.growth.ui.growthhome.GrowthHomeUiState
import com.nyamnyam.feature.growth.ui.growthhome.GrowthNews
import com.nyamnyam.feature.growth.ui.growthhome.toContent
import com.nyamnyam.feature.growth.ui.streakdetail.StreakDetailScreen
import com.nyamnyam.feature.growth.ui.streakdetail.StreakDetailUiState
import com.nyamnyam.feature.growth.ui.streakdetail.StreakType
import com.nyamnyam.feature.growth.ui.streakdetail.toDetailContent
import java.time.DayOfWeek
import java.time.temporal.TemporalAdjusters

/** 실제 Screen에 샘플 값만 전달한다. 서버·세션·기기 저장값에는 접근하지 않는다(S15P31E101-304). */
@Composable
fun GrowthSampleScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var preset by rememberSaveable { mutableStateOf(SamplePreset.ONGOING) }
    var badgeCount by rememberSaveable { mutableStateOf(-1) }
    var effect by rememberSaveable { mutableStateOf(SampleEffect.NONE) }
    var replay by rememberSaveable { mutableStateOf(0) }
    var page by rememberSaveable { mutableStateOf(SamplePage.HOME) }
    var streakType by rememberSaveable { mutableStateOf(StreakType.DIET) }
    val summary = preset.summary().withBadgeCount(badgeCount)
    val goHome = { page = SamplePage.HOME }
    BackHandler(enabled = page != SamplePage.HOME, onBack = goHome)

    Column(modifier.fillMaxSize()) {
        KkugiAppBar(title = "growth-sample", onBack = if (page == SamplePage.HOME) onBack else goHome) {
            KkugiAppBarTextAction(text = "블럭 시안", onClick = { page = SamplePage.PATH })
            KkugiAppBarTextAction(text = "재생", onClick = { replay++ })
        }
        if (page == SamplePage.HOME) {
            SampleChoices("상태", SamplePreset.entries, preset, { it.label }) {
                preset = it
                badgeCount = -1
                effect = SampleEffect.NONE
                replay++
            }
            SampleChoices("뱃지", (-1..4).toList(), badgeCount, { if (it < 0) "자동" else "${it}개" }) {
                badgeCount = it
                effect = SampleEffect.NONE
                replay++
            }
            SampleChoices("연출", SampleEffect.entries, effect, { it.label }) {
                effect = it
                preset =
                    when (it) {
                        SampleEffect.BROKEN_NEWS -> SamplePreset.BROKEN
                        SampleEffect.CELEBRATE -> SamplePreset.WORKOUT
                        else -> SamplePreset.ONGOING
                    }
                badgeCount = -1
                replay++
            }
        }
        // 선택을 바꾸거나 재생하면 이전 연출의 완료 콜백과 스크롤 상태를 새 샘플에서 분리한다.
        key(preset, badgeCount, effect, replay) {
            var walkFinished by remember { mutableStateOf(false) }
            var celebrationDismissed by remember { mutableStateOf(false) }
            var newsDismissed by remember { mutableStateOf(false) }
            var earnedBadgeIndex by remember { mutableStateOf(0) }
            val loading = preset == SamplePreset.LOADING
            val error = preset == SamplePreset.ERROR || preset == SamplePreset.STALE
            val content = if (loading || preset == SamplePreset.ERROR) null else summary.toContent()
            val earnedBadges =
                content
                    ?.badges
                    .orEmpty()
                    .filter { it.earned }
                    .sortedBy { it.earnedOn }
            val retry: () -> Unit = {
                preset = SamplePreset.ONGOING
                effect = SampleEffect.NONE
                replay++
            }
            when (page) {
                SamplePage.PATH -> GrowthPathPreview()
                SamplePage.HOME ->
                    GrowthHomeScreen(
                        uiState =
                            GrowthHomeUiState(
                                isLoading = loading,
                                content = content,
                                hasError = error,
                                walkFrom =
                                    if (effect == SampleEffect.WALK && !walkFinished) {
                                        content
                                            ?.path
                                            ?.lastIndex
                                            ?.minus(1)
                                            ?.takeIf { it >= 0 }
                                    } else {
                                        null
                                    },
                                celebrating = effect == SampleEffect.CELEBRATE && !celebrationDismissed,
                                news = if (newsDismissed) null else effect.news(),
                                earnedBadge = if (effect == SampleEffect.BADGE) earnedBadges.getOrNull(earnedBadgeIndex) else null,
                            ),
                        onRefresh = retry,
                        onOpenDietStreak = {
                            streakType = StreakType.DIET
                            page = SamplePage.DETAIL
                        },
                        onOpenWorkoutStreak = {
                            streakType = StreakType.WORKOUT
                            page = SamplePage.DETAIL
                        },
                        onOpenBadges = {
                            earnedBadgeIndex = earnedBadges.size
                            page = SamplePage.BADGES
                        },
                        onWalkFinished = { walkFinished = true },
                        onCelebrationDismissed = { celebrationDismissed = true },
                        onNewsDismissed = { newsDismissed = true },
                        onEarnedBadgeDismissed = { earnedBadgeIndex++ },
                    )
                SamplePage.BADGES ->
                    BadgeCollectionScreen(
                        uiState = BadgeCollectionUiState(isLoading = false, badges = summary.toBadges()),
                        onBack = goHome,
                        onRefresh = {},
                    )
                SamplePage.DETAIL ->
                    StreakDetailScreen(
                        uiState = StreakDetailUiState(isLoading = false, content = summary.toDetailContent()),
                        selectedType = streakType,
                        onSelect = { streakType = it },
                        onBack = goHome,
                        onRefresh = {},
                    )
            }
        }
    }
}

@Composable
private fun <T> SampleChoices(
    title: String,
    choices: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title)
        choices.forEach { choice ->
            KkugiChip(text = label(choice), selected = selected == choice, onClick = { onSelect(choice) }, role = Role.RadioButton)
        }
    }
}

private enum class SamplePage { HOME, DETAIL, BADGES, PATH }

private enum class SamplePreset(
    val label: String,
) {
    ONGOING("진행 중"),
    STARTED("시작 직후"),
    BROKEN("스트릭 끊김"),
    LONG("긴 기록"),
    WORKOUT("운동 달성"),
    LOADING("로딩"),
    ERROR("오류"),
    STALE("이전 값 유지"),
    ;

    fun summary(): GrowthSummary =
        when (this) {
            STARTED -> GrowthSamples.justStarted
            BROKEN ->
                GrowthSamples.afterMiss.let {
                    it.copy(
                        dietStreak =
                            it.dietStreak.copy(
                                days = 0,
                                thisWeek =
                                    it.dietStreak.thisWeek + (it.today.minusDays(1) to DayResult.MISSED),
                            ),
                    )
                }
            LONG ->
                GrowthSamples.ongoing.let {
                    val today = it.today.plusDays(110)
                    val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                    it.copy(
                        today = today,
                        dietStreak =
                            it.dietStreak.copy(
                                days = 100,
                                longestDays = 100,
                                thisWeek =
                                    generateSequence(monday) { day -> day.plusDays(1) }
                                        .takeWhile { day ->
                                            day < today
                                        }.associateWith { DayResult.ACHIEVED },
                            ),
                        workoutStreak = it.workoutStreak.copy(lastJudgedWeekStart = monday.minusWeeks(1)),
                    )
                }
            WORKOUT -> GrowthSamples.workoutAchievedThisWeek
            else -> GrowthSamples.ongoing
        }
}

private enum class SampleEffect(
    val label: String,
) {
    NONE("없음"),
    BADGE("뱃지 획득"),
    BROKEN_NEWS("끊김 소식"),
    RECORD_NEWS("새 기록 소식"),
    WALK("걷기"),
    CELEBRATE("운동 축하"),
    ;

    fun news(): GrowthNews? =
        when (this) {
            BROKEN_NEWS -> GrowthNews.DietStreakBroken(previousDays = 5)
            RECORD_NEWS -> GrowthNews.DietNewRecord
            else -> null
        }
}

/**
 * 뱃지 수는 서버가 준 뱃지의 받은 날짜로 만든다. 앞에서부터 [count]개를 받은 것으로 두고 나머지는 잠근다.
 * 받았는지를 서버가 정하므로(S15P31E101-300 설계 결정 2) 최고 기록을 조작하던 옛 방식을 쓰지 않는다.
 */
private fun GrowthSummary.withBadgeCount(count: Int): GrowthSummary {
    if (count < 0) return this
    return copy(
        badges =
            badges.mapIndexed { index, badge ->
                badge.copy(earnedOn = if (index < count) today.minusDays((count - index).toLong()) else null)
            },
    )
}
