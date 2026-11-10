package com.nyamnyam.feature.coaching.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme

/** 아이콘 원 배경의 옅기. 상태 칩과 같은 값이다 */
private const val SOFT_ALPHA = 0.16f

/**
 * 한국어 문장을 어절(띄어쓰기) 단위로 줄바꿈한다. 기본값은 글자 단위라 "바\n뀌어요"처럼 낱말 가운데서 끊긴다.
 * 여러 줄로 넘어갈 수 있는 안내 문장에 쓴다.
 */
internal fun TextStyle.wordWrap(): TextStyle =
    copy(lineBreak = LineBreak.Paragraph.copy(wordBreak = LineBreak.WordBreak.Phrase), localeList = KOREAN)

/** 어절 줄바꿈 규칙은 글자의 언어가 한국어일 때 적용된다. 기기 언어가 영어여도 같게 보이도록 고정한다 */
private val KOREAN = LocaleList("ko-KR")

/** 보조 색 안내 문장. 13sp 본문을 어절 단위로 줄바꿈한다 */
@Composable
internal fun CoachingHint(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = GTheme.colors.muted,
) {
    GText(text, modifier, style = GTheme.typography.body.wordWrap(), color = color)
}

/**
 * 라벨과 값을 한 줄에 두는 줄. 라벨은 왼쪽 보조 색, 값은 오른쪽 굵은 15sp다. [sub]가 있으면 값 아래에 작게 붙인다.
 * 화면 읽기는 줄을 "라벨, 값, 보조"로 한 번에 읽는다. 목록 줄 최소 높이 44를 지킨다(디자인 규격 2.3).
 */
@Composable
internal fun CoachingInfoRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    sub: String? = null,
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = GTheme.spacing.touchTarget).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
    ) {
        GText(label, Modifier.weight(1f), style = GTheme.typography.input, color = GTheme.colors.muted)
        Column(horizontalAlignment = Alignment.End) {
            GText(value, style = GTheme.typography.button, textAlign = TextAlign.End)
            if (sub != null) GText(sub, style = GTheme.typography.body, color = GTheme.colors.muted, textAlign = TextAlign.End)
        }
    }
}

/** 카드 안 줄 사이의 가는 선 */
@Composable
internal fun CoachingDivider(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(GTheme.spacing.hairline).background(GTheme.colors.line))
}

/**
 * 다른 화면으로 가는 한 줄. 왼쪽에 옅은 원 안의 아이콘, 가운데 제목과 설명, 오른쪽에 화살표를 둔다. 줄 전체가 눌린다.
 * 화면 읽기는 줄을 버튼 하나로 읽는다.
 */
@Composable
internal fun CoachingLinkRow(
    icon: String,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    tint: Color = GTheme.colors.primaryInk,
) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = GTheme.spacing.touchTarget)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {}
            .padding(vertical = GTheme.spacing.small),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
    ) {
        Box(
            Modifier.size(GTheme.spacing.touchTarget - GTheme.spacing.small).background(tint.copy(alpha = SOFT_ALPHA), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            GIcon(icon, null, tint = tint)
        }
        Column(Modifier.weight(1f)) {
            GText(title, style = GTheme.typography.button)
            if (description != null) CoachingHint(description)
        }
        GIcon("chev", null, tint = GTheme.colors.muted)
    }
}

/**
 * 누를 수 없는 작은 상태 표시. 글자는 본문 색으로 두고 배경만 [tone]을 옅게 깔아 대비를 지킨다.
 */
@Composable
internal fun CoachingTag(
    text: String,
    tone: Color,
    modifier: Modifier = Modifier,
) {
    GText(
        text,
        modifier
            .background(tone.copy(alpha = SOFT_ALPHA), RoundedCornerShape(GTheme.radius.chip))
            .padding(horizontal = GTheme.spacing.small, vertical = GTheme.spacing.tiny),
        style = GTheme.typography.label,
    )
}
