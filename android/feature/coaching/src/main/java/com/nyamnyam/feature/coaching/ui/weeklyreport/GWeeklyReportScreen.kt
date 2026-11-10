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
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GEmptyState
import com.nyamnyam.designsystem.g.GErrorState
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GIconButton
import com.nyamnyam.designsystem.g.GLoadingState
import com.nyamnyam.designsystem.g.GProgressBar
import com.nyamnyam.designsystem.g.GProgressRing
import com.nyamnyam.designsystem.g.GSectionHeading
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.coaching.data.model.DietLevel
import com.nyamnyam.feature.coaching.data.model.Nutrient
import com.nyamnyam.feature.coaching.data.model.WeeklyReportDiet
import com.nyamnyam.feature.coaching.data.model.WeeklyReportNutrients
import com.nyamnyam.feature.coaching.data.model.WeeklyReportWeight
import com.nyamnyam.feature.coaching.data.model.WeeklyReportWorkout
import com.nyamnyam.feature.coaching.data.model.WorkoutLevel
import com.nyamnyam.feature.coaching.ui.common.CoachingDivider
import com.nyamnyam.feature.coaching.ui.common.CoachingHint
import com.nyamnyam.feature.coaching.ui.common.CoachingLinkRow
import com.nyamnyam.feature.coaching.ui.common.CoachingTag
import com.nyamnyam.feature.coaching.ui.common.wordWrap
import java.math.BigDecimal

/** 영양소 막대가 보여 주는 최대 달성률. 100% 선이 막대의 이 비율 위치에 온다 */
private const val NUTRIENT_BAR_MAX = 120f
private val RING_SIZE = 64.dp
private val NAME_WIDTH = 56.dp
private val RATE_WIDTH = 52.dp
private val GOAL_LINE_WIDTH = 2.dp
private val GOAL_LINE_HEIGHT = 14.dp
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
    onOpenTargetCalorie: (() -> Unit)? = null,
    onOpenWeightRecords: (() -> Unit)? = null,
) {
    Column(
        modifier
            .fillMaxSize()
            .background(GTheme.colors.background)
            .verticalScroll(rememberScrollState()),
    ) {
        GAppBar(WeeklyReportTexts.TITLE, onBack = onBack)
        val report = (uiState as? WeeklyReportUiState.Loaded)?.report
        val nav = navigation?.takeIf { it.previous != null || it.next != null }
        // 주차 화살표 사이에 기간 제목을 둔다. 같은 주를 두 번 쓰지 않기 위해서다(S15P31E101-604 D5)
        if (nav != null) {
            WeekSelector(nav, report, onPrevious, onNext)
        } else if (report != null) {
            PeriodTitle(report, Modifier.padding(horizontal = GTheme.spacing.gutter))
        }
        when (uiState) {
            WeeklyReportUiState.Loading -> GLoadingState(message = WeeklyReportTexts.LOADING)
            WeeklyReportUiState.Empty -> GEmptyState(WeeklyReportTexts.EMPTY, message = WeeklyReportTexts.EMPTY_HINT)
            WeeklyReportUiState.Error ->
                GErrorState(onRetry = onRetry, title = WeeklyReportTexts.ERROR, message = WeeklyReportTexts.ERROR_HINT)
            is WeeklyReportUiState.Loaded -> ReportBody(uiState.report, onOpenTargetCalorie, onOpenWeightRecords)
        }
    }
}

@Composable
private fun PeriodTitle(
    report: WeeklyReportContent,
    modifier: Modifier = Modifier,
    centered: Boolean = false,
) {
    Column(modifier, horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start) {
        GText(WeeklyReportTexts.period(report.periodStartDate, report.periodEndDate), style = GTheme.typography.section)
        // 한 주를 다 채운 리포트에서 "7일"은 새 정보가 없다. 온보딩한 주처럼 짧은 주에만 일수와 "첫 주"를 보인다
        if (report.periodStartDate != report.weekStartDate) {
            GText(
                WeeklyReportTexts.periodCaption(report.periodStartDate, report.periodEndDate, report.weekStartDate),
                color = GTheme.colors.muted,
            )
        }
    }
}

