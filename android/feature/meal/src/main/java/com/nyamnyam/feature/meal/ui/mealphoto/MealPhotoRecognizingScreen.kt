package com.nyamnyam.feature.meal.ui.mealphoto

import android.graphics.Bitmap
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GCssShadow
import com.nyamnyam.designsystem.g.GHero
import com.nyamnyam.designsystem.g.GProgressBar
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.gCssShadow
import com.nyamnyam.feature.meal.ui.MEAL_BODY_TOP

/**
 * M2 인식 중. 찍은 사진을 읽거나 서버 인식을 기다리는 동안 보인다.
 * 진행률은 서버가 알려 주지 않으므로 막대는 시간에 따라 90%까지 천천히 차오르고, 결과가 오면 화면이 바뀐다.
 *
 * @param preview 찍은 사진. 읽는 중에는 없어 하늘색 모눈만 보인다
 * @param onClose 닫기(x). 목적지를 떠나며 보내는 요청도 취소된다
 */
@Composable
internal fun MealPhotoRecognizingScreen(
    preview: Bitmap?,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxSize()
            .background(GTheme.colors.background)
            .padding(start = GTheme.spacing.gutter, top = MEAL_BODY_TOP, end = GTheme.spacing.gutter),
        verticalArrangement = Arrangement.spacedBy(GTheme.spacing.medium),
    ) {
        GAppBar(title = "", onBack = onClose, navigationIcon = "x")
        GHero(
            Modifier.padding(top = GTheme.spacing.tiny).fillMaxWidth(),
            contentPadding = PaddingValues(HERO_PADDING),
        ) {
            ScanningPhoto(preview)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.gap), verticalAlignment = Alignment.CenterVertically) {
            GCharacter("camera", Modifier.size(CHARACTER_SIZE), contentDescription = null)
            GText("꾸기가 음식을\n살펴보는 중이에요", style = GTheme.typography.heading.copy(fontSize = TITLE_SIZE))
        }
        GProgressBar(progress = rememberWaitingProgress(), height = QBAR_HEIGHT)
        GText("보통 몇 초면 끝나요. 사진은 이미 안전하게 보관했어요", style = GTheme.typography.lbl, color = GTheme.colors.muted)
    }
}

/** 사진(높이 220, 모서리 12) 위 46% 높이의 흰 가로선. HTML처럼 선은 움직이지 않는다 */
@Composable
private fun ScanningPhoto(preview: Bitmap?) {
    Box(Modifier.fillMaxWidth().height(PHOTO_HEIGHT)) {
        Box(Modifier.matchParentSize().clip(RoundedCornerShape(PHOTO_RADIUS))) {
            if (preview != null) {
                Image(
                    bitmap = remember(preview) { preview.asImageBitmap() },
                    contentDescription = null,
                    modifier = Modifier.matchParentSize(),
                    contentScale = ContentScale.Crop,
                )
            }
        }
        val white = GTheme.colors.surface
        val glow = GCssShadow(blur = SCAN_GLOW_BLUR, spread = SCAN_GLOW_SPREAD, color = white.copy(alpha = SCAN_GLOW_ALPHA))
        Box(
            Modifier
                .offset(y = PHOTO_HEIGHT * SCAN_LINE_TOP)
                .fillMaxWidth()
                .height(SCAN_LINE_HEIGHT)
                .gCssShadow(RectangleShape, glow)
                .background(white),
        )
    }
}

/** 0%에서 90%까지 약 6초 동안 ease-out으로 차오른다. 기기에서 애니메이션을 껐으면 62%에 멈춰 둔다 */
@Composable
private fun rememberWaitingProgress(): Float {
    val resolver = LocalContext.current.contentResolver
    val reduceMotion = remember(resolver) { Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    val progress = remember { Animatable(if (reduceMotion) STILL_PROGRESS else 0f) }
    LaunchedEffect(reduceMotion) {
        if (reduceMotion) {
            progress.snapTo(STILL_PROGRESS)
        } else {
            progress.animateTo(WAIT_PROGRESS_MAX, tween(WAIT_DURATION_MS, easing = CssEaseOut))
        }
    }
    return progress.value
}

/** CSS `ease-out` */
private val CssEaseOut = CubicBezierEasing(0f, 0f, 0.58f, 1f)

private val HERO_PADDING = 10.dp
private val PHOTO_HEIGHT = 220.dp
private val PHOTO_RADIUS = 12.dp
private const val SCAN_LINE_TOP = 0.46f
private val SCAN_LINE_HEIGHT = 3.dp
private val SCAN_GLOW_BLUR = 18.dp
private val SCAN_GLOW_SPREAD = 4.dp
private const val SCAN_GLOW_ALPHA = 0.8f
private val CHARACTER_SIZE = 72.dp
private val TITLE_SIZE = 19.sp
private val QBAR_HEIGHT = 6.dp
private const val WAIT_PROGRESS_MAX = 0.9f
private const val STILL_PROGRESS = 0.62f
private const val WAIT_DURATION_MS = 6000
