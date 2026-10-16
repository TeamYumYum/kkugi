package com.nyamnyam.designsystem.component

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.icon.KkugiIcon
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiColors
import com.nyamnyam.designsystem.theme.KkugiTheme

/** 안내 상자 색 계열(규격 4). 오류용 critical은 화면에서 쓰지 않아 만들지 않았다. */
enum class KkugiCalloutTone {
    /** 회색. 화면 안 일반 설명(식사 상세, 운동 AI 안내) */
    Neutral,

    /** 파랑. 알아 두면 좋은 정보(목표 계산 중, 프로필 안내) */
    Informative,

    /** 노랑. 주의(오프라인 완료, 스트릭 끊김) */
    Warning,

    /** 초록. 좋은 소식 */
    Positive,
}

/**
 * 꾸기 안내 상자(규격 4). 화면 안에서 설명을 한 덩어리로 보여 준다.
 * [title]이 있으면 굵은 제목 뒤에 공백 두 칸을 두고 [text]를 같은 문단에 이어 쓴다.
 * 아이콘은 글자와 같은 색 16dp이며, [icon]에 null을 주면 아이콘 없이 그린다.
 * 기본 아이콘은 [tone]마다 정한 값이다(Neutral·Informative는 정보 원, Warning은 느낌표 원, Positive는 체크 원).
 * 가로는 기본으로 꽉 채운다. 좌우 16dp 여백과 위아래 간격은 화면에서 정한다.
 */
@Composable
fun KkugiCallout(
    text: String,
    modifier: Modifier = Modifier,
    title: String? = null,
    tone: KkugiCalloutTone = KkugiCalloutTone.Neutral,
    @DrawableRes icon: Int? = tone.defaultIcon(),
) {
    val colors = tone.colors(KkugiTheme.colors)
    val message = remember(title, text) { titledMessage(title, text) }
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .background(colors.background, RoundedCornerShape(10.dp))
                .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let {
            KkugiIcon(it, contentDescription = null, size = 16.dp, tint = colors.content)
        }
        Text(
            text = message,
            modifier = Modifier.weight(1f),
            style = KkugiTheme.typography.t4,
            color = colors.content,
        )
    }
}

/**
 * 꾸기 페이지 배너(규격 5). 화면 맨 위 상태 알림(오프라인)에 쓴다. 회색 면 하나뿐이며 모서리가 없다.
 * 굵은 [title] 뒤에 공백 두 칸을 두고 [text]를 같은 문단에 이어 쓴다.
 * 화면 설계는 배너를 좌우 16dp 안쪽에 놓아 모서리가 각지다. 폭 전체로 펼칠지는 정하지 않았다(확인 필요 6).
 * 나타날 때 읽어 주도록 접근성 라이브 영역(polite)으로 표시한다.
 */
@Composable
fun KkugiPageBanner(
    title: String,
    text: String,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int = KkugiIcons.lightningSlash,
) {
    val colors = KkugiTheme.colors
    val message = remember(title, text) { titledMessage(title, text) }
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = 40.dp)
                .background(colors.bgNeutralWeak)
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.Top,
    ) {
        // 아이콘 위 2dp는 40dp 한 줄의 가운데에 16dp 아이콘을 맞춘다
        KkugiIcon(
            icon = icon,
            contentDescription = null,
            modifier = Modifier.padding(top = 2.dp, end = 8.dp),
            size = 16.dp,
            tint = colors.fgNeutral,
        )
        Text(
            text = message,
            modifier = Modifier.weight(1f),
            style = KkugiTheme.typography.t4.copy(fontWeight = FontWeight.Medium),
            color = colors.fgNeutral,
        )
    }
}

// 굵은 제목 + 공백 두 칸 + 설명을 한 문단으로 이어 붙인다. 제목이 없으면 설명만 나온다
private fun titledMessage(
    title: String?,
    text: String,
): AnnotatedString =
    buildAnnotatedString {
        if (title != null) {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                append(title)
            }
            append("  ")
        }
        append(text)
    }

private class CalloutColors(
    val background: Color,
    val content: Color,
)

private fun KkugiCalloutTone.colors(c: KkugiColors): CalloutColors =
    when (this) {
        KkugiCalloutTone.Neutral -> CalloutColors(c.bgNeutralWeak, c.fgNeutral)
        KkugiCalloutTone.Informative -> CalloutColors(c.bgInformativeWeak, c.fgInformativeContrast)
        KkugiCalloutTone.Warning -> CalloutColors(c.bgWarningWeak, c.fgWarningContrast)
        KkugiCalloutTone.Positive -> CalloutColors(c.bgPositiveWeak, c.fgPositiveContrast)
    }

// 규격은 정보(informative)의 아이콘만 정해 두었다. 나머지는 가장 가까운 아이콘으로 채웠다
private fun KkugiCalloutTone.defaultIcon(): Int =
    when (this) {
        KkugiCalloutTone.Neutral, KkugiCalloutTone.Informative -> KkugiIcons.iLowercaseSerifCircle
        KkugiCalloutTone.Warning -> KkugiIcons.exclamationmarkCircle
        KkugiCalloutTone.Positive -> KkugiIcons.checkmarkCircle
    }

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun KkugiCalloutPreview() {
    KkugiTheme {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            KkugiCallout(text = "기록한 식사는 언제든 고칠 수 있어요")
            KkugiCallout(text = "꾸기가 하루 목표를 계산하고 있어요", tone = KkugiCalloutTone.Informative)
            KkugiCallout(
                title = "스트릭이 끊겼어요",
                text = "오늘 기록하면 새로 시작할 수 있어요",
                tone = KkugiCalloutTone.Warning,
            )
            KkugiCallout(text = "이번 주 운동 목표를 달성했어요", tone = KkugiCalloutTone.Positive)
            KkugiCallout(text = "아이콘 없는 안내 상자예요", icon = null)
        }
    }
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun KkugiPageBannerPreview() {
    KkugiTheme {
        Column(
            modifier = Modifier.padding(vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            KkugiPageBanner(title = "오프라인이에요", text = "연결되면 자동으로 올려요")
            KkugiPageBanner(
                title = "인터넷 연결이 없어요",
                text = "12:05 기준 정보예요. 연결되면 최신 정보로 바뀌어요",
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
    }
}
