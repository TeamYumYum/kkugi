package com.nyamnyam.feature.workout.ui.workouthome

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GCssShadow
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.gCssShadow

// 운동 탭(W1′)과 그 아래 화면(운동 시작, 일정 W22b~W25, W27·W29 시트)이 함께 쓰는 시안 조각.
// 시안 CSS 이름을 주석에 적는다. 수치는 시안 px이며 GTheme이 G_DESIGN_SCALE로 키운다.

/** 시안 px 글자 스타일. 크기와 굵기만 바꾼다 */
@Composable
internal fun tabText(
    size: Float,
    weight: FontWeight = FontWeight.Normal,
): TextStyle = GTheme.typography.body.copy(fontSize = size.sp, fontWeight = weight)

/** `.t3` 13px 500 #495057. [weight]로 `font-weight:400` 변형을 쓴다 */
@Composable
internal fun t3(weight: FontWeight = FontWeight.Medium): TextStyle = tabText(13f, weight)

/** `.t4` 11.5px 400, 색은 [GTheme.colors.muted] */
@Composable
internal fun t4(): TextStyle = tabText(11.5f)

/**
 * `.v4 .sec`: 높이 20, 간격 7. 번호(`.sn`)는 10.5px 600 진한 파랑에 연한 파랑 바탕, 제목은 13px 600 #495057,
 * 오른쪽은 11.5px 400 회색이다. [onLink]가 있으면 오른쪽 글자는 진한 파랑 링크다(W1′-1 "내 루틴 전체 보기 ›").
 */
@Composable
internal fun TabSection(
    number: String,
    title: String,
    trailing: String? = null,
    onLink: (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).semantics(mergeDescendants = true) { heading() },
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GText(
                number,
                Modifier
                    .background(GTheme.colors.primarySoft, RoundedCornerShape(7.dp))
                    .padding(horizontal = 6.dp, vertical = 1.dp),
                style = tabText(10.5f, FontWeight.SemiBold).copy(fontFeatureSettings = "tnum"),
                color = GTheme.colors.primaryInk,
                maxLines = 1,
            )
            GText(title, style = tabText(13f, FontWeight.SemiBold), color = GTheme.colors.subtleText, maxLines = 1)
        }
        if (trailing != null) {
            GText(
                trailing,
                if (onLink != null) Modifier.clickable(role = Role.Button, onClick = onLink) else Modifier,
                style = tabText(11.5f, if (onLink != null) FontWeight.SemiBold else FontWeight.Normal),
                color = if (onLink != null) GTheme.colors.primaryInk else GTheme.colors.muted,
                maxLines = 1,
            )
        }
    }
}

/** `.card`(v3): 흰 바탕, 모서리 18, 그림자 `0 1px 3px rgba(31,35,40,.05)`. 안쪽 여백은 부르는 쪽이 정한다 */
@Composable
internal fun TabCard(
    modifier: Modifier = Modifier,
    padding: Dp = 14.dp,
    verticalPadding: Dp = 12.dp,
    gap: Dp = 6.dp,
    color: Color = GTheme.colors.surface,
    shadow: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(CARD_RADIUS)
    Column(
        modifier
            .fillMaxWidth()
            .then(if (shadow) Modifier.gCssShadow(shape, GCssShadow(y = 1.dp, blur = 3.dp, color = GTheme.colors.cardShadow)) else Modifier)
            .clip(shape)
            .background(color)
            .padding(horizontal = padding, vertical = verticalPadding),
        verticalArrangement = Arrangement.spacedBy(gap),
        content = content,
    )
}

/**
 * `startPill()`: `.pillbtn`을 `padding:7px 13px;font-size:12.5px`로 줄인 "시작 ▶". 보조기술에는 [description]으로 읽힌다.
 * [large]면 `.pillbtn` 그대로(안쪽 9·16, 13px)다.
 */
@Composable
internal fun StartPill(
    text: String,
    description: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    large: Boolean = false,
    leadingIcon: String? = null,
) {
    Row(
        Modifier
            .clip(CircleShape)
            .background(if (enabled) GTheme.colors.ink else GTheme.colors.disabledButton)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = description }
            .padding(horizontal = if (large) 16.dp else 13.dp, vertical = if (large) 9.dp else 7.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) GIcon(leadingIcon, null, tint = GTheme.colors.surface, size = 14.dp)
        GText(text, style = tabText(if (large) 13f else 12.5f, FontWeight.Bold), color = GTheme.colors.surface, maxLines = 1)
        if (leadingIcon == null) PlayTriangle(GTheme.colors.surface)
    }
}

