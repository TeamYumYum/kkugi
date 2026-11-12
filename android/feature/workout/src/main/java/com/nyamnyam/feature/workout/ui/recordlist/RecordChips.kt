package com.nyamnyam.feature.workout.ui.recordlist

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState

// 기록 목록·상세·완료·운동별 기록이 함께 쓰는 작은 표시(화면 설계 2 W8′·W9′·W10′a·W53-W57).
// 시안의 색 중 G 토큰에 없는 값만 여기에 둔다

/** `.card.old` 지난 주 카드, 건너뛴 종목 카드 #EDF0F4 */
internal val RecordOldCard = Color(0xFFEDF0F4)

/** W8′ 수치 칸·회색 줄 #F5F7FA */
internal val RecordSoftFill = Color(0xFFF5F7FA)

/** `.kchip.under`·전송 대기 칩 바탕 #E9ECEF */
internal val RecordChipGray = Color(0xFFE9ECEF)

/** 건너뛴 칩 바탕 #E2E6EB */
internal val RecordChipSkipped = Color(0xFFE2E6EB)

/** 확인 필요 글자 #C2476A */
internal val RecordPinkInk = Color(0xFFC2476A)

/** 확인 필요 카드 테두리 #FFD0DC */
internal val RecordPinkLine = Color(0xFFFFD0DC)

/** 확인 필요 카드 바탕 #FFF1F4 */
internal val RecordPinkFill = Color(0xFFFFF1F4)

/** 흐린 글자 #ADB5BD */
internal val RecordFaint = Color(0xFFADB5BD)

/** 더 흐린 글자 #C5CCD3 */
internal val RecordFainter = Color(0xFFC5CCD3)

/** 반영 줄 테두리 #DDE3EA */
internal val RecordOutline = Color(0xFFDDE3EA)

/** `.pr` 글자 #B5740A */
internal val RecordTrophyInk = Color(0xFFB5740A)

/**
 * G 아이콘 묶음에 없는 시안 아이콘(`ii()`): 구름 올리기(up), 느낌표(alert), 건너뛰기(skip), 시계(wait).
 * 24 격자의 선 아이콘이며 [stroke]는 시안의 선 굵기다
 */
@Composable
internal fun RecordLineIcon(
    name: String,
    tint: Color,
    size: Dp,
    stroke: Float = 2f,
) {
    val vector =
        remember(name, stroke) {
            ImageVector
                .Builder(name, 24.dp, 24.dp, 24f, 24f)
                .apply {
                    LINE_ICONS.getValue(name).forEach { path ->
                        addPath(
                            PathParser().parsePathString(path).toNodes(),
                            stroke = SolidColor(Color.Black),
                            strokeLineWidth = stroke,
                            strokeLineCap = StrokeCap.Round,
                            strokeLineJoin = StrokeJoin.Round,
                        )
                    }
                }.build()
        }
    Image(vector, null, Modifier.size(size), colorFilter = ColorFilter.tint(tint))
}

private val LINE_ICONS =
    mapOf(
        "up" to
            listOf(
                "M7 18a4.5 4.5 0 0 1-.6-8.96A6 6 0 0 1 18 9.5a4 4 0 0 1-.5 8.5",
                "M12 13v7M9.5 15.5L12 13l2.5 2.5",
            ),
        "alert" to listOf("M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18z", "M12 7.5v5.5M12 16.5v.01"),
        "wait" to listOf("M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18z", "M12 7v5l3 2"),
        "skip" to listOf("M6 5l8 7-8 7z", "M18 5v14"),
    )

/**
 * 전송 상태 칩(D42, 시안 `stc()`): 아이콘 12와 11px 600 글자, 알약 모양.
 * 전송 대기(회색, 구름), 전송 중(파랑, 회전 화살표), 저장됨(파랑, 체크), 확인 필요(분홍, 느낌표)다.
 * 색만으로 구분하지 않도록 글자를 함께 둔다
 */
@Composable
internal fun RecordStatusChip(
    state: WorkoutSessionState,
    modifier: Modifier = Modifier,
) {
    val colors = GTheme.colors
    val (text, ink, fill) =
        when (state) {
            WorkoutSessionState.UPLOADING -> Triple(R.string.record_state_uploading, colors.primaryInk, colors.primarySoft)
            WorkoutSessionState.SAVED -> Triple(R.string.w_record_state_saved, colors.primaryInk, colors.primarySoft)
            WorkoutSessionState.NEEDS_ATTENTION -> Triple(R.string.record_state_needs_attention, RecordPinkInk, colors.pinkSoft)
            // 진행 중 세션은 기록 목록에 오지 않는다
            WorkoutSessionState.PENDING_UPLOAD, WorkoutSessionState.IN_PROGRESS ->
                Triple(R.string.record_state_pending, colors.subtleText, RecordChipGray)
        }
    val label = stringResource(text)
    Row(
        modifier
            .clearAndSetSemantics { contentDescription = label }
            .background(fill, CircleShape)
            .padding(start = 6.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (state) {
            WorkoutSessionState.UPLOADING -> GIcon("sync", null, tint = ink, size = 12.dp)
            WorkoutSessionState.SAVED -> GIcon("check", null, tint = ink, size = 12.dp)
            WorkoutSessionState.NEEDS_ATTENTION -> RecordLineIcon("alert", ink, 12.dp, stroke = 2.4f)
            WorkoutSessionState.PENDING_UPLOAD, WorkoutSessionState.IN_PROGRESS -> RecordLineIcon("up", ink, 12.dp, stroke = 2.4f)
        }
        GText(label, style = GTheme.typography.caption.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold), color = ink, maxLines = 1)
    }
}

/** `.pr`: 트로피 11과 "새 기록". 노란 알약이다(시안 `prB`) */
@Composable
internal fun RecordNewPill(modifier: Modifier = Modifier) {
    Row(
        modifier.background(GTheme.colors.trophySoft, CircleShape).padding(horizontal = 7.dp, vertical = 1.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GIcon("trophy", null, tint = RecordTrophyInk, size = 11.dp)
        GText(
            stringResource(R.string.record_new_record),
            style = GTheme.typography.caption.copy(fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold),
            color = RecordTrophyInk,
            maxLines = 1,
        )
    }
}

/** `.kchip.under`: 회색 알약의 10.5px 600 글자. 부분 수행과 건너뜀에 쓴다 */
@Composable
internal fun RecordGrayPill(
    text: String,
    modifier: Modifier = Modifier,
    fill: Color = RecordChipGray,
) {
    GText(
        text,
        modifier.background(fill, CircleShape).padding(horizontal = 7.dp, vertical = 1.dp),
        style = GTheme.typography.caption.copy(fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold),
        color = GTheme.colors.subtleText,
        maxLines = 1,
    )
}
