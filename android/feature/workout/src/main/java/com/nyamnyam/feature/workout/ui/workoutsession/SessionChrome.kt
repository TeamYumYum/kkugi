package com.nyamnyam.feature.workout.ui.workoutsession

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.g.GIconButton
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.R

// 운동 진행 화면들이 함께 쓰는 시안 조각(시안 2판 `sHead`·`.fbtn`·`kwc()`·아이콘). G 디자인 시스템에 없는 것만 여기에 둔다

/** `.r2 .qbar i`·`ring()`·`kwc()`의 색 가운데 G 색 토큰에 없는 것 */
internal object SessionColors {
    /** W6′-1 휴식 고리의 바탕 #E3EDF8 */
    val restTrack = Color(0xFFE3EDF8)

    /** W6′-2 끝난 휴식 고리 #CFE3F8 */
    val restEnded = Color(0xFFCFE3F8)

    /** `chipPart` 글자 #B5740A. 바탕은 `trophySoft`(#FFF2DA)다 */
    val partialInk = Color(0xFFB5740A)

    /** C5′-1 범위 밖 입력칸 바탕 #FFF5F5와 안내 글자 #C92A2A */
    val errorSoft = Color(0xFFFFF5F5)
    val errorInk = Color(0xFFC92A2A)
}

/**
 * `sHead()`: 왼쪽 ⌄(24)는 화면만 접고 운동은 계속된다. 가운데는 13px 500 회색 글자, 오른쪽은 [action]이다(W5′-1).
 * 오른쪽이 비어도 제목이 가운데에 오도록 양쪽 폭을 맞춘다(`.nv` 1fr auto 1fr)
 */
@Composable
internal fun SessionNavBar(
    title: String,
    onCollapse: () -> Unit,
    action: (@Composable () -> Unit)? = null,
) {
    NavLayout(
        start = {
            GIconButton("down", stringResource(R.string.session_collapse), onCollapse, size = 24.dp)
        },
        title = {
            GText(
                title,
                style = GTheme.typography.body.copy(fontWeight = FontWeight.Medium),
                color = GTheme.colors.muted,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        end = { action?.invoke() ?: Spacer(Modifier.size(24.dp)) },
    )
}

/** `nav(BACK, 제목)`: 뒤로(22)와 15px 700 제목(W31) */
@Composable
internal fun SessionBackBar(
    title: String,
    onBack: () -> Unit,
) {
    NavLayout(
        start = { GIconButton("back", stringResource(R.string.session_nav_back), onBack) },
        title = {
            GText(title, style = GTheme.typography.appBar, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        end = { Spacer(Modifier.size(22.dp)) },
    )
}

@Composable
private fun NavLayout(
    start: @Composable () -> Unit,
    title: @Composable () -> Unit,
    end: @Composable () -> Unit,
) {
    Layout(
        modifier = Modifier.fillMaxWidth().heightIn(min = 32.dp),
        content = {
            Box { start() }
            Box { title() }
            Box { end() }
        },
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val left = measurables[0].measure(loose)
        val right = measurables[2].measure(loose)
        val side = maxOf(left.width, right.width)
        val width = constraints.maxWidth
        val middle = measurables[1].measure(loose.copy(maxWidth = (width - side * 2).coerceAtLeast(0)))
        val height = maxOf(constraints.minHeight, left.height, right.height, middle.height)
        layout(width, height) {
            left.place(0, (height - left.height) / 2)
            middle.place((width - middle.width) / 2, (height - middle.height) / 2)
            right.place(width - right.width, (height - right.height) / 2)
        }
    }
}

/**
 * `.fbtn`: 흰 바탕, 1px 테두리 #DDE3EA, 알약 모양의 작은 단추. "종목 목록"(높이 32, 좌우 11, 간격 4, 아이콘 14)과
 * 시트의 "건너뛰기"(높이 30, 좌우 10, 간격 3, 아이콘 13)가 쓴다
 */
@Composable
internal fun OutlinePillButton(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 32.dp,
    horizontalPadding: Dp = 11.dp,
    iconSize: Dp = 14.dp,
    gap: Dp = 4.dp,
) {
    val shape = RoundedCornerShape(999.dp)
    Row(
        modifier
            .heightIn(min = height)
            .background(GTheme.colors.surface, shape)
            .border(1.dp, GTheme.colors.outline, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = horizontalPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(gap),
    ) {
        Icon(icon, null, Modifier.size(iconSize), tint = GTheme.colors.text)
        GText(text, style = GTheme.typography.small.copy(fontWeight = FontWeight.SemiBold), maxLines = 1)
    }
}

/** `kwc()`: 10.5px 600 알약 표시. 완료(파랑), 부분 수행(주황), 건너뜀(회색), 지금·끝남(파랑) */
@Composable
internal fun StatusChip(
    text: String,
    background: Color,
    content: Color,
    modifier: Modifier = Modifier,
) {
    GText(
        text,
        modifier
            .background(background, RoundedCornerShape(999.dp))
            .padding(horizontal = 7.dp, vertical = 1.dp),
        style = GTheme.typography.small.copy(fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, lineHeight = 15.sp),
        color = content,
        maxLines = 1,
    )
}

/** 시안 아이콘 가운데 G 아이콘 묶음에 없는 것. 24 격자의 선 그림이다(`I.list`, `I.skip`, `I('del')`, `I('alert')`) */
internal object SessionIcons {
    val list: ImageVector
        @Composable get() =
            remember {
                strokeIcon(
                    "SessionList",
                    "M9 6h11M9 12h11M9 18h11",
                    "M4.5 5.4a0.6 0.6 0 1 0 0 1.2a0.6 0.6 0 1 0 0-1.2z",
                    "M4.5 11.4a0.6 0.6 0 1 0 0 1.2a0.6 0.6 0 1 0 0-1.2z",
                    "M4.5 17.4a0.6 0.6 0 1 0 0 1.2a0.6 0.6 0 1 0 0-1.2z",
                )
            }

    val skip: ImageVector
        @Composable get() = remember { strokeIcon("SessionSkip", "M6 5l8 7-8 7z", "M18 5v14") }

    val backspace: ImageVector
        @Composable get() = remember { strokeIcon("SessionBackspace", "M9 6h11v12H9l-6-6z", "M12.5 9.5l5 5M17.5 9.5l-5 5") }

    val alert: ImageVector
        @Composable get() =
            remember { strokeIcon("SessionAlert", "M12 3.5a8.5 8.5 0 1 0 0 17a8.5 8.5 0 1 0 0-17z", "M12 7.5v5.5M12 16.2v0.3") }
}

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

/** 받침이 있으면 [withFinal], 없으면 [withoutFinal]. 한글이 아닌 글자로 끝나면 받침이 없는 것으로 본다. 예: 벤치프레스를, 레그 컬을 */
internal fun String.particle(
    withFinal: String,
    withoutFinal: String,
): String {
    val last = trimEnd().lastOrNull() ?: return withoutFinal
    if (last !in '가'..'힣') return withoutFinal
    return if ((last - '가') % HANGUL_FINALS != 0) withFinal else withoutFinal
}

private const val HANGUL_FINALS = 28
