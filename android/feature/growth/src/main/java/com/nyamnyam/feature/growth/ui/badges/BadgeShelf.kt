package com.nyamnyam.feature.growth.ui.badges

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme

/** 선반 한 줄에 놓는 메달 수 */
internal const val SHELF_SIZE = 5

/**
 * 선반에 놓을 뱃지를 고른다(S15P31E101-624 D6). 받은 뱃지를 최근에 받은 순서로 먼저 놓고,
 * 남는 칸은 묶음마다 다음에 받을 뱃지, 그다음 나머지로 채운다. 받은 것이 없어도 무엇을 모을 수 있는지 보이게 하려는 것이다.
 */
internal fun List<BadgeItem>.shelf(size: Int = SHELF_SIZE): List<BadgeItem> {
    val earned = filter { it.earned }.sortedByDescending { it.earnedOn }
    val locked = filter { !it.earned }
    val next = locked.distinctBy { it.category }
    return (earned + next + (locked - next.toSet())).take(size)
}

/**
 * 마이 화면에 꽂는 뱃지 선반. 받은 수와 메달 한 줄을 보이고, 카드 전체가 뱃지 모음으로 간다.
 * 뱃지를 읽지 못했거나 서버가 뱃지를 주지 않으면 제목 줄만 남는다. 그래도 뱃지 모음으로는 갈 수 있다.
 * 메달 이름은 쓰지 않는다. 이름과 조건은 뱃지 모음이 보인다.
 * 꽂는 화면이 잠겨 있으면([enabled]가 거짓) 눌리지 않는다. 마이 화면은 로그아웃 중이거나 로그인으로 떠나는 중에 다른 줄을 잠근다(리뷰 F2).
 * 한 줄에 다 놓지 못하면 마지막 칸에 남은 수를 쓰고 제목 줄에 "받은 수/전체"를 쓴다. 메달 다섯 개만 보이면 전체가 다섯 개로 읽혔다(S15P31E101-624 D9)
 */
@Composable
internal fun BadgeShelf(
    uiState: BadgeShelfUiState,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val total = uiState.badges.size
    val overflow = total > SHELF_SIZE
    val shelf = uiState.badges.shelf(if (overflow) SHELF_SIZE - 1 else SHELF_SIZE)
    val earned = earnedCount(uiState.badges)
    GCard(modifier.fillMaxWidth(), onClick = onOpen.takeIf { enabled }) {
        Row(horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.tiny), verticalAlignment = Alignment.CenterVertically) {
            GText(BadgeTexts.shelfTitle(earned), Modifier.weight(1f), style = GTheme.typography.button)
            if (total > 0) GText(BadgeTexts.shelfCount(earned, total), color = GTheme.colors.muted, style = GTheme.typography.label)
            GIcon("chev", null, tint = GTheme.colors.muted)
        }
        if (shelf.isNotEmpty()) {
            Row(
                // 메달은 대체 텍스트가 없는 그림이라 하나씩 읽히지 않는다. 줄이 전체 수를 읽고, 제목이 받은 수를 읽는다
                Modifier.fillMaxWidth().semantics { contentDescription = BadgeTexts.shelfSpoken(total) },
                horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                shelf.forEach { badge ->
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { GBadgeMedal(badge) }
                }
                if (overflow) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        val more = total - shelf.size
                        GText(
                            BadgeTexts.shelfMore(more),
                            Modifier.semantics { contentDescription = BadgeTexts.shelfMoreSpoken(more) },
                            color = GTheme.colors.muted,
                            style = GTheme.typography.button,
                        )
                    }
                } else {
                    repeat(SHELF_SIZE - shelf.size) { Box(Modifier.weight(1f)) }
                }
            }
        }
    }
}
