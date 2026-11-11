package com.nyamnyam.designsystem.g

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** E2 `kk('f-wow',120)` */
private const val ERROR_CHARACTER = 120

/** E2 `.bd` `gap:14px` */
private const val ERROR_GAP = 14

/** E2 `.bd` `bottom:120px`. 본문은 화면 아래 120을 뺀 영역의 가운데에 놓인다 */
private const val ERROR_BOTTOM = 120

/** `.bd` `padding:6px 18px 0`의 위 6 */
private const val ERROR_TOP = 6

/** E2 설명 `.mut` `font-size:13.5px` */
private const val ERROR_MESSAGE_SIZE = 13.5f

/**
 * Inline state: the containing screen owns scrolling and request lifecycle.
 * [message]가 null이거나 비어 있으면 글자 줄 없이 원형 진행 표시만 그린다.
 */
@Composable
fun GLoadingState(
    modifier: Modifier = Modifier,
    message: String? = "불러오는 중이에요",
) {
    Column(
        modifier.fillMaxWidth().padding(GTheme.spacing.gutter),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
    ) {
        CircularProgressIndicator(color = GTheme.colors.primary)
        if (!message.isNullOrBlank()) GText(message, textAlign = TextAlign.Center)
    }
}

/**
 * E2. Callers must only claim that records are preserved when their state confirms it.
 *
 * 본문(`.bd`)은 꾸기 `f-wow` 120, 제목 `.h`, 설명 `.mut` 13.5px를 간격 14로 가운데 정렬하고, 아래 120을 비운 영역의
 * 세로 가운데에 놓는다. 버튼은 화면 아래 `.foot`(세로)에 `.cta`([retryLabel])와 선택적 `.cta2`를 쌓는다.
 * 보조 버튼은 [onSecondary]가 있으면 그것을, 없으면 [onHome]을 [secondaryLabel] 글자로 그린다. 둘 다 없으면 없다.
 *
 * 높이가 정해진 자리(화면 전체)에서는 버튼이 아래에 붙고 본문은 넘치면 스크롤된다. 높이가 정해지지 않은 자리
 * (스크롤 목록 안)에서는 본문 아래에 버튼 영역을 이어 붙인다. 상태 표시줄·내비게이션 영역 여백은 호출하는 화면이 정한다.
 */
@Composable
fun GErrorState(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = "잠깐 문제가 생겼어요",
    message: String = "잠시 뒤에 다시 시도해 주세요.",
    onHome: (() -> Unit)? = null,
    retryLabel: String = "다시 시도",
    secondaryLabel: String = "홈으로",
    onSecondary: (() -> Unit)? = null,
) {
    val secondary = onSecondary ?: onHome
    val body: @Composable (Modifier) -> Unit = { bodyModifier ->
        Column(
            bodyModifier.padding(start = GTheme.spacing.gutter, end = GTheme.spacing.gutter, top = ERROR_TOP.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(ERROR_GAP.dp, Alignment.CenterVertically),
        ) {
            GCharacter("f-wow", Modifier.size(ERROR_CHARACTER.dp), contentDescription = null)
            GText(title, style = GTheme.typography.heading, textAlign = TextAlign.Center)
            GText(message, style = gTextStyle(ERROR_MESSAGE_SIZE), color = GTheme.colors.muted, textAlign = TextAlign.Center)
        }
    }
    val foot: @Composable (Modifier) -> Unit = { footModifier ->
        GFootBar(footModifier, vertical = true) {
            GButton(retryLabel, onRetry)
            if (secondary != null) GButton(secondaryLabel, secondary, tone = GButtonTone.Neutral)
        }
    }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        if (constraints.hasBoundedHeight) {
            val bodyHeight = (maxHeight - ERROR_BOTTOM.dp).coerceAtLeast(0.dp)
            Box(Modifier.fillMaxSize()) {
                body(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = ERROR_BOTTOM.dp)
                        .heightIn(min = bodyHeight),
                )
                foot(Modifier.align(Alignment.BottomCenter))
            }
        } else {
            Column(Modifier.fillMaxWidth()) {
                body(Modifier.fillMaxWidth())
                foot(Modifier)
            }
        }
    }
}

@Composable
fun GEmptyState(
    title: String,
    modifier: Modifier = Modifier,
    message: String = "",
) {
    Column(
        modifier.fillMaxWidth().padding(GTheme.spacing.gutter),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
    ) {
        GCharacter("f-idle", Modifier.size(GTheme.spacing.characterSmall), contentDescription = null)
        GText(title, style = GTheme.typography.section, textAlign = TextAlign.Center)
        if (message.isNotBlank()) GText(message, color = GTheme.colors.muted, textAlign = TextAlign.Center)
    }
}

/** E1. Pass a real, formatted cache timestamp in message when it is available. `.banner`와 `wifi` 16 아이콘이다 */
@Composable
fun GOfflineBanner(
    modifier: Modifier = Modifier,
    message: String = "연결이 없어요.",
) {
    GBanner(message, modifier.politeLiveRegion(), icon = "wifi")
}
