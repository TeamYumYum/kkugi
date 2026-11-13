package com.nyamnyam.feature.member.ui.g

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GTheme

/**
 * 로그인과 온보딩 마지막 화면의 머리 그림. 격자 상자 없이 꾸기만 띄우고, 발밑 그림자로 바닥에 선 느낌을 준다
 * (S15P31E101-673).
 */
@Composable
internal fun GMemberHero(
    character: String,
    height: Dp,
    characterSize: Dp,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxWidth().height(height), contentAlignment = Alignment.Center) {
        val shadow = GTheme.colors.ink.copy(alpha = 0.14f)
        Canvas(Modifier.align(Alignment.BottomCenter).padding(bottom = 30.dp).size(width = characterSize * 0.68f, height = 28.dp)) {
            // 원형 그라데이션을 세로로 눌러 부드러운 타원 그림자를 만든다
            scale(scaleX = 1f, scaleY = size.height / size.width) {
                drawCircle(Brush.radialGradient(listOf(shadow, Color.Transparent), radius = size.width / 2), radius = size.width / 2)
            }
        }
        GCharacter(character, Modifier.size(characterSize).padding(bottom = 12.dp), contentDescription = null)
    }
}
