package com.nyamnyam.feature.coaching.ui.weeklyreport

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GEmptyState
import com.nyamnyam.designsystem.g.GErrorState
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GIconButton
import com.nyamnyam.designsystem.g.GLoadingState
import com.nyamnyam.designsystem.g.GProgressBar
import com.nyamnyam.designsystem.g.GProgressRing
import com.nyamnyam.designsystem.g.GSpeechBubble
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.coaching.data.model.DietLevel
import com.nyamnyam.feature.coaching.data.model.Nutrient
import com.nyamnyam.feature.coaching.data.model.WeeklyReportDiet
import com.nyamnyam.feature.coaching.data.model.WeeklyReportNutrients
import com.nyamnyam.feature.coaching.data.model.WeeklyReportWeight
import com.nyamnyam.feature.coaching.data.model.WeeklyReportWorkout
import com.nyamnyam.feature.coaching.data.model.WorkoutLevel
import java.math.BigDecimal

/** 영양소 막대가 보여 주는 최대 달성률. 100% 선이 막대의 이 비율 위치에 온다 */
private const val NUTRIENT_BAR_MAX = 120f
private val RING_SIZE = 64.dp
private val NAME_WIDTH = 56.dp
private val RATE_WIDTH = 52.dp
private val GOAL_LINE_WIDTH = 2.dp
private val GOAL_LINE_HEIGHT = 14.dp
private const val SOFT_ALPHA = 0.16f
private const val GOAL_LINE_ALPHA = 0.35f

/**
 * 주간 리포트 화면(REQ-COACH-09, 플랜 S15P31E101-461 D6, 2026-11-03 화면 결정). 상태와 콜백만 받는 무상태 화면이다.
 * 기간 제목 아래에 꾸기 말풍선 코멘트를 먼저 두고, 식단·영양소 카드와 운동·체중 두 칸을 둔다. 값이 없는 칸은 "기록 없음"을 보인다.
 * 숫자는 서버 값이고 폰은 다시 계산하지 않는다. 영양소 달성률만 정수로 반올림해 보인다.
 */
@Composable
fun GWeeklyReportScreen(
    uiState: WeeklyReportUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    navigation: WeekNavigation? = null,
    onPrevious: () -> Unit = {},
    onNext: () -> Unit = {},
) {
    Column(
        modifier
            .fillMaxSize()
            .background(GTheme.colors.background)
            .verticalScroll(rememberScrollState()),
    ) {
        GAppBar(WeeklyReportTexts.TITLE, onBack = onBack)
        navigation?.takeIf { it.previous != null || it.next != null }?.let { WeekSelector(it, onPrevious, onNext) }
        when (uiState) {
            WeeklyReportUiState.Loading -> GLoadingState(message = WeeklyReportTexts.LOADING)
            WeeklyReportUiState.Empty -> GEmptyState(WeeklyReportTexts.EMPTY, message = WeeklyReportTexts.EMPTY_HINT)
            WeeklyReportUiState.Error ->
                GErrorState(onRetry = onRetry, title = WeeklyReportTexts.ERROR, message = WeeklyReportTexts.ERROR_HINT)
            is WeeklyReportUiState.Loaded -> ReportBody(uiState.report)
        }
    }
}

@Composable
private fun ReportBody(report: WeeklyReportContent) {
    Column(
        Modifier.padding(start = GTheme.spacing.gutter, end = GTheme.spacing.gutter, bottom = GTheme.spacing.bottomSpace),
        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
    ) {
        Column {
            GText(WeeklyReportTexts.period(report.periodStartDate, report.periodEndDate), style = GTheme.typography.title)
            GText(
                WeeklyReportTexts.periodCaption(report.periodStartDate, report.periodEndDate, report.weekStartDate),
                color = GTheme.colors.muted,
            )
        }
        GSpeechBubble(report.comment, Modifier.fillMaxWidth())
        DietCard(report.diet)
        NutrientCard(report.nutrients)
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.gap)) {
            WorkoutCard(report.workout, Modifier.weight(1f).fillMaxHeight())
            WeightCard(report.weight, report.weightOnTrack, Modifier.weight(1f).fillMaxHeight())
        }
    }
}

