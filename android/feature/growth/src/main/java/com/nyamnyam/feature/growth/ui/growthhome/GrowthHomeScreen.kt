package com.nyamnyam.feature.growth.ui.growthhome

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.component.KkugiAppBar
import com.nyamnyam.designsystem.component.KkugiBadge
import com.nyamnyam.designsystem.component.KkugiBadgeTone
import com.nyamnyam.designsystem.component.KkugiBadgeVariant
import com.nyamnyam.designsystem.component.KkugiButton
import com.nyamnyam.designsystem.component.KkugiButtonSize
import com.nyamnyam.designsystem.component.KkugiCallout
import com.nyamnyam.designsystem.component.KkugiDivider
import com.nyamnyam.designsystem.component.KkugiListItem
import com.nyamnyam.designsystem.component.KkugiSectionHeader
import com.nyamnyam.designsystem.component.KkugiSkeleton
import com.nyamnyam.designsystem.icon.KkugiIcon
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.growth.data.model.GrowthSamples
import com.nyamnyam.designsystem.R as DesignR

// 아래 크기는 화면 설계(screens/growth.js)의 성장 탭 값이다. 규격 토큰에 없는 구성 요소 크기만 이름을 붙여 둔다.

/** 꾸기가 서 있는 무대(`.gr-stage`) 높이 */
private val STAGE_HEIGHT = 196.dp

/** 꾸기 그림의 표시 높이. 화면 설계의 `nyam(150)`이 그리는 캐릭터 실제 높이에 맞췄다 */
private val CHARACTER_HEIGHT = 166.dp

/** 꾸기 그림(`kkugi_character_front.png`, 152 × 209)의 가로세로 비율 */
private const val CHARACTER_ASPECT_RATIO = 152f / 209f

/** 꾸기 발과 무대 바닥 사이 간격(`.gr-stage .nyam` margin-bottom) */
private val CHARACTER_BOTTOM_MARGIN = 14.dp

/** 꾸기가 올라선 타원 받침(`.gr-podium`) 크기 */
private val PODIUM_WIDTH = 190.dp
private val PODIUM_HEIGHT = 34.dp

/** 받침 아래쪽에 진하게 깔리는 띠의 높이(`.gr-podium` inset shadow) */
private val PODIUM_SHADE_HEIGHT = 6.dp

/** 이번 주 칸의 원(`.gr-week i`) 지름 */
private val DAY_CIRCLE_SIZE = 30.dp

/** 이번 주 칸 원 안의 아이콘 크기 */
private val DAY_ICON_SIZE = 14.dp

/** 오늘 칸의 주황 테두리 두께(`.gr-week i.today`) */
private val TODAY_RING_WIDTH = 2.dp

/** 못 지킨 날 칸 가운데 점의 지름. 스트릭 상세 범례의 "못 지킨 날" 점과 같은 뜻이다 */
private val MISSED_DOT_SIZE = 6.dp

/** 섹션 제목 앞 아이콘과 목록 줄 앞 아이콘의 크기 */
private val SECTION_ICON_SIZE = 22.dp

/**
 * 상태와 콜백만 받는 무상태 화면. ViewModel은 받지 않는다(규칙 screen-no-viewmodel-param).
 * 상태 수집은 [GrowthHomeRoute]가 맡는다. 다른 feature나 :app이 조립할 공개 Composable이다(ADR-05).
 *
 * 화면 설계의 성장 탭(MVP1) 순서를 따른다. 앱바, 꾸기, 식단 스트릭(일), 운동 스트릭(주), 스트릭이 쌓이는 법이다.
 * 뱃지 절과 상단 "다시 여는 카드"는 MVP3라 넣지 않았다. 각 스트릭의 "자세히"는 상세 화면을 연다.
 * 하단 탭 바는 앱 셸이 둔다.
 */
@Composable
fun GrowthHomeScreen(
    uiState: GrowthHomeUiState,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenDietStreak: () -> Unit = {},
    onOpenWorkoutStreak: () -> Unit = {},
) {
    Column(modifier = modifier.fillMaxSize().background(KkugiTheme.colors.bgLayerDefault)) {
        KkugiAppBar(title = "성장")
        val content = uiState.content
        val bodyModifier = Modifier.fillMaxWidth().weight(1f)
        when {
            content != null ->
                GrowthHomeBody(
                    content = content,
                    hasError = uiState.hasError,
                    onOpenDietStreak = onOpenDietStreak,
                    onOpenWorkoutStreak = onOpenWorkoutStreak,
                    modifier = bodyModifier,
                )
            uiState.hasError -> GrowthHomeError(onRetry = onRefresh, modifier = bodyModifier)
            else -> GrowthHomeLoading(modifier = bodyModifier)
        }
    }
}

