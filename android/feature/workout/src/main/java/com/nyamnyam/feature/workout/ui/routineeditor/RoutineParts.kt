package com.nyamnyam.feature.workout.ui.routineeditor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GCssShadow
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.gCssShadow
import com.nyamnyam.designsystem.g.gNum

/*
 * 내 루틴(W18~W20, W22c)과 루틴 편집(W3′, W21)이 함께 쓰는 시안 조각. 디자인 시스템에 없는 아이콘(복사, ⋯, 채운 재생 삼각형)과
 * `.lv` 줄, `.sec` 머리, `.ftoast` 알림을 이 패키지 안에서 그린다. 시안 px 숫자를 그대로 dp로 쓴다(GTheme이 1.2배로 키운다).
 */

/** 시안 `.lv` 글자 13.5px */
internal val LV_TEXT_SIZE = 13.5.sp

/** `.vd` 세로 구분선 #DDE3EA */
internal val DividerTint = Color(0xFFDDE3EA)

/** 흐린 칸(오프라인, `opacity:.55`) */
internal const val DIMMED_ALPHA = 0.55f

private fun strokeIcon(
    name: String,
    vararg paths: String,
): ImageVector =
    ImageVector
        .Builder(name, 24.dp, 24.dp, 24f, 24f)
        .apply {
            paths.forEach { path ->
                addPath(
                    PathParser().parsePathString(path).toNodes(),
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = 2f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()

private fun fillIcon(
    name: String,
    width: Float,
    height: Float,
    path: String,
): ImageVector =
    ImageVector
        .Builder(name, width.dp, height.dp, width, height)
        .apply { addPath(PathParser().parsePathString(path).toNodes(), fill = SolidColor(Color.Black)) }
        .build()

/** 시안 `I.copy`: 겹친 두 사각형 */
internal val CopyIcon: ImageVector =
    strokeIcon(
        "copy",
        "M11 8h6a3 3 0 0 1 3 3v6a3 3 0 0 1-3 3h-6a3 3 0 0 1-3-3v-6a3 3 0 0 1 3-3z",
        "M16 8V6a2 2 0 0 0-2-2H6a2 2 0 0 0-2 2v8a2 2 0 0 0 2 2h2",
    )

/** 시안 `I.dots`: 가로 점 셋 */
internal val DotsIcon: ImageVector =
    fillIcon(
        "dots",
        24f,
        24f,
        "M3.1 12a1.9 1.9 0 1 0 3.8 0a1.9 1.9 0 1 0-3.8 0z M10.1 12a1.9 1.9 0 1 0 3.8 0a1.9 1.9 0 1 0-3.8 0z " +
            "M17.1 12a1.9 1.9 0 1 0 3.8 0a1.9 1.9 0 1 0-3.8 0z",
    )

/** 시안 `playT`: 10×12 채운 삼각형 */
internal val PlayIcon: ImageVector = fillIcon("play", 10f, 12f, "M1 1l8 5-8 5z")

@Composable
internal fun VectorIcon(
    icon: ImageVector,
    tint: Color,
    size: Dp,
    modifier: Modifier = Modifier,
    height: Dp = size,
) {
    Icon(icon, null, modifier.size(size, height), tint = tint)
}

/** `.card` 안의 `.lv` 줄 묶음. 좌우 14, 구분선은 줄이 그린다 */
@Composable
internal fun LvCard(
    modifier: Modifier = Modifier,
    dimmed: Boolean = false,
    content: @Composable () -> Unit,
) {
    GCard(
        modifier.fillMaxWidth().then(if (dimmed) Modifier.alpha(DIMMED_ALPHA) else Modifier),
        contentPadding = PaddingValues(horizontal = 14.dp),
        verticalSpacing = 0.dp,
    ) { content() }
}

/** `.lv`: 높이 [height], 간격 10, 13.5px. 위 줄과의 구분선은 [divided]일 때 그린다 */
@Composable
internal fun LvLine(
    divided: Boolean,
    onClick: (() -> Unit)?,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    height: Dp = 44.dp,
    onClickLabel: String? = null,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.spacedBy(10.dp),
    content: @Composable RowScope.() -> Unit,
) {
    val line = GTheme.colors.line
    Row(
        modifier
            .fillMaxWidth()
            .drawBehind { if (divided) drawRect(line, Offset.Zero, Size(size.width, 1.dp.toPx())) }
            .then(
                if (onClick != null) {
                    Modifier.clickable(enabled = enabled, role = Role.Button, onClickLabel = onClickLabel, onClick = onClick)
                } else {
                    Modifier
                },
            ).heightIn(min = height)
            .padding(vertical = 4.dp),
        horizontalArrangement = horizontalArrangement,
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** 시안 `chevG`: 13 크기 #ADB5BD 꺾쇠 */
@Composable
internal fun ChevronG() {
    GIcon("chev", null, tint = GTheme.colors.disabled, size = 13.dp)
}

/** `.lv .vd`: 1.5×14 세로 구분선 */
@Composable
internal fun ValueDivider() {
    Box(Modifier.size(1.5.dp, 14.dp).background(DividerTint, RoundedCornerShape(1.dp)))
}

/**
 * `.lv`의 "이름 | 값 >" 줄(일정, 세트 사이 휴식). [note]는 이름 옆의 흐린 설명(`이 종목만`)이다.
 * [muteValue]면 값을 굵게 하지 않고 흐리게 둔다(값이 없을 때)
 */
@Composable
internal fun LvValueRow(
    label: String,
    value: String,
    onClick: (() -> Unit)?,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    note: String? = null,
    muteValue: Boolean = false,
) {
    val colors = GTheme.colors
    LvLine(divided = false, onClick = onClick, enabled = enabled, modifier = modifier) {
        GText(label, style = GTheme.typography.body.copy(fontSize = LV_TEXT_SIZE))
        if (note != null) GText(note, style = t4Style(), color = colors.muted)
        Spacer(Modifier.weight(1f))
        if (!muteValue) ValueDivider()
        GText(
            value,
            style =
                if (muteValue) {
                    t4Style().copy(fontSize = 12.5.sp)
                } else {
                    GTheme.typography.body.copy(fontSize = LV_TEXT_SIZE, fontWeight = FontWeight.Bold)
                },
            color = if (muteValue) colors.muted else colors.text,
            maxLines = 1,
        )
        if (onClick != null) ChevronG()
    }
}

/** 시안 `.t4`: 11.5px 400 #868E96 */
@Composable
internal fun t4Style() = GTheme.typography.caption.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Normal)

/**
 * `sec(no, t, right)`: 번호 칩(10.5px 800 진한 파랑, 연한 파랑 바탕, 모서리 7), 제목 14.5px 700, 오른쪽 [trailing].
 * [GNumberedHeading][com.nyamnyam.designsystem.g.GNumberedHeading]과 같고 오른쪽에 글자 대신 아무것이나 둘 수 있다
 */
@Composable
internal fun SecHeading(
    number: String,
    title: String,
    modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.semantics(mergeDescendants = true) { heading() },
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GText(
                number,
                Modifier
                    .background(GTheme.colors.primarySoft, RoundedCornerShape(7.dp))
                    .padding(horizontal = 6.dp, vertical = 1.dp),
                style =
                    GTheme.typography.caption
                        .copy(fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold)
                        .gNum(),
                color = GTheme.colors.primaryInk,
                maxLines = 1,
            )
            GText(title, style = GTheme.typography.body.copy(fontSize = 14.5.sp, fontWeight = FontWeight.Bold))
        }
        Spacer(Modifier.weight(1f))
        trailing?.invoke()
    }
}

/** `kwc(t)`: 10.5px 600 알약 칩(연한 파랑 바탕, 진한 파랑 글자, 안쪽 1·7) */
@Composable
internal fun KindChip(text: String) {
    GText(
        text,
        Modifier
            .background(GTheme.colors.primarySoft, RoundedCornerShape(999.dp))
            .padding(horizontal = 7.dp, vertical = 1.dp),
        style = GTheme.typography.caption.copy(fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold),
        color = GTheme.colors.primaryInk,
        maxLines = 1,
    )
}

/** `startPill()`: 잉크 알약 "시작 ▶"(안쪽 7·13, 12.5px 700, 간격 6) */
@Composable
internal fun StartPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = GTheme.colors
    Row(
        modifier
            .clip(RoundedCornerShape(999.dp))
            .background(colors.ink)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GText(text, style = GTheme.typography.chip.copy(fontWeight = FontWeight.Bold), color = colors.surface, maxLines = 1)
        VectorIcon(PlayIcon, colors.surface, 10.dp, height = 12.dp)
    }
}

/**
 * `.ftoast`: 흰 바탕, 모서리 14, 안쪽 10·14, 그림자. 앞의 `.fck`는 18 원이다. [error]면 빨간 원에 x, 아니면 진한 파랑 원에 체크다.
 * [body]는 둘째 줄(11.5~12px 흐림)이다. [actionLabel]은 오른쪽 진한 파랑 글자 단추다(되돌리기).
 */
@Composable
internal fun RoutineToast(
    title: String,
    modifier: Modifier = Modifier,
    body: String? = null,
    error: Boolean = false,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
    onClick: (() -> Unit)? = null,
) {
    val colors = GTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier
            .fillMaxWidth()
            .toastShadow(shape)
            .clip(shape)
            .background(colors.surface)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = 40.dp)
            .padding(horizontal = 14.dp, vertical = if (body != null) 10.dp else 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = if (body != null) Alignment.Top else Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .padding(top = if (body != null) 1.dp else 0.dp)
                .size(18.dp)
                .background(if (error) colors.danger else colors.primaryInk, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            GIcon(if (error) "x" else "check", null, tint = colors.surface, size = if (error) 11.dp else 12.dp)
        }
        Column(Modifier.weight(1f)) {
            GText(
                title,
                style = GTheme.typography.chip.copy(fontWeight = if (body != null) FontWeight.SemiBold else FontWeight.Medium),
            )
            if (body != null) GText(body, style = GTheme.typography.lbl.copy(fontWeight = FontWeight.Normal), color = colors.muted)
        }
        if (actionLabel != null) {
            GText(
                actionLabel,
                Modifier.clickable(role = Role.Button, onClick = onAction).padding(horizontal = 4.dp, vertical = 2.dp),
                style = GTheme.typography.chip.copy(fontWeight = FontWeight.Bold),
                color = colors.primaryInk,
            )
        }
    }
}

