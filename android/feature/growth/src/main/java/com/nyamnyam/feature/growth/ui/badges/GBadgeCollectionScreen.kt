package com.nyamnyam.feature.growth.ui.badges

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GCallout
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme

/** 한 줄에 놓는 배지 수. 시안 G와 G 이관 전 우리 화면이 모두 네 칸이다 */
private const val COLUMNS = 4

/** 네 칸 격자라 칸이 좁다. 설명은 세 줄까지만 보인다 */
private const val DESCRIPTION_MAX_LINES = 3

// 첫 기록에서 시작해 연속 성과와 누적 성과 순서로 읽도록 서버의 묶음 순서와 분리한다.
private val SECTION_ORDER = listOf("FIRST_RECORD", "STREAK_DAYS", "STREAK_WEEKS", "VOLUME_KG", "PROTEIN_G")

/**
 * 배지 모음(G2). 서버가 정한 이름·획득일·조건을 그대로 그린다.
 *
 * 조건 종류에 따라 스트릭은 불꽃, 첫 기록은 트로피로 그린다.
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
            .padding(start = GTheme.spacing.gutter, end = GTheme.spacing.gutter, bottom = GTheme.spacing.gutter),
        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
    ) {
        // 앱바에 heading을 걸면 뒤로가기 버튼이 제목에 합쳐져 따로 누를 수 없다(설계 결정 8 이탈)
        GAppBar(BadgeTexts.COLLECTION_TITLE, onBack = onBack, padHorizontal = false)
        val badges = uiState.badges
        if (badges == null) {
            if (uiState.hasError) GText("배지를 불러오지 못했어요.") else CircularProgressIndicator()
        } else {
            if (uiState.hasError) GCallout("최신 기록을 불러오지 못해 이전 값을 보여 드려요. 아래 다시 시도로 확인해 주세요.")
            GText(BadgeTexts.sectionTitle(earnedCount(badges)), Modifier.semantics { heading() }, style = GTheme.typography.section)
            if (badges.isEmpty()) GText(BadgeTexts.COLLECTION_EMPTY)
            badges
                .groupBy { it.conditionKind }
                .entries
                .sortedBy { (kind, _) ->
                    SECTION_ORDER.indexOf(kind).takeIf { it >= 0 } ?: SECTION_ORDER.size
                }.forEach { (conditionKind, group) ->
                    BadgeSection(conditionKind = conditionKind, group = group)
                }
            GText("배지는 이렇게 받아요", Modifier.semantics { heading() }, style = GTheme.typography.section)
            GCallout(BadgeTexts.COLLECTION_HINT)
        }
        // 새로고침 단추는 두지 않는다. 불러오기에 실패했을 때만 다시 시도를 보인다(S15P31E101-675)
        if (uiState.hasError) GButton("다시 시도", onRefresh, enabled = !uiState.isLoading)
    }
}

/** 묶음 하나. 제목과 받은 개수를 같은 줄에 두고 그 아래 네 칸 격자를 놓는다(설계 결정 4·5) */
@Composable
private fun BadgeSection(
    conditionKind: String,
    group: List<BadgeItem>,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        GText(sectionName(conditionKind), style = GTheme.typography.section, modifier = Modifier.weight(1f).semantics { heading() })
        GText("${earnedCount(group)} / ${group.size}", style = GTheme.typography.caption, color = GTheme.colors.muted)
    }
    group.chunked(COLUMNS).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small)) {
            row.forEach { badge ->
                BadgeCell(badge = badge, modifier = Modifier.weight(1f))
            }
            // 마지막 줄이 모자라면 빈 칸으로 채워 남은 배지가 가운데로 쏠리지 않게 한다
            repeat(COLUMNS - row.size) { Box(Modifier.weight(1f)) }
        }
    }
}

/** 배지 한 칸. 메달과 이름, 상태를 세로로 쌓는다 */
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
        GBadgeMedal(badge)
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
        // 깃털, 기린, 코끼리 같은 그림이 무슨 뜻인지 알 수 있게, 서버가 준 받는 방법 설명을 그대로 보여 준다(S15P31E101-704)
        if (badge.description.isNotBlank()) {
            GText(
                badge.description,
                style = GTheme.typography.caption,
                color = GTheme.colors.muted,
                maxLines = DESCRIPTION_MAX_LINES,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * 메달의 생김새를 가르는 값. 색과 아이콘을 고르는 판단을 그리는 코드와 떼어 두어 값으로 테스트한다.
 * 배지 모음과 획득 시트가 같은 값을 써서 두 화면의 메달이 어긋나지 않는다.
 */
internal enum class BadgeMedalKind {
    /** 아직 받지 못했다. 회색 바탕에 자물쇠다 */
    LOCKED,

    /** 받은 식단 스트릭 배지. 파란 불꽃이다 */
    DIET,

    /** 받은 운동 스트릭 배지. 분홍 불꽃이다 */
    WORKOUT,

    /** 받았지만 스트릭 묶음이 아니다. 트로피다 */
    RECORD,
}

/** [badge]를 어떤 메달로 그릴지 고른다(S15P31E101-469 설계 결정 1~3) */
internal fun medalKindOf(badge: BadgeItem): BadgeMedalKind =
    when {
        !badge.earned -> BadgeMedalKind.LOCKED
        badge.conditionKind == "STREAK_DAYS" -> BadgeMedalKind.DIET
        badge.conditionKind == "STREAK_WEEKS" -> BadgeMedalKind.WORKOUT
        // 누적 성과는 연속 달성의 불꽃 대신 트로피를 쓴다. 코드별 그림이 있으면 그림이 먼저 보인다.
        else -> BadgeMedalKind.RECORD
    }

private fun sectionName(conditionKind: String): String =
    when (conditionKind) {
        "STREAK_DAYS" -> "식단 스트릭"
        "STREAK_WEEKS" -> "운동 스트릭"
        "FIRST_RECORD" -> "첫 기록"
        "VOLUME_KG" -> "운동 볼륨"
        "PROTEIN_G" -> "단백질"
        else -> "기록 배지"
    }