/** 불러온 값을 그리는 본문. 세로로 스크롤한다. 다시 불러오다 실패하면([hasError]) 이전 값을 그대로 두고 위에 한 줄 안내만 붙인다. */
@Composable
private fun GrowthHomeBody(
    content: GrowthHomeContent,
    hasError: Boolean,
    onOpenDietStreak: () -> Unit,
    onOpenWorkoutStreak: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = KkugiTheme.spacing
    Column(modifier = modifier.verticalScroll(rememberScrollState())) {
        if (hasError) {
            KkugiCallout(
                text = "최신 기록을 불러오지 못해 이전 값을 보여 드려요.",
                modifier = Modifier.padding(horizontal = spacing.globalGutter, vertical = spacing.x2),
            )
        }
        KkugiHero()
        KkugiDivider()
        StreakSection(
            icon = KkugiIcons.flameFill,
            iconTint = KkugiTheme.colors.fgBrand,
            title = GrowthHomeTexts.dietStreakTitle(content.dietStreakDays),
            caption = GrowthHomeTexts.dietStreakCaption(content.dietStreakDays),
            onOpenDetail = onOpenDietStreak,
            detailDescription = "식단 스트릭 자세히",
            week = {
                WeekRow(
                    week = content.dietWeek,
                    todayIcon = KkugiIcons.flame,
                    doneDescription = "목표 달성",
                    modifier = Modifier.padding(horizontal = spacing.globalGutter),
                )
            },
        )
        KkugiDivider()
        // 운동한 요일과 횟수는 서버가 주지 않아 이번 주 칸 없이 그린다(플랜 S15P31E101-148 D2)
        StreakSection(
            icon = KkugiIcons.dumbbell,
            iconTint = KkugiTheme.colors.fgInformative,
            title = GrowthHomeTexts.workoutStreakTitle(content.workoutStreakWeeks),
            caption = GrowthHomeTexts.workoutStreakCaption(content.workoutStreakWeeks, content.workoutAchievedThisWeek),
            onOpenDetail = onOpenWorkoutStreak,
            detailDescription = "운동 스트릭 자세히",
        )
        KkugiDivider()
        HowStreaksGrowSection()
        Spacer(modifier = Modifier.height(spacing.x4))
    }
}

/**
 * 꾸기 영역(`.gr-hero`). 연한 민트에서 흰색으로 내려가는 바탕 위에 받침과 꾸기, 그 아래 "나의 꾸기"와 한 줄 설명을 둔다.
 * 화면 설계의 "{닉네임} 님의 꾸기"는 닉네임을 가져올 방법이 생기면 되돌린다(플랜 S15P31E101-148 D1).
 * 그림은 공식 캐릭터 시트의 기본 포즈 `front`다(규격 5.3). 움직임은 다음 작업에서 넣는다.
 */
