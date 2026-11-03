package com.nyamnyam.feature.growth.ui.growthhome

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GSheet
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.growth.ui.badges.BadgeItem
import com.nyamnyam.feature.growth.ui.badges.BadgeTexts

/** 꾸기와 그 뒤 후광의 지름(시안 G의 G1 화면) */
private val CELEBRATION_SIZE = 150.dp

/**
 * 뱃지 획득 바텀시트(REQ-GROWTH-08, S15P31E101-301). 받은 뒤 성장 길을 열면 한 번 뜬다.
 *
 * 받았다는 사실과 표시명·설명은 모두 서버가 정한 값을 그대로 보여 준다. 화면이 스트릭으로 추정하지 않는다(ADR-0016).
 * 시안 G의 G1 화면을 따라 메달 대신 꾸기를 띄운다. 뱃지 모음(G2)은 메달을 쓰지만, 시트는 축하하는 자리라
 * 시안이 캐릭터를 둔다(S15P31E101-463 설계 결정 3).
 *
 * 닫기는 [onDismiss]로만 알린다. 시트를 치우는 일은 부르는 쪽이 이 함수를 구성에서 빼서 한다.
 *
 * @param badge 띄울 뱃지. 받은 뱃지만 넘어온다
 * @param next 같은 묶음에서 다음에 받을 뱃지. 없으면 null이고 그 안내 문장을 빼고 그린다
 * @param onOpenCollection "뱃지 모음 보기"를 눌렀을 때. 시트도 함께 닫는다
 */
@Composable
internal fun BadgeEarnedSheet(
    badge: BadgeItem,
    next: BadgeItem?,
    onDismiss: () -> Unit,
    onOpenCollection: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GSheet(onDismiss = onDismiss) {
        Box(
            modifier =
                modifier
                    .size(CELEBRATION_SIZE)
                    .align(Alignment.CenterHorizontally)
                    .background(GTheme.colors.primarySoft, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            // 축하하는 자리라 하트를 든 꾸기를 쓴다. 뱃지 종류와 상관없이 같은 모습이다.
            // 장식이라 낭독하지 않는다. 받은 사실은 아래 제목과 설명이 읽어 준다(리뷰 F2)
            GCharacter(pose = "heart", contentDescription = null, modifier = Modifier.size(CELEBRATION_SIZE))
        }
        GText(
            BadgeTexts.SHEET_NEW,
            style = GTheme.typography.label,
            color = GTheme.colors.primaryInk,
            modifier =
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .background(GTheme.colors.primarySoft, RoundedCornerShape(GTheme.radius.chip))
                    .padding(horizontal = GTheme.spacing.small, vertical = GTheme.spacing.tiny),
        )
        GText(
            BadgeTexts.earnedTitle(badge),
            style = GTheme.typography.sheetTitle,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        BadgeTexts.earnedDescription(badge, next).takeIf { it.isNotBlank() }?.let {
            GText(it, color = GTheme.colors.muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
        badge.earnedOn?.let {
            GText(
                BadgeTexts.earnedOn(it),
                style = GTheme.typography.caption,
                color = GTheme.colors.muted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small)) {
            GButton(
                BadgeTexts.SHEET_COLLECTION,
                onClick = onOpenCollection,
                modifier = Modifier.weight(1f),
                tone = GButtonTone.Outline,
            )
            // 시안은 주 버튼을 넓게 둔다(G1 화면의 flex 1.4 대 1)
            GButton(BadgeTexts.SHEET_CONFIRM, onClick = onDismiss, modifier = Modifier.weight(1.4f))
        }
    }
}
