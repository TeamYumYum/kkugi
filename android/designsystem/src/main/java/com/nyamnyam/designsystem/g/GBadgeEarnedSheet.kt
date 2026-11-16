package com.nyamnyam.designsystem.g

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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** 축하 시트가 뱃지 그림을 그렸을 때의 테스트 태그. 기능 모듈 테스트가 그림과 꾸기를 가른다 */
const val G_BADGE_EARNED_ART_TAG = "gBadgeEarnedArt"

/** 축하 시트가 꾸기를 그렸을 때의 테스트 태그 */
const val G_BADGE_EARNED_KKUGI_TAG = "gBadgeEarnedKkugi"

/** 꾸기와 그 뒤 후광의 지름이다(시안 G의 G1 화면). */
private val CELEBRATION_SIZE = 150.dp

/**
 * 서버가 정한 획득 문구를 보여 주는 공통 시트다.
 * 호출자가 문구를 만들고, 닫을 때 이 시트를 구성에서 뺀다.
 * 보조 버튼은 문구와 동작을 모두 전달했을 때만 그린다.
 * [badgeCode]를 주면 그 뱃지 그림을, 그림이 없거나 주지 않으면 꾸기를 그린다.
 */
@Composable
fun GBadgeEarnedSheet(
    title: String,
    description: String,
    earnedOn: String?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    newLabel: String = "새 뱃지",
    confirmLabel: String = "확인",
    secondaryLabel: String? = null,
    onSecondaryClick: (() -> Unit)? = null,
    badgeCode: String? = null,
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
            // 받은 뱃지의 그림(기린, 비행기 등)이 있으면 그 그림을 크게 보인다. 무슨 뱃지인지 그림으로 바로 안다(S15P31E101-748).
            // 그림이 없는 code나 code를 주지 않은 호출은 하트를 든 꾸기다.
            // 둘 다 장식이라 낭독하지 않는다. 받은 사실은 아래 제목과 설명이 읽어 준다(리뷰 F2)
            val drewArt =
                badgeCode != null &&
                    GBadgeArt(badgeCode, Modifier.size(CELEBRATION_SIZE).testTag(G_BADGE_EARNED_ART_TAG))
            if (!drewArt) {
                GCharacter(
                    pose = "heart",
                    contentDescription = null,
                    modifier = Modifier.size(CELEBRATION_SIZE).testTag(G_BADGE_EARNED_KKUGI_TAG),
                )
            }
        }
        GText(
            newLabel,
            style = GTheme.typography.label,
            color = GTheme.colors.primaryInk,
            modifier =
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .background(GTheme.colors.primarySoft, RoundedCornerShape(GTheme.radius.chip))
                    .padding(horizontal = GTheme.spacing.small, vertical = GTheme.spacing.tiny),
        )
        GText(
            title,
            style = GTheme.typography.sheetTitle,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        description.takeIf { it.isNotBlank() }?.let {
            GText(it, color = GTheme.colors.muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
        earnedOn?.let {
            GText(
                it,
                style = GTheme.typography.caption,
                color = GTheme.colors.muted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small)) {
            if (secondaryLabel != null && onSecondaryClick != null) {
                GButton(
                    secondaryLabel,
                    onClick = onSecondaryClick,
                    modifier = Modifier.weight(1f),
                    tone = GButtonTone.Outline,
                )
            }
            // 시안은 주 버튼을 넓게 둔다(G1 화면의 flex 1.4 대 1)
            GButton(confirmLabel, onClick = onDismiss, modifier = Modifier.weight(1.4f))
        }
    }
}
