package com.nyamnyam.designsystem.catalog

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.nyamnyam.designsystem.component.KkugiAppBarIconButton
import com.nyamnyam.designsystem.component.KkugiBottomTabBar
import com.nyamnyam.designsystem.component.KkugiButton
import com.nyamnyam.designsystem.component.KkugiButtonSize
import com.nyamnyam.designsystem.component.KkugiButtonVariant
import com.nyamnyam.designsystem.component.KkugiCard
import com.nyamnyam.designsystem.component.KkugiCardStyle
import com.nyamnyam.designsystem.component.KkugiDivider
import com.nyamnyam.designsystem.component.KkugiFoodPhoto
import com.nyamnyam.designsystem.component.KkugiFoodPhotoState
import com.nyamnyam.designsystem.component.KkugiProgressBar
import com.nyamnyam.designsystem.component.KkugiProgressBarHeight
import com.nyamnyam.designsystem.component.KkugiSectionHeader
import com.nyamnyam.designsystem.component.KkugiStackedBar
import com.nyamnyam.designsystem.component.KkugiTab
import com.nyamnyam.designsystem.icon.KkugiIcon
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.designsystem.theme.tabularNumbers

/**
 * 공통 부품만으로 조립한 홈 화면 예시. 화면 설계의 `home`과 같은 구조이며 값은 가짜다.
 * 기능 담당이 화면을 만들 때 부품을 어떻게 조합하는지 보는 본보기로 쓴다. 실제 홈은 `:feature:home`이 여러 컨텍스트의 조회를 모아 그린다(ADR-0028).
 * 꾸기 캐릭터 자리는 빈 틀로 둔다(규격 5.3, 그림은 별도 작업).
 */
@Composable
fun KkugiHomeSample(modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxSize().background(KkugiTheme.colors.bgLayerDefault)) {
        Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            HomeTop()
            Hero()
            StreakTiles()
            KkugiDivider()
            TodayCalories()
            Macros()
            KkugiDivider()
            KkugiSectionHeader(title = "오늘 먹은 것", linkText = "식사 기록", onLinkClick = {})
            MealRow(label = "아침 · 08:12", name = "그릭요거트 그래놀라", kcal = "420kcal", photo = KkugiTheme.colors.bgBrandWeak)
            MealRow(label = "간식 · 10:40", name = "크림치즈 베이글, 라떼", kcal = "860kcal", photo = KkugiTheme.colors.bgInformativeWeak)
            EmptyMealRow(label = "점심")
            Spacer(Modifier.height(KkugiTheme.spacing.x4))
        }
        KkugiBottomTabBar(selected = KkugiTab.Home, onSelect = {})
    }
}

/** 홈 상단 줄. 앱바가 아니라 로고와 알림 버튼만 있는 줄이다(높이 56, 왼쪽 16, 오른쪽 8) */
@Composable
private fun HomeTop() {
    Row(
        modifier = Modifier.fillMaxWidth().height(56.dp).padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "꾸기",
            modifier = Modifier.weight(1f),
            style = KkugiTheme.typography.t7.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.02).em),
            color = KkugiTheme.colors.fgNeutral,
        )
        KkugiAppBarIconButton(icon = KkugiIcons.bell, contentDescription = "알림", onClick = {})
    }
}

/** 큰 카드: 위 4, 좌우 16, r20, 연한 주황, 안쪽 20. 오른쪽 위에 말풍선과 꾸기 자리가 겹친다 */
@Composable
private fun Hero() {
    val colors = KkugiTheme.colors
    val typography = KkugiTheme.typography
    Box(
        modifier =
            Modifier
                .padding(top = 4.dp, start = 16.dp, end = 16.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(KkugiTheme.radius.r5))
                .background(colors.bgBrandWeak),
    ) {
        CharacterSlot(modifier = Modifier.align(Alignment.TopEnd).padding(top = 44.dp, end = 12.dp))
        SpeechBubble(text = "점심 뭐 먹었어?", modifier = Modifier.align(Alignment.TopEnd).padding(top = 14.dp, end = 12.dp))
        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                text = "점심 먹을 시간이에요",
                style = typography.t4.copy(fontWeight = FontWeight.Bold),
                color = colors.fgBrand,
            )
            Text(
                text =
                    buildAnnotatedString {
                        append("오늘 ")
                        withStyle(SpanStyle(color = colors.fgBrand)) { append("820kcal") }
                        append("\n더 먹을 수 있어요")
                    },
                modifier = Modifier.padding(top = 6.dp),
                style = typography.t9.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.01).em).tabularNumbers(),
                color = colors.fgNeutral,
            )
            Text(
                text = "목표 2,100kcal 중 1,280kcal 먹었어요",
                modifier = Modifier.padding(top = 4.dp).widthIn(max = 190.dp),
                // 한글이 낱말 중간에서 꺾이지 않게 구 단위로 줄을 바꾼다
                style = typography.t4.copy(lineBreak = LineBreak.Heading),
                color = colors.fgNeutralMuted,
            )
            KkugiButton(
                text = "점심 사진 찍기",
                onClick = {},
                modifier = Modifier.padding(top = 18.dp).fillMaxWidth(),
                prefixIcon = KkugiIcons.cameraFill,
            )
        }
    }
}

