package com.nyamnyam.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.theme.KkugiMotion
import com.nyamnyam.designsystem.theme.KkugiTheme

// 규격 6절: 비활성이면 트랙 전체(손잡이 포함)가 이 투명도로 흐려진다
private const val DISABLED_ALPHA = 0.38f

// 규격 6절: 꺼졌을 때 손잡이는 20dp에서 0.8배(실제 16dp)로 줄어든다
private const val THUMB_OFF_SCALE = 0.8f

/**
 * 꾸기 스위치(규격 6절). 켜고 끄는 즉시 반영 설정에 쓴다(알림 설정, 활동량 목록 오른쪽).
 * 크기는 24dp 하나뿐이다(트랙 38 × 24). 목록 오른쪽에 단독으로 놓고, 보이는 크기와 별개로 누르는 영역은 48dp다(규격 7.2).
 * [onCheckedChange]가 null이면 표시만 한다. 줄 전체를 누르는 목록처럼 줄이 눌림과 접근성 상태를 맡을 때 쓴다.
 * [enabled]가 false면 트랙 전체가 흐려지고 눌리지 않는다.
 */
@Composable
fun KkugiSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val colors = KkugiTheme.colors
    val trackColor by animateColorAsState(
        targetValue = if (checked) colors.bgBrandSolid else colors.paletteGray600,
        animationSpec = tween(KkugiMotion.D1, easing = KkugiMotion.easing),
        label = "switchTrack",
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 14.dp else 0.dp,
        animationSpec = tween(KkugiMotion.D3, easing = KkugiMotion.easing),
        label = "switchThumbOffset",
    )
    val thumbScale by animateFloatAsState(
        targetValue = if (checked) 1f else THUMB_OFF_SCALE,
        animationSpec = tween(KkugiMotion.D3, easing = KkugiMotion.easing),
        label = "switchThumbScale",
    )
    val interactiveModifier =
        if (onCheckedChange != null) {
            Modifier
                .minimumInteractiveComponentSize()
                .toggleable(
                    value = checked,
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = enabled,
                    role = Role.Switch,
                    onValueChange = onCheckedChange,
                )
        } else {
            Modifier
        }
    Box(
        modifier = modifier.then(interactiveModifier),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier
                    .focusRing(interactionSource, CircleShape)
                    .pressScale(interactionSource, enabled)
                    .graphicsLayer(alpha = if (enabled) 1f else DISABLED_ALPHA)
                    .size(width = 38.dp, height = 24.dp)
                    .background(trackColor, CircleShape)
                    .padding(2.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier =
                    Modifier
                        .offset(x = thumbOffset)
                        .graphicsLayer(scaleX = thumbScale, scaleY = thumbScale)
                        .size(20.dp)
                        .background(colors.staticWhite, CircleShape),
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun KkugiSwitchPreview() {
    var checked by remember { mutableStateOf(true) }

    KkugiTheme {
        Column(
            modifier = Modifier.padding(KkugiTheme.spacing.x4),
            verticalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x4),
        ) {
            // 왼쪽부터 꺼짐, 켜짐, 비활성 꺼짐, 비활성 켜짐
            Row(
                horizontalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x4),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                KkugiSwitch(checked = false, onCheckedChange = null)
                KkugiSwitch(checked = true, onCheckedChange = null)
                KkugiSwitch(checked = false, onCheckedChange = null, enabled = false)
                KkugiSwitch(checked = true, onCheckedChange = null, enabled = false)
            }
            // 눌러서 바꿔 볼 수 있는 스위치
            KkugiSwitch(checked = checked, onCheckedChange = { checked = it })
        }
    }
}