@Composable
private fun KkugiHero(modifier: Modifier = Modifier) {
    val colors = KkugiTheme.colors
    val spacing = KkugiTheme.spacing
    val typography = KkugiTheme.typography
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(colors.bgPositiveWeak, colors.bgLayerDefault)))
                .padding(start = spacing.globalGutter, top = spacing.x2, end = spacing.globalGutter, bottom = spacing.x5),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().height(STAGE_HEIGHT),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Podium(modifier = Modifier.padding(bottom = spacing.x1))
            Image(
                painter = painterResource(DesignR.drawable.kkugi_character_front),
                // 꾸기 그림의 대체 텍스트(규격 7.5)
                contentDescription = "꾸기",
                modifier =
                    Modifier
                        .padding(bottom = CHARACTER_BOTTOM_MARGIN)
                        .height(CHARACTER_HEIGHT)
                        .aspectRatio(CHARACTER_ASPECT_RATIO, matchHeightConstraintsFirst = true),
            )
        }
        Text(
            text = GrowthHomeTexts.kkugiTitle(),
            modifier = Modifier.semantics { heading() },
            color = colors.fgNeutral,
            style = typography.t9.copy(fontWeight = FontWeight.Bold),
            textAlign = TextAlign.Center,
        )
        Text(
            text = "기록이 이어질수록 꾸기가 든든해져요",
            modifier = Modifier.padding(top = spacing.betweenText),
            color = colors.fgNeutralMuted,
            style = typography.t4,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * 꾸기가 올라선 연한 초록 타원 받침(`.gr-podium`). 아래쪽 띠를 한 단계 진하게 그려 두께가 있어 보이게 한다.
 * 화면 설계는 팔레트 green-200·300을 직접 썼다. 테마에는 그 팔레트가 단백질 막대 색(`nutrientProteinTrack` = green-200)으로만 있어
 * 받침 면은 그 값을 쓰고, 아래 띠는 단백질 색을 반투명하게 겹쳐 green-300에 가깝게 맞춘다.
 */
@Composable
private fun Podium(modifier: Modifier = Modifier) {
    val colors = KkugiTheme.colors
    val top = colors.nutrientProteinTrack
    val shade = colors.nutrientProtein.copy(alpha = PODIUM_SHADE_ALPHA)
    Canvas(modifier = modifier.size(width = PODIUM_WIDTH, height = PODIUM_HEIGHT)) {
        drawOval(color = top)
        drawOval(color = shade)
        drawOval(color = top, size = Size(size.width, size.height - PODIUM_SHADE_HEIGHT.toPx()))
    }
}

/** 받침 아래 띠에 겹치는 단백질 색의 투명도. green-200 위에 겹치면 green-300에 가까운 색이 된다 */
private const val PODIUM_SHADE_ALPHA = 0.45f

/**
 * 스트릭 한 절. 아이콘이 붙은 섹션 제목, 이번 주 칸(있으면), 한 줄 캡션으로 이루어진다.
 *
 * @param week 제목과 캡션 사이에 그릴 이번 주 칸. 식단만 있고, 운동은 null이다(플랜 S15P31E101-148 D2)
 */
@Composable
private fun StreakSection(
    @DrawableRes icon: Int,
    iconTint: Color,
    title: String,
    caption: String,
    onOpenDetail: () -> Unit,
    detailDescription: String,
    week: (@Composable () -> Unit)? = null,
) {
    val spacing = KkugiTheme.spacing
    StreakSectionHeader(icon = icon, iconTint = iconTint, title = title, onOpenDetail = onOpenDetail, detailDescription = detailDescription)
    week?.invoke()
    // 캡션은 문장이라 결정 2에 따라 fg-neutral-muted로 쓴다. 칸이 없으면 제목 바로 아래에 붙인다
    Text(
        text = caption,
        modifier =
            Modifier.padding(
                start = spacing.globalGutter,
                top = if (week != null) spacing.x4 else spacing.x1,
                end = spacing.globalGutter,
                bottom = spacing.x5,
            ),
        color = KkugiTheme.colors.fgNeutralMuted,
        style = KkugiTheme.typography.t3,
    )
}

/**
 * 아이콘이 앞에 붙은 섹션 제목. 여백(위 20 · 좌우 16 · 아래 8)과 글자(t6 Bold)는 [KkugiSectionHeader]와 같고,
 * 공통 부품에 앞 아이콘 자리가 없어 여기서 같은 규격으로 그린다. 오른쪽 "자세히"는 각 스트릭 상세를 연다.
 */
@Composable
private fun StreakSectionHeader(
    @DrawableRes icon: Int,
    iconTint: Color,
    title: String,
    onOpenDetail: () -> Unit,
    detailDescription: String,
    modifier: Modifier = Modifier,
) {
    val spacing = KkugiTheme.spacing
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(start = spacing.globalGutter, top = spacing.x5, end = spacing.globalGutter, bottom = spacing.x2),
        horizontalArrangement = Arrangement.spacedBy(spacing.x1),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KkugiIcon(icon = icon, contentDescription = null, size = SECTION_ICON_SIZE, tint = iconTint)
        Text(
            text = title,
            modifier = Modifier.weight(1f).semantics { heading() },
            color = KkugiTheme.colors.fgNeutral,
            style = KkugiTheme.typography.t6.copy(fontWeight = FontWeight.Bold),
        )
        Box(
            modifier =
                Modifier
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button, onClick = onOpenDetail)
                    .semantics { contentDescription = detailDescription }
                    .padding(horizontal = spacing.x2),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = "자세히", color = KkugiTheme.colors.fgNeutral, style = KkugiTheme.typography.t3)
        }
    }
}

