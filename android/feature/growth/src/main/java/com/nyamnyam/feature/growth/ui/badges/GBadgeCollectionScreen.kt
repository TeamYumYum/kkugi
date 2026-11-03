package com.nyamnyam.feature.growth.ui.badges

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GCallout
import com.nyamnyam.designsystem.g.GFlame
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme

/** 메달 원 지름. 시안 G의 G2 화면이 네 칸 격자에 62를 쓴다 */
private val G_MEDAL_SIZE = 62.dp

/** 한 줄에 놓는 뱃지 수. 시안 G와 G 이관 전 우리 화면이 모두 네 칸이다 */
private const val COLUMNS = 4

/**
 * 뱃지 모음(G2). 서버가 정한 이름·획득일·조건을 그대로 그린다.
 *
 * 메달은 묶음마다 색을 가른다. 식단은 파랑, 운동은 분홍, 그 밖은 트로피 금색이다(S15P31E101-469 설계 결정 1·3).
 * 획득 시트도 같은 규칙을 따라, 시트에서 본 메달과 여기서 보는 메달이 어긋나지 않게 한다.
 */
@Composable
fun GBadgeCollectionScreen(
    uiState: BadgeCollectionUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxSize()
            .background(GTheme.colors.background)
            .verticalScroll(rememberScrollState())
            .padding(GTheme.spacing.gutter),
        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
    ) {
        GAppBar("뱃지", onBack = onBack)
        // PR 뱃지는 종류가 보류라 아직 보여 주지 않는다(Q-GROWTH-07)
        val badges = uiState.badges?.filter { it.category != "PR" }
        if (badges == null) {
            if (uiState.hasError) GText("뱃지를 불러오지 못했어요.") else CircularProgressIndicator()
        } else {
            if (uiState.hasError) GCallout("최신 기록을 불러오지 못해 이전 값을 보여 드려요.")
            GText(BadgeTexts.sectionTitle(earnedCount(badges)), style = GTheme.typography.section)
            if (badges.isEmpty()) GText(BadgeTexts.COLLECTION_EMPTY)
            badges.groupBy { it.category }.forEach { (category, group) ->
                BadgeSection(category = category, group = group)
            }
            GCallout("기록을 쌓으면 뱃지를 받을 수 있어요. 받은 뱃지는 스트릭이 끊겨도 남아요.")
        }
        GButton(if (uiState.hasError) "다시 시도" else "새로고침", onRefresh, enabled = !uiState.isLoading)
    }
}

/** 묶음 하나. 제목과 받은 개수를 같은 줄에 두고 그 아래 네 칸 격자를 놓는다(설계 결정 4·5) */
@Composable
private fun BadgeSection(
    category: String,
    group: List<BadgeItem>,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        GText(sectionName(category), style = GTheme.typography.section, modifier = Modifier.weight(1f))
        GText("${earnedCount(group)} / ${group.size}", style = GTheme.typography.caption, color = GTheme.colors.muted)
    }
    group.chunked(COLUMNS).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small)) {
            row.forEach { badge ->
                BadgeCell(badge = badge, modifier = Modifier.weight(1f))
            }
            // 마지막 줄이 모자라면 빈 칸으로 채워 남은 뱃지가 가운데로 쏠리지 않게 한다
            repeat(COLUMNS - row.size) { Box(Modifier.weight(1f)) }
        }
    }
}

/** 뱃지 한 칸. 메달과 이름, 상태를 세로로 쌓는다 */
@Composable
private fun BadgeCell(
    badge: BadgeItem,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.clearAndSetSemantics { contentDescription = BadgeTexts.description(badge, withDate = true) },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.tiny),
    ) {
        val kind = medalKindOf(badge)
        Box(
            Modifier.size(G_MEDAL_SIZE).background(medalBackground(kind), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            MedalMark(kind = kind)
        }
        GText(
            badge.name,
            style = GTheme.typography.label,
            color = if (badge.earned) GTheme.colors.text else GTheme.colors.muted,
        )
        // 받은 날짜를 보여 준다. 서버가 준 값이고 G 이관 전 우리 화면도 날짜를 보여 줬다(리뷰 F1).
        // 네 칸 격자에서는 "10월 21일에 받았어요"가 두 줄로 접히므로 날짜만 적는다. 낭독은 아래 설명이 한 문장으로 한다
        GText(
            badge.earnedOn?.let { BadgeTexts.earnedOn(it) } ?: BadgeTexts.status(badge),
            style = GTheme.typography.caption,
            color = GTheme.colors.muted,
        )
    }
}

/**
 * 메달의 생김새를 가르는 값. 색과 아이콘을 고르는 판단을 그리는 코드와 떼어 두어 값으로 테스트한다.
 * 뱃지 모음과 획득 시트가 같은 값을 써서 두 화면의 메달이 어긋나지 않는다.
 */
internal enum class BadgeMedalKind {
    /** 아직 받지 못했다. 회색 바탕에 자물쇠다 */
    LOCKED,

    /** 받은 식단 스트릭 뱃지. 파란 불꽃이다 */
    DIET,

    /** 받은 운동 스트릭 뱃지. 분홍 불꽃이다 */
    WORKOUT,

    /** 받았지만 스트릭 묶음이 아니다. 트로피다 */
    RECORD,
}

/** [badge]를 어떤 메달로 그릴지 고른다(S15P31E101-469 설계 결정 1~3) */
internal fun medalKindOf(badge: BadgeItem): BadgeMedalKind =
    when {
        !badge.earned -> BadgeMedalKind.LOCKED
        badge.category == "DIET" -> BadgeMedalKind.DIET
        badge.category == "WORKOUT" -> BadgeMedalKind.WORKOUT
        else -> BadgeMedalKind.RECORD
    }

/** 받은 뱃지의 표식. 스트릭 묶음은 불꽃, 그 밖은 트로피다 */
@Composable
private fun MedalMark(kind: BadgeMedalKind) {
    when (kind) {
        BadgeMedalKind.LOCKED -> GIcon("lock", contentDescription = null, tint = GTheme.colors.disabled)
        BadgeMedalKind.DIET -> GFlame(color = GTheme.colors.primary)
        BadgeMedalKind.WORKOUT -> GFlame(color = GTheme.colors.pink)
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
        BadgeMedalKind.RECORD -> GTheme.colors.trophySoft
    }

private fun sectionName(category: String): String =
    when (category) {
        "DIET" -> "식단 스트릭"
        "WORKOUT" -> "운동 스트릭"
        else -> "기록 뱃지"
    }