/**
 * 꾸기 코멘트 말풍선. 공용 `GSpeechBubble`과 모양이 같다. 다만 리포트에서 가장 먼저 읽는 문장이라 15sp로 키우고 어절 단위로 줄바꿈한다.
 * 공용 부품은 글자 단위로 끊겨 "모자랐\n으니"처럼 보였다(S15P31E101-604).
 */
@Composable
private fun CoachComment(
    text: String,
    modifier: Modifier = Modifier,
) {
    Row(modifier, verticalAlignment = Alignment.Top) {
        GCharacter("f-smile", Modifier.size(GTheme.spacing.characterSmall), contentDescription = null)
        Spacer(Modifier.width(GTheme.spacing.small))
        Column(
            Modifier
                .weight(1f)
                .background(GTheme.colors.surface, RoundedCornerShape(GTheme.radius.card))
                .padding(GTheme.spacing.cardPadding),
            verticalArrangement = Arrangement.spacedBy(GTheme.spacing.tiny),
        ) {
            GText(WeeklyReportTexts.COACH_NAME, style = GTheme.typography.label, color = GTheme.colors.primaryInk)
            GText(text, style = GTheme.typography.input.wordWrap())
        }
    }
}

@Composable
private fun ReportBody(
    report: WeeklyReportContent,
    onOpenTargetCalorie: (() -> Unit)?,
    onOpenWeightRecords: (() -> Unit)?,
) {
    Column(
        Modifier.padding(
            start = GTheme.spacing.gutter,
            top = GTheme.spacing.gap,
            end = GTheme.spacing.gutter,
            bottom = GTheme.spacing.bottomSpace,
        ),
        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
    ) {
        CoachComment(report.comment, Modifier.fillMaxWidth())
        DietCard(report.diet)
        NutrientCard(report.nutrients)
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.gap)) {
            WorkoutCard(report.workout, Modifier.weight(1f).fillMaxHeight())
            WeightCard(report.weight, report.weightOnTrack, Modifier.weight(1f).fillMaxHeight())
        }
        NextSteps(onOpenTargetCalorie, onOpenWeightRecords)
    }
}

