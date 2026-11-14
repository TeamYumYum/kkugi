package com.nyamnyam.designsystem.component

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.icon.KkugiIcon
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiMotion
import com.nyamnyam.designsystem.theme.KkugiRadius
import com.nyamnyam.designsystem.theme.KkugiTheme

/** 앱바 높이(규격 10). 글자를 크게 키운 경우에는 이보다 커질 수 있다 */
private val APP_BAR_MIN_HEIGHT = 56.dp

/** 앱바 아이콘 버튼의 칸 크기(규격 10). 보이는 아이콘은 24이고 양옆 10이 비어 있다 */
private val APP_BAR_BUTTON_SIZE = 44.dp

/** 앱바 아이콘 크기(규격 10) */
private val APP_BAR_ICON_SIZE = 24.dp

/**
 * 첫·끝 아이콘 버튼을 바깥으로 당기는 양(규격 10). 아이콘 칸의 빈 10을 좌우 여백 16에서 빼서 아이콘이 가장자리에서 16 떨어지게 한다.
 * 텍스트 액션도 같은 값을 오른쪽 여백으로 가져 글자 끝이 가장자리에서 16이 된다.
 */
private val APP_BAR_BUTTON_PULL = 10.dp

/** 텍스트 액션의 줄 높이를 포함한 최소 높이. 누르는 영역을 48dp 이상으로 한다(규격 7.2) */
private val TEXT_ACTION_MIN_HEIGHT = 48.dp

/** 텍스트 액션 왼쪽 간격(규격 10 `ab-text`) */
private val TEXT_ACTION_START_GAP = 12.dp

/** 텍스트 액션 포커스 링이 글자에 붙지 않도록 글자 둘레에 두는 여백 */
private val TEXT_ACTION_RING_PADDING_X = 4.dp
private val TEXT_ACTION_RING_PADDING_Y = 2.dp

/**
 * 꾸기 앱바(규격 10). 높이 56, 좌우 16, 배경 `bgLayerDefault`, 구분선과 그림자는 없다. 상태 표시줄 여백은 화면 등록(앱의 `NyamNavHost.screen`)이 한 번만 처리하므로 더하지 않는다.
 *
 * - 제목은 왼쪽 정렬이다(결정). [title] t6 Bold 한 줄 말줄임. [subtitle]이 있으면 제목 t5 Bold 아래에 t2 보조 글자를 붙인다.
 *   [title]이 null이면 제목 자리는 비고 [subtitle]도 나오지 않는다.
 * - [onBack]이 있으면 왼쪽에 뒤로 버튼을 두고 제목은 x=66에서 시작한다. 없으면 x=16이다.
 *   닫기(X)가 필요하면 [backIcon]에 `KkugiIcons.xmark`를 넘기고 [backContentDescription]을 "닫기"로 바꾼다.
 * - [actions]는 오른쪽에 둔다. 아이콘은 [KkugiAppBarIconButton], 글자는 [KkugiAppBarTextAction]을 쓰며 한 앱바에는 하나만 두는 것이 규칙이다
 *   (docs/design-system.md 6.2).
 * - [transparent]는 사진 위에 얹는 앱바다. 배경이 투명하고 제목과 아이콘이 흰색이 된다. 오른쪽에는 아이콘 액션만 쓴다
 *   ([KkugiAppBarTextAction]의 색은 바뀌지 않는다).
 *
 * 예: `KkugiAppBar(title = "식사 기록", onBack = back) { KkugiAppBarIconButton(KkugiIcons.calendar, "날짜 선택", onClick = pick) }`
 */
@Composable
fun KkugiAppBar(
    title: String?,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    @DrawableRes backIcon: Int = KkugiIcons.chevronLeft,
    backContentDescription: String = "뒤로",
    transparent: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val colors = KkugiTheme.colors
    val gutter = KkugiTheme.spacing.globalGutter
    val backgroundColor = if (transparent) Color.Transparent else colors.bgLayerDefault
    val titleColor = if (transparent) colors.staticWhite else colors.fgNeutral
    val subtitleColor = if (transparent) colors.staticWhite else colors.fgNeutralMuted
    // 뒤로 버튼은 첫 아이콘 버튼이라 왼쪽 여백에서 10을 당긴다. 오른쪽은 끝 아이콘 버튼이나 텍스트 액션이 같은 10을 쓴다
    val startPadding = if (onBack != null) gutter - APP_BAR_BUTTON_PULL else gutter
    // 아이콘 버튼(KkugiIcon)이 이 색을 아이콘 색으로 쓴다
    CompositionLocalProvider(LocalContentColor provides titleColor) {
        Row(
            modifier =
                modifier
                    .fillMaxWidth()
                    .background(backgroundColor)
                    .heightIn(min = APP_BAR_MIN_HEIGHT)
                    .padding(start = startPadding, end = gutter - APP_BAR_BUTTON_PULL),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                KkugiAppBarIconButton(icon = backIcon, contentDescription = backContentDescription, onClick = onBack)
                // 왼쪽 묶음의 오른쪽 여백 16. 뒤로 칸(6 + 44) 뒤에 이 간격이 붙어 제목이 x=66에서 시작한다
                Spacer(modifier = Modifier.width(gutter))
            }
            AppBarTitle(title = title, subtitle = subtitle, titleColor = titleColor, subtitleColor = subtitleColor)
            actions()
        }
    }
}