/** `playT`: 10×12 채운 재생 삼각형(`M1 1l8 5-8 5z`) */
@Composable
internal fun PlayTriangle(
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier.size(width = 10.dp, height = 12.dp)) {
        val unitX = size.width / PLAY_W
        val unitY = size.height / PLAY_H
        val path =
            Path().apply {
                moveTo(1f * unitX, 1f * unitY)
                lineTo(9f * unitX, 6f * unitY)
                lineTo(1f * unitX, 11f * unitY)
                close()
            }
        drawPath(path, color)
    }
}

private const val PLAY_W = 10f
private const val PLAY_H = 12f

/** `.fbtn`: 흰 알약, 안쪽 1px #DDE3EA, 높이 40·14px 600(작게는 38·13px), 앞에 더하기 아이콘 */
@Composable
internal fun FButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    small: Boolean = false,
    enabled: Boolean = true,
    icon: String? = "plus",
) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = if (small) 38.dp else 40.dp)
            .clip(CircleShape)
            .background(GTheme.colors.surface)
            .border(1.dp, FBTN_BORDER, CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val color = if (enabled) GTheme.colors.text else GTheme.colors.muted
        if (icon != null) GIcon(icon, null, tint = color, size = if (small) 15.dp else 16.dp)
        GText(text, style = tabText(if (small) 13f else 14f, FontWeight.SemiBold), color = color, maxLines = 1)
    }
}

/** 시트 머리: 꾸기 `f-q` 52와 17px 700 제목, 아래 `.t4` 설명(또는 [label] 위 작은 글자) */
@Composable
internal fun SheetKkugiHeader(
    title: String,
    subtitle: String? = null,
    label: String? = null,
    pose: String = "f-q",
) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        GCharacter(pose, Modifier.size(52.dp), contentDescription = null)
        Column(Modifier.weight(1f)) {
            if (label != null) GText(label, style = tabText(12f, FontWeight.Medium), color = GTheme.colors.muted)
            GText(title, Modifier.semantics { heading() }, style = tabText(17f, FontWeight.Bold))
            if (subtitle != null) GText(subtitle, style = t4(), color = GTheme.colors.muted)
        }
    }
}

/** 시트 제목 17px 700 */
@Composable
internal fun SheetTitle(text: String) {
    GText(text, Modifier.semantics { heading() }, style = tabText(17f, FontWeight.Bold))
}

/** `.lv`: 높이 44, 13.5px, 위 줄과 1px #E9ECEF로 나뉜다. [divider]가 false면 첫 줄이다 */
@Composable
internal fun LvRow(
    divider: Boolean,
    content: @Composable RowScope.() -> Unit,
) {
    Column {
        if (divider) Spacer(Modifier.fillMaxWidth().heightIn(min = 1.dp).background(GTheme.colors.line))
        Row(
            Modifier.fillMaxWidth().heightIn(min = 44.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

/** 빨간 글자 단추(`color:#E5484D;font-weight:600;font-size:13px`) */
@Composable
internal fun TextAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = DANGER_TEXT,
) {
    GText(
        text,
        modifier.clickable(role = Role.Button, onClick = onClick).padding(vertical = 4.dp),
        style = tabText(13f, FontWeight.SemiBold),
        color = color,
        maxLines = 1,
    )
}

/** 시트 안 회색 요약 칸 `#F5F7FA` */
internal val SHEET_BOX = Color(0xFFF5F7FA)

/** `RED` #E5484D */
internal val DANGER_TEXT = Color(0xFFE5484D)

/** `닫기` 글자 #495057 */
internal val CLOSE_TEXT = Color(0xFF495057)

/** `.fbtn` 테두리 #DDE3EA */
internal val FBTN_BORDER = Color(0xFFDDE3EA)

/** v3 `.card` 모서리 18 */
internal val CARD_RADIUS = 18.dp