/** 리포트를 읽은 뒤 할 일(S15P31E101-604 D6). 콜백이 하나도 없으면 그리지 않는다 */
@Composable
private fun NextSteps(
    onOpenTargetCalorie: (() -> Unit)?,
    onOpenWeightRecords: (() -> Unit)?,
) {
    if (onOpenTargetCalorie == null && onOpenWeightRecords == null) return
    GSectionHeading(WeeklyReportTexts.NEXT_STEPS, Modifier.padding(top = GTheme.spacing.small))
    GCard(Modifier.fillMaxWidth()) {
        if (onOpenTargetCalorie != null) {
            CoachingLinkRow("flame", WeeklyReportTexts.OPEN_TARGET, onOpenTargetCalorie, description = WeeklyReportTexts.OPEN_TARGET_HINT)
        }
        if (onOpenTargetCalorie != null && onOpenWeightRecords != null) CoachingDivider()
        if (onOpenWeightRecords != null) {
            CoachingLinkRow("scale", WeeklyReportTexts.OPEN_WEIGHT, onOpenWeightRecords, description = WeeklyReportTexts.OPEN_WEIGHT_HINT)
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
                GText(WeeklyReportTexts.dietIntake(diet), color = GTheme.colors.muted)
                GText(WeeklyReportTexts.dietTarget(diet), color = GTheme.colors.muted)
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
    CoachingTag(text, tone)
}

@Composable
private fun NutrientCard(section: ReportSection<WeeklyReportNutrients>) {
    GCard(Modifier.fillMaxWidth()) {
        val nutrients = (section as? ReportSection.Shown)?.value
        CardHeader(WeeklyReportTexts.NUTRIENTS) {
            nutrients?.weakest?.let { CoachingTag(WeeklyReportTexts.weakestTag(it), GTheme.colors.pink) }
        }
        if (nutrients == null) {
            NoRecord()
        } else {
            NutrientRow(Nutrient.CARB, nutrients.carbRate, GTheme.colors.carb)
            NutrientRow(Nutrient.PROTEIN, nutrients.proteinRate, GTheme.colors.protein)
            NutrientRow(Nutrient.FAT, nutrients.fatRate, GTheme.colors.fat)
            CoachingHint(WeeklyReportTexts.NUTRIENT_GOAL_HINT)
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
        GText(WeeklyReportTexts.WORKOUT, style = GTheme.typography.button)
        val workout = (section as? ReportSection.Shown)?.value
        if (workout == null) {
            NoRecord()
            CoachingHint(WeeklyReportTexts.WORKOUT_NO_GOAL)
        } else {
            // 고리와 칩은 칸 가운데에 둔다. 옆 체중 칸과 균형을 맞추기 위해서다(2026-11-03 사용자 결정)
            Box(Modifier.size(RING_SIZE).align(Alignment.CenterHorizontally), contentAlignment = Alignment.Center) {
                val target = workout.targetCount ?: 0
                val progress = if (target > 0) (workout.countedCount ?: 0).toFloat() / target else 0f
                GProgressRing(progress, Modifier.size(RING_SIZE), color = GTheme.colors.pink, track = GTheme.colors.neutral)
                GText(WeeklyReportTexts.workoutCount(workout), style = GTheme.typography.label)
            }
            WeeklyReportTexts.workoutTag(workout.level)?.let {
                CoachingTag(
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
        GText(WeeklyReportTexts.WEIGHT, style = GTheme.typography.button)
        val weight = (section as? ReportSection.Shown)?.value
        if (weight == null) {
            NoRecord()
        } else {
            Row(verticalAlignment = Alignment.Bottom) {
                // 큰 글꼴에서 숫자가 칸을 다 차지해도 "kg"이 눌리지 않게 숫자가 남는 폭만 쓴다(리뷰 X6)
                GText(WeeklyReportTexts.weightValue(weight), Modifier.weight(1f, fill = false), style = GTheme.typography.number)
                GText("kg", Modifier.padding(start = GTheme.spacing.tiny, bottom = GTheme.spacing.tiny), color = GTheme.colors.muted)
            }
            GText(WeeklyReportTexts.weightCaption(weight), color = GTheme.colors.muted)
            WeeklyReportTexts.weightTag(weight)?.let {
                CoachingTag(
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
        GText(title, Modifier.weight(1f), style = GTheme.typography.button)
        tag()
    }
}

@Composable
private fun NoRecord() {
    GText(WeeklyReportTexts.NO_RECORD, color = GTheme.colors.muted)
}

/**
 * 최근 4주 이전·다음 화살표(플랜 S15P31E101-525 D3). 상태와 관계없이 앱바 아래에 둔다. 리포트가 없거나 불러오지 못한 주에서도 옮겨 갈 수 있게 하기 위해서다.
 * 이웃한 주가 없으면 화살표를 흐리게 그리고 누를 수 없게 한다.
 */
@Composable
private fun WeekSelector(
    navigation: WeekNavigation,
    report: WeeklyReportContent?,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = GTheme.spacing.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WeekArrow("back", WeeklyReportTexts.PREVIOUS_WEEK, enabled = navigation.previous != null, onClick = onPrevious)
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            // 리포트가 없거나 불러오지 못한 주는 기간을 모르므로 주 이름만 보인다
            if (report != null) {
                PeriodTitle(report, centered = true)
            } else {
                GText(WeeklyReportTexts.weekLabel(navigation.week), style = GTheme.typography.section)
            }
        }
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