@Composable
private fun DietCard(section: ReportSection<WeeklyReportDiet>) {
    GCard(Modifier.fillMaxWidth()) {
        val diet = (section as? ReportSection.Shown)?.value
        CardHeader(WeeklyReportTexts.DIET) { diet?.level?.let { DietTag(it) } }
        if (diet == null) {
            NoRecord()
        } else {
            GText(WeeklyReportTexts.dietAchieved(diet), style = GTheme.typography.number)
            GProgressBar(diet.achievedDays.toFloat() / diet.periodDays, Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                GText(WeeklyReportTexts.dietIntake(diet), style = GTheme.typography.caption, color = GTheme.colors.muted)
                GText(WeeklyReportTexts.dietTarget(diet), style = GTheme.typography.caption, color = GTheme.colors.muted)
            }
        }
    }
}

@Composable
private fun DietTag(level: DietLevel) {
    val text = WeeklyReportTexts.dietTag(level) ?: return
    val tone =
        when (level) {
            DietLevel.GOOD -> GTheme.colors.success
            DietLevel.FAIR -> GTheme.colors.primary
            else -> GTheme.colors.pink
        }
    StatusTag(text, tone)
}

@Composable
private fun NutrientCard(section: ReportSection<WeeklyReportNutrients>) {
    GCard(Modifier.fillMaxWidth()) {
        val nutrients = (section as? ReportSection.Shown)?.value
        CardHeader(WeeklyReportTexts.NUTRIENTS) {
            nutrients?.weakest?.let { StatusTag(WeeklyReportTexts.weakestTag(it), GTheme.colors.pink) }
        }
        if (nutrients == null) {
            NoRecord()
        } else {
            NutrientRow(Nutrient.CARB, nutrients.carbRate, GTheme.colors.carb)
            NutrientRow(Nutrient.PROTEIN, nutrients.proteinRate, GTheme.colors.protein)
            NutrientRow(Nutrient.FAT, nutrients.fatRate, GTheme.colors.fat)
            GText(WeeklyReportTexts.NUTRIENT_GOAL_HINT, style = GTheme.typography.caption, color = GTheme.colors.muted)
        }
    }
}

/**
 * 영양소 한 줄. 막대는 [NUTRIENT_BAR_MAX]%까지 그리고 100% 자리에 세로선을 둔다.
 * 이름과 값은 본문 색이다. 분홍 글자는 흰 바탕에서 대비가 약해서, 가장 부족한 영양소는 머리의 칩으로만 알린다(2026-11-03 사용자 결정)
 */
@Composable
private fun NutrientRow(
    nutrient: Nutrient,
    rate: BigDecimal?,
    color: Color,
) {
    // 큰 글꼴에서도 이름과 값이 줄바꿈되지 않게 칸 폭을 글꼴 배율만큼 늘린다(리뷰 X6). 세 줄의 막대 시작과 100% 선은 같은 자리에 온다
    val fontScale = LocalDensity.current.fontScale
    // 화면 읽기는 줄을 "탄수화물 96%"처럼 한 번에 읽고, 120% 상한 기준인 막대 진행률은 읽지 않는다(리뷰 X1)
    Row(
        Modifier.semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
    ) {
        GText(WeeklyReportTexts.name(nutrient), Modifier.width(NAME_WIDTH * fontScale), style = GTheme.typography.label)
        Box(Modifier.weight(1f).clearAndSetSemantics {}, contentAlignment = Alignment.CenterStart) {
            GProgressBar((rate?.toFloat() ?: 0f) / NUTRIENT_BAR_MAX, color = color, track = GTheme.colors.neutral)
            Row(Modifier.fillMaxWidth()) {
                Spacer(Modifier.fillMaxWidth(100f / NUTRIENT_BAR_MAX))
                Box(
                    Modifier
                        .width(GOAL_LINE_WIDTH)
                        .height(GOAL_LINE_HEIGHT)
                        .background(GTheme.colors.ink.copy(alpha = GOAL_LINE_ALPHA)),
                )
            }
        }
        GText(WeeklyReportTexts.rate(rate), Modifier.width(RATE_WIDTH * fontScale), style = GTheme.typography.label)
    }
}

