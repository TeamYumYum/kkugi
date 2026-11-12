package com.nyamnyam.feature.growth.ui.badges

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GBadgeArt
import com.nyamnyam.designsystem.g.GFlame
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.icon.KkugiIcon
import com.nyamnyam.designsystem.icon.KkugiIcons

/** 메달 원 지름. 쓰는 쪽이 칸 너비를 맞출 때도 이 값을 본다(S15P31E101-302 리뷰 F3) */
internal val G_BADGE_MEDAL_SIZE = 62.dp

/** 뱃지 모음과 스트릭 상세가 같은 크기와 색의 메달을 쓴다. */
@Composable
internal fun GBadgeMedal(
    badge: BadgeItem,
    modifier: Modifier = Modifier,
) {
    val kind = medalKindOf(badge)
    Box(
        // 성장 길은 한 줄에 서버 뱃지를 모두 놓는다. 고정 크기면 넘치므로 칸이 좁으면 원 비율로 줄인다(S15P31E101-504)
        modifier.widthIn(max = G_BADGE_MEDAL_SIZE).aspectRatio(1f).background(medalBackground(kind), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        MedalMark(badge = badge, kind = kind)
    }
}

/**
 * 받은 뱃지의 표식.
 *
 * 뱃지마다 그림이 있으면 그것을 먼저 쓴다(S15P31E101-636). 같은 묶음 안에서도 3일과 100일이 달라 보인다.
 * 그림이 없는 code는 묶음 기본 메달로 떨어진다. 스트릭은 불꽃, 첫 기록은 트로피다.
 * 잠긴 뱃지는 code와 상관없이 자물쇠 하나를 쓴다. 못 받은 뱃지를 미리 보이면 기대가 꺾인다.
 */
@Composable
private fun MedalMark(
    badge: BadgeItem,
    kind: BadgeMedalKind,
) {
    val locked = kind == BadgeMedalKind.LOCKED
    if (GBadgeArt(badge.code, Modifier.fillMaxSize(), locked = locked)) {
        return
    }
    when (kind) {
        BadgeMedalKind.LOCKED -> GIcon("lock", contentDescription = null, tint = GTheme.colors.disabled)
        BadgeMedalKind.DIET -> GFlame(color = GTheme.colors.primary)
        BadgeMedalKind.WORKOUT -> GFlame(color = GTheme.colors.pink)
        BadgeMedalKind.PR -> KkugiIcon(KkugiIcons.starFill, contentDescription = null, tint = GTheme.colors.trophyInk)
        BadgeMedalKind.RECORD -> GIcon("trophy", contentDescription = null, tint = GTheme.colors.trophyInk)
    }
}

/** 메달 바탕. 받지 못했으면 회색이고, 받았으면 묶음 색이다 */
@Composable
private fun medalBackground(kind: BadgeMedalKind): Color =
    when (kind) {
        BadgeMedalKind.LOCKED -> GTheme.colors.line
        BadgeMedalKind.DIET -> GTheme.colors.primarySoft
        BadgeMedalKind.WORKOUT -> GTheme.colors.pinkSoft
        BadgeMedalKind.PR -> GTheme.colors.trophySoft
        BadgeMedalKind.RECORD -> GTheme.colors.trophySoft
    }