/** `.ftoast` 그림자 `0 8px 20px -8px rgba(40,80,120,.35)`와 `0 1px 3px rgba(31,35,40,.08)` */
private fun Modifier.toastShadow(shape: RoundedCornerShape): Modifier =
    gCssShadow(shape, GCssShadow(y = 8.dp, blur = 20.dp, spread = (-8).dp, color = Color(0x59285078)))
        .gCssShadow(shape, GCssShadow(y = 1.dp, blur = 3.dp, color = Color(0x141F2328)))

/** 32×32 둥근 사각 아이콘 단추(세트 복사, ⋯ 메뉴) */
@Composable
internal fun SquareIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    background: Color,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    iconSize: Dp = 15.dp,
    circle: Boolean = false,
    enabled: Boolean = true,
) {
    val shape = if (circle) CircleShape else RoundedCornerShape(10.dp)
    Box(
        modifier
            .size(size)
            .clip(shape)
            .background(background)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = null, onClick = onClick)
            .semantics(mergeDescendants = true) { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        VectorIcon(icon, tint, iconSize)
    }
}

/** 아래 단추 줄 위로 내용이 가리지 않게 남기는 높이(`.foot` 12 + 52 + 26) */
internal val FOOT_SPACE = 96.dp

/** 시안 `.fbtn`: 흰 알약, 높이 40, 14px 600, 안쪽 1 #DDE3EA 테두리, 아이콘 16 */
@Composable
internal fun LineButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: String? = "plus",
) {
    val shape = RoundedCornerShape(999.dp)
    Row(
        modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(shape)
            .background(GTheme.colors.surface)
            .border(1.dp, DividerTint, shape)
            .clickable(role = Role.Button, onClick = onClick),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) GIcon(icon, null, size = 16.dp)
        GText(text, style = GTheme.typography.option.copy(fontWeight = FontWeight.SemiBold))
    }
}

/** 텍스트 칸의 고정 폭 자리(세트 표의 머리) */
@Composable
internal fun FixedText(
    text: String,
    width: Dp,
    modifier: Modifier = Modifier,
) {
    GText(
        text,
        modifier.width(width),
        style = t4Style(),
        color = GTheme.colors.muted,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        maxLines = 1,
    )
}