/** 꾸기 캐릭터 자리(92 × 110). 그림이 들어오기 전까지 빈 틀이다 */
@Composable
private fun CharacterSlot(modifier: Modifier = Modifier) {
    Box(
        modifier =
            modifier
                .size(width = 92.dp, height = 110.dp)
                .border(1.dp, KkugiTheme.colors.strokeBrandWeak, RoundedCornerShape(KkugiTheme.radius.r4))
                .semantics { contentDescription = "꾸기" },
        contentAlignment = Alignment.Center,
    ) {
        Text(text = "꾸기", style = KkugiTheme.typography.t3, color = KkugiTheme.colors.fgBrand)
    }
}

/** 꾸기 말풍선: 흰 면, 왼쪽 아래만 4인 모서리, 안쪽 6/10, 12/16 Medium, 옅은 그림자 */
@Composable
private fun SpeechBubble(
    text: String,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp, bottomEnd = 14.dp, bottomStart = 4.dp)
    Text(
        text = text,
        modifier =
            modifier
                // 그림자 색의 알파는 elevation 그림자 세기와 곱해지므로 기본 글자색 그림자를 약하게 써서 #00000014에 가깝게 맞춘다
                .shadow(
                    elevation = 3.dp,
                    shape = shape,
                    ambientColor = KkugiTheme.colors.fgNeutral,
                    spotColor = KkugiTheme.colors.fgNeutral,
                ).background(KkugiTheme.colors.bgLayerFloating, shape)
                .padding(horizontal = 10.dp, vertical = 6.dp),
        style = KkugiTheme.typography.t2.copy(fontWeight = FontWeight.Medium),
        color = KkugiTheme.colors.fgNeutral,
        maxLines = 1,
    )
}

/** 스트릭 타일 3개: 위 4, 좌우 16, 아래 16, 간격 8. 앞 두 개는 같은 폭, 마지막은 내용 폭 */
@Composable
private fun StreakTiles() {
    Row(
        modifier = Modifier.padding(top = 4.dp, start = 16.dp, end = 16.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x2),
    ) {
        StreakTile(KkugiIcons.flameFill, KkugiTheme.colors.fgBrand, "식단 스트릭", "7일째", Modifier.weight(1f))
        StreakTile(KkugiIcons.dumbbell, KkugiTheme.colors.fgInformative, "운동 스트릭", "2주째", Modifier.weight(1f))
        StreakTile(KkugiIcons.trophyFill, KkugiTheme.colors.fgWarning, "새 뱃지", "1")
    }
}

