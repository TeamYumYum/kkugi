package com.nyamnyam.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.icon.KkugiIcon
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiTheme

/** 섹션 구분 굵은 띠(`.divider`)의 높이(규격 16) */
private val DIVIDER_HEIGHT = 8.dp

/** 가는 구분선(`.hr`)의 두께(규격 16) */
private val HAIRLINE_THICKNESS = 1.dp

/** 섹션 헤더 오른쪽 링크의 글자와 화살표 사이 간격(규격 16 `.link`) */
private val LINK_GAP = 2.dp

/** 섹션 헤더 링크의 화살표 크기(규격 16 `.link`) */
private val LINK_ICON_SIZE = 16.dp

/**
 * 섹션 헤더(`.sec-h`, 규격 16). 위 20 · 좌우 16 · 아래 8 여백에 제목(t6 Bold)을 두고, 오른쪽 끝에 "자세히 >" 같은 링크를 둘 수 있다.
 * 예: `KkugiSectionHeader("오늘 먹은 것", linkText = "식사 기록", onLinkClick = openMeals)`
 * 링크는 [linkText]와 [onLinkClick]이 모두 있을 때만 나온다. 눌리는 영역은 보이는 크기보다 넓은 48dp로 잡힌다(규격 7.2).
 * 링크 대신 배지 같은 다른 요소를 두려면 [trailing]을 넘긴다(예: 홈 첫 방문의 "계산 중" 배지). 둘 다 있으면 [trailing]이 앞선다.
 * 제목은 화면 읽기 도구가 제목으로 읽는다.
 */
@Composable
fun KkugiSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    linkText: String? = null,
    onLinkClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val spacing = KkugiTheme.spacing
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(start = spacing.globalGutter, top = spacing.x5, end = spacing.globalGutter, bottom = spacing.x2),
        horizontalArrangement = Arrangement.spacedBy(spacing.x2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            modifier = Modifier.weight(1f).semantics { heading() },
            color = KkugiTheme.colors.fgNeutral,
            style = KkugiTheme.typography.t6.copy(fontWeight = FontWeight.Bold),
        )
        when {
            trailing != null -> trailing()
            linkText != null && onLinkClick != null -> SectionLink(text = linkText, onClick = onLinkClick)
        }
    }
}

/**
 * 섹션 헤더 오른쪽 링크(`.link`). 글자 t4와 작은 화살표 16을 간격 2로 붙인다.
 * 규격 18에서 이 요소는 포커스 링이 없다. 누르는 영역은 Compose가 보이는 크기를 48dp까지 넓혀 주므로
 * 줄 높이를 늘리지 않고도 규격 7.2를 지킨다.
 */
@Composable
private fun SectionLink(
    text: String,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val color = KkugiTheme.colors.fgNeutralSubtle
    Row(
        modifier =
            Modifier
                .pressScale(interactionSource)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                ),
        horizontalArrangement = Arrangement.spacedBy(LINK_GAP),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = text, color = color, style = KkugiTheme.typography.t4)
        KkugiIcon(icon = KkugiIcons.chevronRightSmall, contentDescription = null, size = LINK_ICON_SIZE, tint = color)
    }
}

/**
 * 입력 묶음 위의 라벨(`.st-label`, 규격 16). t4 Bold이고 아래 8 띄운다. 오른쪽 끝에 [hint]를 두면 t3 보조 글자로 나온다.
 * 예: `KkugiSectionLabel("활동량", hint = "하나만 골라요")`
 */
@Composable
fun KkugiSectionLabel(
    text: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
) {
    val spacing = KkugiTheme.spacing
    Row(
        modifier = modifier.fillMaxWidth().padding(bottom = spacing.x2),
        horizontalArrangement = Arrangement.spacedBy(spacing.x2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            modifier = Modifier.weight(1f),
            color = KkugiTheme.colors.fgNeutral,
            style = KkugiTheme.typography.t4.copy(fontWeight = FontWeight.Bold),
        )
        if (hint != null) {
            // 도움말은 문장이라 결정 2에 따라 fg-neutral-muted로 쓴다
            Text(text = hint, color = KkugiTheme.colors.fgNeutralMuted, style = KkugiTheme.typography.t3)
        }
    }
}

/** 섹션 사이를 가르는 굵은 회색 띠(`.divider`, 규격 16). 높이 8, 가로를 가득 채운다. */
@Composable
fun KkugiDivider(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxWidth().height(DIVIDER_HEIGHT).background(KkugiTheme.colors.bgNeutralWeak))
}

/** 가는 구분선(`.hr`, 규격 16). 높이 1, 가로를 가득 채운다. 하단 탭 바와 하단 CTA의 위 테두리도 이 선이다. */
@Composable
fun KkugiHairline(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxWidth().height(HAIRLINE_THICKNESS).background(KkugiTheme.colors.strokeNeutralMuted))
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun KkugiSectionHeaderPreview() {
    KkugiTheme {
        Column {
            KkugiSectionHeader(title = "오늘 먹은 것", linkText = "식사 기록", onLinkClick = {})
            KkugiSectionHeader(title = "링크가 없는 헤더")
            KkugiSectionHeader(title = "아주 긴 제목이 들어가면 링크 왼쪽에서 줄바꿈이 일어난다", linkText = "자세히", onLinkClick = {})
        }
    }
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun KkugiSectionLabelPreview() {
    KkugiTheme {
        Column(modifier = Modifier.padding(16.dp)) {
            KkugiSectionLabel(text = "닉네임")
            KkugiSectionLabel(text = "활동량", hint = "하나만 골라요")
        }
    }
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun KkugiDividerPreview() {
    KkugiTheme {
        Column {
            Text(text = "위쪽 내용", modifier = Modifier.padding(16.dp))
            KkugiDivider()
            Text(text = "가운데 내용", modifier = Modifier.padding(16.dp))
            KkugiHairline()
            Text(text = "아래쪽 내용", modifier = Modifier.padding(16.dp))
        }
    }
}