@Composable
private fun WorkoutCard(
    section: ReportSection<WeeklyReportWorkout>,
    modifier: Modifier,
) {
    GCard(modifier) {
        GText(WeeklyReportTexts.WORKOUT, style = GTheme.typography.label, color = GTheme.colors.muted)
        val workout = (section as? ReportSection.Shown)?.value
        if (workout == null) {
            NoRecord()
            GText(WeeklyReportTexts.WORKOUT_NO_GOAL, style = GTheme.typography.caption, color = GTheme.colors.muted)
        } else {
            // 고리와 칩은 칸 가운데에 둔다. 옆 체중 칸과 균형을 맞추기 위해서다(2026-11-03 사용자 결정)
            Box(Modifier.size(RING_SIZE).align(Alignment.CenterHorizontally), contentAlignment = Alignment.Center) {
                val target = workout.targetCount ?: 0
                val progress = if (target > 0) (workout.countedCount ?: 0).toFloat() / target else 0f
                GProgressRing(progress, Modifier.size(RING_SIZE), color = GTheme.colors.pink, track = GTheme.colors.neutral)
                GText(WeeklyReportTexts.workoutCount(workout), style = GTheme.typography.label)
            }
            WeeklyReportTexts.workoutTag(workout.level)?.let {
                StatusTag(
                    it,
                    if (workout.level == WorkoutLevel.ACHIEVED) GTheme.colors.success else GTheme.colors.disabled,
                    Modifier.align(Alignment.CenterHorizontally),
                )
            }
        }
    }
}

@Composable
private fun WeightCard(
    section: ReportSection<WeeklyReportWeight>,
    onTrack: Boolean,
    modifier: Modifier,
) {
    GCard(modifier) {
        GText(WeeklyReportTexts.WEIGHT, style = GTheme.typography.label, color = GTheme.colors.muted)
        val weight = (section as? ReportSection.Shown)?.value
        if (weight == null) {
            NoRecord()
        } else {
            Row(verticalAlignment = Alignment.Bottom) {
                // 큰 글꼴에서 숫자가 칸을 다 차지해도 "kg"이 눌리지 않게 숫자가 남는 폭만 쓴다(리뷰 X6)
                GText(WeeklyReportTexts.weightValue(weight), Modifier.weight(1f, fill = false), style = GTheme.typography.number)
                GText("kg", Modifier.padding(start = GTheme.spacing.tiny, bottom = GTheme.spacing.tiny), color = GTheme.colors.muted)
            }
            GText(WeeklyReportTexts.weightCaption(weight), style = GTheme.typography.caption, color = GTheme.colors.muted)
            WeeklyReportTexts.weightTag(weight)?.let {
                StatusTag(
                    it,
                    if (onTrack) GTheme.colors.success else GTheme.colors.disabled,
                    if (onTrack) Modifier.semantics { stateDescription = WeeklyReportTexts.WEIGHT_ON_TRACK } else Modifier,
                )
            }
        }
    }
}

@Composable
private fun ColumnScope.CardHeader(
    title: String,
    tag: @Composable () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        GText(title, Modifier.weight(1f), style = GTheme.typography.label, color = GTheme.colors.muted)
        tag()
    }
}

@Composable
private fun NoRecord() {
    GText(WeeklyReportTexts.NO_RECORD, color = GTheme.colors.muted)
}

/**
 * 누를 수 없는 상태 표시 칩. `GChip`은 선택용이라 따로 둔다. 글자는 본문 색으로 두고 배경만 [tone]을 옅게 깔아 대비를 지킨다.
 */
@Composable
private fun StatusTag(
    text: String,
    tone: Color,
    modifier: Modifier = Modifier,
) {
    GText(
        text,
        modifier
            .background(tone.copy(alpha = SOFT_ALPHA), RoundedCornerShape(GTheme.radius.chip))
            .padding(horizontal = GTheme.spacing.small, vertical = GTheme.spacing.tiny),
        style = GTheme.typography.label,
    )
}

/**
 * 최근 4주 이전·다음 화살표(플랜 S15P31E101-525 D3). 상태와 관계없이 앱바 아래에 둔다. 리포트가 없거나 불러오지 못한 주에서도 옮겨 갈 수 있게 하기 위해서다.
 * 이웃한 주가 없으면 화살표를 흐리게 그리고 누를 수 없게 한다.
 */
@Composable
private fun WeekSelector(
    navigation: WeekNavigation,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = GTheme.spacing.small),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        WeekArrow("back", WeeklyReportTexts.PREVIOUS_WEEK, enabled = navigation.previous != null, onClick = onPrevious)
        GText(WeeklyReportTexts.weekLabel(navigation.week), style = GTheme.typography.label, color = GTheme.colors.muted)
        WeekArrow("chev", WeeklyReportTexts.NEXT_WEEK, enabled = navigation.next != null, onClick = onNext)
    }
}

@Composable
private fun WeekArrow(
    icon: String,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    if (enabled) {
        GIconButton(icon, description, onClick)
    } else {
        Box(
            Modifier.size(GTheme.spacing.touchTarget).semantics {
                contentDescription = description
                disabled()
            },
            contentAlignment = Alignment.Center,
        ) {
            GIcon(icon, null, tint = GTheme.colors.disabled)
        }
    }
}