/** 제목 묶음. 남는 너비를 모두 차지하고, 오른쪽 액션과 10 떨어진다. */
@Composable
private fun RowScope.AppBarTitle(
    title: String?,
    subtitle: String?,
    titleColor: Color,
    subtitleColor: Color,
) {
    val typography = KkugiTheme.typography
    Column(
        modifier = Modifier.weight(1f).padding(end = APP_BAR_BUTTON_PULL),
        verticalArrangement = Arrangement.Center,
    ) {
        if (title != null) {
            Text(
                text = title,
                modifier = Modifier.semantics { heading() },
                color = titleColor,
                style = (if (subtitle == null) typography.t6 else typography.t5).copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    color = subtitleColor,
                    style = typography.t2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * 앱바 아이콘 버튼(규격 10). 44 × 44 칸 안에 24 아이콘을 둔다. 아이콘 색은 [KkugiAppBar]가 정한다(기본 `fgNeutral`, 투명 앱바는 흰색).
 * 규격의 크기가 `KkugiIconButton`(Medium은 18 아이콘, Large는 22 아이콘)에 없어 따로 만들었다. 눌림 모양은 같은 Ghost 버튼과 같다.
 * 보이는 칸이 48보다 작아도 누르는 영역은 Compose가 48dp로 넓혀 준다(규격 7.2).
 * 규격 18은 앱바 아이콘 버튼에 안쪽 포커스 링을 정했으나 공통 포커스 링은 바깥 링뿐이라 바깥 링을 쓴다.
 * 읽어 줄 이름 [contentDescription]이 꼭 필요하다(규격 7.5).
 */
@Composable
fun KkugiAppBarIconButton(
    @DrawableRes icon: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val shape = RoundedCornerShape(KkugiRadius.r2)
    val background by animateColorAsState(
        targetValue = if (pressed) KkugiTheme.colors.bgTransparentPressed else Color.Transparent,
        animationSpec = tween(KkugiMotion.D3, easing = KkugiMotion.easing),
        label = "appBarIconBackground",
    )
    Box(
        modifier =
            modifier
                .pressScale(interactionSource)
                .size(APP_BAR_BUTTON_SIZE)
                .focusRing(interactionSource, shape, inside = true)
                .clip(shape)
                .background(background, shape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                ),
        contentAlignment = Alignment.Center,
    ) {
        KkugiIcon(icon = icon, contentDescription = contentDescription, size = APP_BAR_ICON_SIZE)
    }
}

/**
 * 앱바 오른쪽 텍스트 액션(`ab-text`, 규격 10). t5이며 왼쪽에 12를 띄운다.
 * [emphasized]면 Bold에 `fgBrand`(완료, 저장 같은 확정 행동), 아니면 Medium에 `fgNeutralSubtle`(건너뛰기 같은 보조 행동)이다.
 * 오른쪽에는 아이콘 버튼과 같은 10 여백이 들어 있어 [KkugiAppBar]의 `actions` 끝에 두면 글자 끝이 가장자리에서 16이 된다.
 * 누르는 영역은 높이 48 이상이다. 포커스가 오면 글자 둘레에 공통 포커스 링(바깥 링)이 그려진다.
 */
@Composable
fun KkugiAppBarTextAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
) {
    val colors = KkugiTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(KkugiRadius.r1)
    Box(
        modifier =
            modifier
                .padding(
                    start = TEXT_ACTION_START_GAP - TEXT_ACTION_RING_PADDING_X,
                    end = APP_BAR_BUTTON_PULL - TEXT_ACTION_RING_PADDING_X,
                ).heightIn(min = TEXT_ACTION_MIN_HEIGHT)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            modifier =
                Modifier
                    .pressScale(interactionSource)
                    .focusRing(interactionSource, shape, inside = true)
                    .padding(horizontal = TEXT_ACTION_RING_PADDING_X, vertical = TEXT_ACTION_RING_PADDING_Y),
            color = if (emphasized) colors.fgBrand else colors.fgNeutralSubtle,
            style = KkugiTheme.typography.t5.copy(fontWeight = if (emphasized) FontWeight.Bold else FontWeight.Medium),
            maxLines = 1,
        )
    }
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun KkugiAppBarPreview() {
    KkugiTheme {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            KkugiAppBar(title = "식단 기록")
            KkugiAppBar(title = "식사 기록", onBack = {}) {
                KkugiAppBarIconButton(icon = KkugiIcons.calendar, contentDescription = "날짜 선택", onClick = {})
            }
            KkugiAppBar(title = "이번 주 코칭", subtitle = "10월 3주차", onBack = {}) {
                KkugiAppBarIconButton(icon = KkugiIcons.questionmarkCircle, contentDescription = "도움말", onClick = {})
            }
            KkugiAppBar(title = "운동 수정", onBack = {}) {
                KkugiAppBarTextAction(text = "완료", onClick = {}, emphasized = true)
            }
            KkugiAppBar(title = "식습관", onBack = {}, backIcon = KkugiIcons.xmark, backContentDescription = "닫기") {
                KkugiAppBarTextAction(text = "건너뛰기", onClick = {})
            }
            KkugiAppBar(title = "제목이 아주 길어지면 오른쪽 아이콘 앞에서 말줄임표로 줄어든다", onBack = {}) {
                KkugiAppBarIconButton(icon = KkugiIcons.gear, contentDescription = "설정", onClick = {})
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun KkugiAppBarTransparentPreview() {
    KkugiTheme {
        Box(modifier = Modifier.background(KkugiTheme.colors.bgNeutralSolid)) {
            KkugiAppBar(title = "점심", onBack = {}, transparent = true) {
                KkugiAppBarIconButton(icon = KkugiIcons.dot3Vertical, contentDescription = "더보기", onClick = {})
            }
        }
    }
}