@Composable
private fun StreakTile(
    icon: Int,
    tint: Color,
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    KkugiCard(modifier = modifier, style = KkugiCardStyle.Weak, contentPadding = PaddingValues(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            KkugiIcon(icon, contentDescription = null, size = 20.dp, tint = tint)
            Column {
                Text(
                    text = label,
                    style = KkugiTheme.typography.t2,
                    color = KkugiTheme.colors.fgNeutralSubtle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = value,
                    style = KkugiTheme.typography.t5.copy(fontWeight = FontWeight.Bold),
                    color = KkugiTheme.colors.fgNeutral,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** 오늘 칼로리: 헤더, 숫자 3칸, 누적 막대와 축 글자 */
@Composable
private fun TodayCalories() {
    val colors = KkugiTheme.colors
    KkugiSectionHeader(title = "오늘 칼로리", linkText = "자세히", onLinkClick = {})
    Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp)) {
        Row(modifier = Modifier.padding(top = 6.dp).height(IntrinsicSize.Min)) {
            CalorieNumber("먹었어요", "1,280", colors.fgNeutral, Modifier.weight(1f), divider = false)
            CalorieNumber("운동으로 뺐어요", "0", colors.fgNeutral, Modifier.weight(1f), divider = true)
            CalorieNumber("남았어요", "820", colors.fgBrand, Modifier.weight(1f), divider = true)
        }
        KkugiStackedBar(segments = listOf(0.61f to colors.bgBrandSolid), modifier = Modifier.padding(top = 14.dp))
        Row(modifier = Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("0", style = KkugiTheme.typography.t2, color = colors.fgNeutralSubtle)
            Text("목표 2,100kcal", style = KkugiTheme.typography.t2, color = colors.fgNeutralSubtle)
        }
    }
}

@Composable
private fun CalorieNumber(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier,
    divider: Boolean,
) {
    val colors = KkugiTheme.colors
    Row(modifier = modifier) {
        if (divider) {
            Box(
                modifier =
                    Modifier
                        .padding(end = 14.dp)
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(colors.strokeNeutralMuted),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = KkugiTheme.typography.t3, color = colors.fgNeutralSubtle, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                value,
                style =
                    KkugiTheme.typography.t7
                        .copy(fontWeight = FontWeight.Bold)
                        .tabularNumbers(),
                color = valueColor,
            )
        }
    }
}

/** 영양소 3칸: 간격 12, 위 16·좌우 16·아래 20. 색은 결정 4(탄수 주황, 단백질 초록, 지방 파랑) */
@Composable
private fun Macros() {
    val colors = KkugiTheme.colors
    Row(
        modifier = Modifier.padding(top = 16.dp, start = 16.dp, end = 16.dp, bottom = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x3),
    ) {
        Macro("탄수", "148", "/260g", 148f / 260f, colors.nutrientCarb, colors.nutrientCarbTrack, Modifier.weight(1f))
        Macro("단백질", "62", "/100g", 62f / 100f, colors.nutrientProtein, colors.nutrientProteinTrack, Modifier.weight(1f))
        Macro("지방", "41", "/60g", 41f / 60f, colors.nutrientFat, colors.nutrientFatTrack, Modifier.weight(1f))
    }
}

@Composable
private fun Macro(
    label: String,
    value: String,
    goal: String,
    progress: Float,
    color: Color,
    track: Color,
    modifier: Modifier,
) {
    val colors = KkugiTheme.colors
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = KkugiTheme.typography.t3, color = colors.fgNeutralSubtle)
            Text(
                text =
                    buildAnnotatedString {
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = colors.fgNeutral)) { append(value) }
                        withStyle(SpanStyle(color = colors.fgNeutralSubtle, fontSize = KkugiTheme.typography.t3.fontSize)) { append(goal) }
                    },
                style = KkugiTheme.typography.t5.tabularNumbers(),
            )
        }
        KkugiProgressBar(progress = progress, height = KkugiProgressBarHeight.Small, color = color, trackColor = track)
    }
}

/** 끼니 줄: 위아래 12, 좌우 16, 간격 12. 사진 56 + 시각·메뉴 + 칼로리 */
@Composable
private fun MealRow(
    label: String,
    name: String,
    kcal: String,
    photo: Color,
) {
    val colors = KkugiTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 실제 화면은 찍은 사진을 넣는다. 예시에서는 색 면으로 대신한다
        KkugiFoodPhoto(state = KkugiFoodPhotoState.Photo) { Box(Modifier.fillMaxSize().background(photo)) }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = KkugiTheme.typography.t3, color = colors.fgNeutralSubtle)
            Text(
                text = name,
                style = KkugiTheme.typography.t5.copy(fontWeight = FontWeight.Medium),
                color = colors.fgNeutral,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            kcal,
            style =
                KkugiTheme.typography.t5
                    .copy(fontWeight = FontWeight.Bold)
                    .tabularNumbers(),
            color = colors.fgNeutral,
        )
    }
}

/** 아직 기록하지 않은 끼니: 빈 사진 칸 + 안내 + 작은 회색 버튼 */
@Composable
private fun EmptyMealRow(label: String) {
    val colors = KkugiTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KkugiFoodPhoto(state = KkugiFoodPhotoState.Empty)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = KkugiTheme.typography.t3, color = colors.fgNeutralSubtle)
            // 문장이라 결정 2에 따라 fg-neutral-muted, 굵기는 끼니 이름과 같은 Medium
            Text(
                "아직 기록하지 않았어요",
                style = KkugiTheme.typography.t5.copy(fontWeight = FontWeight.Medium),
                color = colors.fgNeutralMuted,
            )
        }
        KkugiButton(text = "찍기", onClick = {}, size = KkugiButtonSize.Small, variant = KkugiButtonVariant.NeutralWeak)
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 1300)
@Composable
private fun KkugiHomeSamplePreview() {
    KkugiTheme { KkugiHomeSample() }
}
