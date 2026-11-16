package com.nyamnyam.feature.growth.ui.badges

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GSheet
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme

/** 상세 시트의 메달 지름. 시안의 큰 메달 크기다 */
private val DETAIL_MEDAL_SIZE = 128.dp

/** 진행 막대 높이 */
private val PROGRESS_HEIGHT = 8.dp

/**
 * 배지 모음에서 칸을 눌렀을 때 뜨는 상세 시트(S15P31E101-730).
 *
 * 좁은 칸에서 빠진 받는 조건을 여기서 보여 준다. 받은 배지는 서버 설명과 받은 날을, 못 받은 배지는 받는 방법과 남은 양을 보인다.
 * 못 받은 배지는 칸과 같이 자물쇠로 그린다. 그림을 미리 보이지 않는다.
 *
 * @param next 같은 묶음에서 다음으로 받을 배지. 받은 배지에서만 한 줄로 알린다
 */
@Composable
internal fun BadgeDetailSheet(
    badge: BadgeItem,
    next: BadgeItem?,
    onDismiss: () -> Unit,
) {
    GSheet(onDismiss = onDismiss) {
        GBadgeMedal(
            badge,
            Modifier.size(DETAIL_MEDAL_SIZE).align(Alignment.CenterHorizontally),
            maxSize = DETAIL_MEDAL_SIZE,
        )
        val (chipBackground, chipInk) = chipColors(badge.conditionKind)
        GText(
            BadgeTexts.sectionName(badge.conditionKind),
            style = GTheme.typography.chip,
            color = chipInk,
            modifier =
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .background(chipBackground, RoundedCornerShape(GTheme.radius.chip))
                    .padding(horizontal = GTheme.spacing.small, vertical = GTheme.spacing.tiny),
        )
        GText(
            badge.name,
            style = GTheme.typography.sheetTitle,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        BadgeTexts.condition(badge).takeIf { it.isNotBlank() }?.let {
            GText(it, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
        progressOf(badge)?.let { Progress(it, chipInk) }
        GText(
            BadgeTexts.detailStatus(badge),
            style = GTheme.typography.caption,
            color = GTheme.colors.muted,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        if (badge.earned && next != null) {
            GText(
                BadgeTexts.detailNext(next),
                style = GTheme.typography.caption,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .background(GTheme.colors.background, RoundedCornerShape(GTheme.radius.chip))
                        .padding(GTheme.spacing.small),
            )
        }
        GButton(BadgeTexts.SHEET_CONFIRM, onClick = { dismiss() }, modifier = Modifier.fillMaxWidth())
    }
}

/** 스트릭처럼 남은 양을 아는 못 받은 배지만 진행 정도를 0~1로 돌려준다 */
internal fun progressOf(badge: BadgeItem): Float? {
    val remaining = badge.remaining ?: return null
    if (badge.earned || badge.threshold <= 0) return null
    return ((badge.threshold - remaining).toFloat() / badge.threshold).coerceIn(0f, 1f)
}

/** 진행 막대. 아래 상태 줄이 같은 내용을 글로 읽어 주므로 화면 읽기에서는 뺀다 */
@Composable
private fun Progress(
    fraction: Float,
    color: Color,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(PROGRESS_HEIGHT)
            .background(GTheme.colors.line, RoundedCornerShape(PROGRESS_HEIGHT))
            .clearAndSetSemantics {},
    ) {
        Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(color, RoundedCornerShape(PROGRESS_HEIGHT)))
    }
}

/** 묶음 칩 색. 메달과 같은 묶음 색을 쓴다. 식단 스트릭은 파랑, 운동 스트릭은 분홍, 나머지는 트로피 색이다 */
@Composable
private fun chipColors(conditionKind: String): Pair<Color, Color> =
    when (conditionKind) {
        "STREAK_DAYS" -> GTheme.colors.primarySoft to GTheme.colors.primaryInk
        "STREAK_WEEKS" -> GTheme.colors.pinkSoft to GTheme.colors.pink
        else -> GTheme.colors.trophySoft to GTheme.colors.trophyInk
    }