/** 월요일부터 일요일까지 7칸(`.gr-week`). 칸은 같은 너비로 나누고 사이는 4 띄운다. */
@Composable
private fun WeekRow(
    week: List<WeekDayCell>,
    @DrawableRes todayIcon: Int,
    doneDescription: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x1),
    ) {
        week.forEach { cell ->
            DayCell(
                cell = cell,
                todayIcon = todayIcon,
                doneDescription = doneDescription,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/**
 * 이번 주 칸 하나. 위에 표시 원, 아래에 요일 한 글자를 둔다. 오늘 칸의 글자는 "오늘"이고 Bold다.
 * 화면 읽기 도구에는 원과 글자를 따로 읽히지 않고 "월요일, 목표 달성"처럼 한 문장으로 읽힌다(규격 7).
 */
@Composable
private fun DayCell(
    cell: WeekDayCell,
    @DrawableRes todayIcon: Int,
    doneDescription: String,
    modifier: Modifier = Modifier,
) {
    val colors = KkugiTheme.colors
    val description = GrowthHomeTexts.dayCellDescription(cell, doneDescription)
    Column(
        modifier = modifier.clearAndSetSemantics { contentDescription = description },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.betweenText),
    ) {
        DayMarkCircle(mark = cell.mark, todayIcon = todayIcon)
        Text(
            text = GrowthHomeTexts.dayLabel(cell),
            color = if (cell.isToday) colors.fgNeutral else colors.fgNeutralSubtle,
            style = KkugiTheme.typography.t2.copy(fontWeight = if (cell.isToday) FontWeight.Bold else FontWeight.Normal),
            maxLines = 1,
        )
    }
}

/**
 * 이번 주 칸의 표시 원(`.gr-week i`). 색만으로 구분하지 않도록 상태마다 모양을 다르게 한다(규격 7.5).
 * 채움은 주황 원에 흰 체크, 진행 중은 흰 원에 주황 테두리와 아이콘, 못 지킨 날은 회색 원 가운데 점, 빈 날은 회색 원이다.
 */
@Composable
private fun DayMarkCircle(
    mark: DayMark,
    @DrawableRes todayIcon: Int,
) {
    val colors = KkugiTheme.colors
    val circle = Modifier.size(DAY_CIRCLE_SIZE)
    when (mark) {
        DayMark.DONE ->
            Box(modifier = circle.background(colors.bgBrandSolid, CircleShape), contentAlignment = Alignment.Center) {
                KkugiIcon(icon = KkugiIcons.checkmarkFat, contentDescription = null, size = DAY_ICON_SIZE, tint = colors.staticWhite)
            }
        DayMark.IN_PROGRESS ->
            Box(
                modifier =
                    circle
                        .background(colors.bgLayerDefault, CircleShape)
                        .border(TODAY_RING_WIDTH, colors.bgBrandSolid, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                KkugiIcon(icon = todayIcon, contentDescription = null, size = DAY_ICON_SIZE, tint = colors.fgBrand)
            }
        DayMark.MISSED ->
            Box(modifier = circle.background(colors.bgNeutralWeak, CircleShape), contentAlignment = Alignment.Center) {
                Box(modifier = Modifier.size(MISSED_DOT_SIZE).background(colors.paletteGray600, CircleShape))
            }
        DayMark.EMPTY -> Box(modifier = circle.background(colors.bgNeutralWeak, CircleShape))
    }
}

/**
 * "스트릭이 쌓이는 법" 절. 규칙이 아직 가정이라 오른쪽에 "가정값" 배지를 둔다.
 * 마일스톤 줄의 "운동은 미결"은 운동 스트릭의 주 단위 마일스톤이 정해지지 않았다는 뜻이다(Q-GROWTH-14).
 */
@Composable
private fun HowStreaksGrowSection() {
    KkugiSectionHeader(
        title = "스트릭이 쌓이는 법",
        trailing = { KkugiBadge(text = "가정값", tone = KkugiBadgeTone.Neutral, variant = KkugiBadgeVariant.Outline) },
    )
    RuleRow(icon = KkugiIcons.forkSpoon, title = "식단 스트릭", detail = "하루 목표를 지킨 날마다 +1일. 놓친 날이 지나면 0일부터")
    RuleRow(icon = KkugiIcons.dumbbell, title = "운동 스트릭", detail = "주간 목표 횟수를 채우면 바로 +1주. 못 채운 주가 지나면 0주부터")
    RuleRow(icon = KkugiIcons.flame, title = "마일스톤", detail = "식단 3·7·30·100일에 뱃지. 운동은 미결")
}

/** 규칙 한 줄. 앞 아이콘은 보조 글자색이고, 줄은 눌리지 않는다. */
@Composable
private fun RuleRow(
    @DrawableRes icon: Int,
    title: String,
    detail: String,
) {
    KkugiListItem(
        title = title,
        detail = detail,
        prefix = {
            KkugiIcon(icon = icon, contentDescription = null, size = SECTION_ICON_SIZE, tint = KkugiTheme.colors.fgNeutralMuted)
        },
    )
}

/** 처음 불러오는 동안의 스켈레톤(규격 4장). 본문과 같은 자리에 회색 면을 두고, 불러오는 중이라는 안내는 한 번만 읽힌다. */
@Composable
private fun GrowthHomeLoading(modifier: Modifier = Modifier) {
    val spacing = KkugiTheme.spacing
    val radius = KkugiTheme.radius
    Column(
        modifier =
            modifier
                .verticalScroll(rememberScrollState())
                .semantics { contentDescription = "성장 기록을 불러오는 중이에요" },
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(start = spacing.globalGutter, top = spacing.x2, end = spacing.globalGutter, bottom = spacing.x5),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(modifier = Modifier.fillMaxWidth().height(STAGE_HEIGHT), contentAlignment = Alignment.BottomCenter) {
                KkugiSkeleton(
                    modifier = Modifier.padding(bottom = spacing.x1).size(width = PODIUM_WIDTH, height = PODIUM_HEIGHT),
                    shape = CircleShape,
                )
                KkugiSkeleton(
                    modifier =
                        Modifier
                            .padding(bottom = CHARACTER_BOTTOM_MARGIN)
                            .height(CHARACTER_HEIGHT)
                            .aspectRatio(CHARACTER_ASPECT_RATIO, matchHeightConstraintsFirst = true),
                    shape = RoundedCornerShape(radius.r5),
                )
            }
            KkugiSkeleton(modifier = Modifier.fillMaxWidth(HERO_TITLE_SKELETON_FRACTION).height(spacing.x8))
            KkugiSkeleton(
                modifier = Modifier.padding(top = spacing.betweenText).fillMaxWidth(HERO_SUBTITLE_SKELETON_FRACTION).height(spacing.x5),
                shape = RoundedCornerShape(radius.r2),
            )
        }
        KkugiDivider()
        StreakSectionSkeleton(withWeek = true)
        KkugiDivider()
        StreakSectionSkeleton(withWeek = false)
        KkugiDivider()
        Spacer(modifier = Modifier.height(spacing.x5))
        repeat(RULE_ROW_COUNT) {
            Column(
                modifier = Modifier.padding(horizontal = spacing.globalGutter, vertical = spacing.x3),
                verticalArrangement = Arrangement.spacedBy(spacing.x2),
            ) {
                KkugiSkeleton(
                    modifier = Modifier.fillMaxWidth(RULE_TITLE_SKELETON_FRACTION).height(spacing.x5),
                    shape = RoundedCornerShape(radius.r2),
                )
                KkugiSkeleton(
                    modifier = Modifier.fillMaxWidth(RULE_DETAIL_SKELETON_FRACTION).height(spacing.x4),
                    shape = RoundedCornerShape(radius.r2),
                )
            }
        }
    }
}

/** 스트릭 한 절의 스켈레톤. 제목 한 줄, 7칸([withWeek]일 때만), 캡션 한 줄이다. */
@Composable
private fun StreakSectionSkeleton(withWeek: Boolean) {
    val spacing = KkugiTheme.spacing
    val radius = KkugiTheme.radius
    Column(modifier = Modifier.padding(horizontal = spacing.globalGutter, vertical = spacing.x5)) {
        KkugiSkeleton(
            modifier = Modifier.fillMaxWidth(SECTION_TITLE_SKELETON_FRACTION).height(spacing.x6),
            shape = RoundedCornerShape(radius.r2),
        )
        if (withWeek) {
            Spacer(modifier = Modifier.height(spacing.x3))
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.x1)) {
                repeat(DAY_COUNT) {
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(spacing.betweenText),
                    ) {
                        KkugiSkeleton(modifier = Modifier.size(DAY_CIRCLE_SIZE), shape = CircleShape)
                        KkugiSkeleton(
                            modifier = Modifier.size(width = spacing.x3, height = spacing.x4),
                            shape = RoundedCornerShape(radius.r1),
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(if (withWeek) spacing.x4 else spacing.x2))
        KkugiSkeleton(modifier = Modifier.fillMaxWidth(CAPTION_SKELETON_FRACTION).height(spacing.x4), shape = RoundedCornerShape(radius.r2))
    }
}

// 스켈레톤이 차지하는 가로 비율. 글자 줄의 대략적인 길이다
private const val HERO_TITLE_SKELETON_FRACTION = 0.4f
private const val HERO_SUBTITLE_SKELETON_FRACTION = 0.6f
private const val SECTION_TITLE_SKELETON_FRACTION = 0.45f
private const val CAPTION_SKELETON_FRACTION = 0.8f
private const val RULE_TITLE_SKELETON_FRACTION = 0.3f
private const val RULE_DETAIL_SKELETON_FRACTION = 0.85f

/** 이번 주 칸 수 */
private const val DAY_COUNT = 7

/** "스트릭이 쌓이는 법" 절의 줄 수 */
private const val RULE_ROW_COUNT = 3

/** 처음 불러오기에 실패해 보여 줄 값이 없을 때. 한 줄 안내와 다시 시도 버튼을 가운데 둔다(규격 6.4). */
@Composable
private fun GrowthHomeError(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = KkugiTheme.spacing
    Column(
        modifier = modifier.padding(spacing.globalGutter),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        KkugiIcon(
            icon = KkugiIcons.exclamationmarkCircle,
            contentDescription = null,
            size = spacing.x10,
            tint = KkugiTheme.colors.fgNeutralSubtle,
        )
        Text(
            text = "성장 기록을 불러오지 못했어요",
            modifier = Modifier.padding(top = spacing.x3),
            color = KkugiTheme.colors.fgNeutralMuted,
            style = KkugiTheme.typography.t5,
            textAlign = TextAlign.Center,
        )
        KkugiButton(
            text = "다시 시도",
            onClick = onRetry,
            modifier = Modifier.padding(top = spacing.x4),
            size = KkugiButtonSize.Medium,
        )
    }
}

@Preview(name = "진행 중", showBackground = true, widthDp = 360, heightDp = 1180)
@Composable
private fun GrowthHomeScreenOngoingPreview() {
    KkugiTheme {
        GrowthHomeScreen(
            uiState = GrowthHomeUiState(content = GrowthSamples.ongoing.toContent()),
            onRefresh = {},
        )
    }
}

@Preview(name = "이번 주 운동 달성", showBackground = true, widthDp = 360, heightDp = 1180)
@Composable
private fun GrowthHomeScreenWorkoutAchievedPreview() {
    KkugiTheme {
        GrowthHomeScreen(
            uiState = GrowthHomeUiState(content = GrowthSamples.workoutAchievedThisWeek.toContent()),
            onRefresh = {},
        )
    }
}

@Preview(name = "온보딩 직후", showBackground = true, widthDp = 360, heightDp = 1180)
@Composable
private fun GrowthHomeScreenJustStartedPreview() {
    KkugiTheme {
        GrowthHomeScreen(
            uiState = GrowthHomeUiState(content = GrowthSamples.justStarted.toContent()),
            onRefresh = {},
        )
    }
}

@Preview(name = "놓친 날 뒤", showBackground = true, widthDp = 360, heightDp = 1180)
@Composable
private fun GrowthHomeScreenAfterMissPreview() {
    KkugiTheme {
        GrowthHomeScreen(
            uiState = GrowthHomeUiState(content = GrowthSamples.afterMiss.toContent(), hasError = true),
            onRefresh = {},
        )
    }
}

@Preview(name = "불러오는 중", showBackground = true, widthDp = 360, heightDp = 780)
@Composable
private fun GrowthHomeScreenLoadingPreview() {
    KkugiTheme {
        GrowthHomeScreen(
            uiState = GrowthHomeUiState(isLoading = true),
            onRefresh = {},
        )
    }
}

@Preview(name = "오류", showBackground = true, widthDp = 360, heightDp = 780)
@Composable
private fun GrowthHomeScreenErrorPreview() {
    KkugiTheme {
        GrowthHomeScreen(
            uiState = GrowthHomeUiState(hasError = true),
            onRefresh = {},
        )
    }
}
