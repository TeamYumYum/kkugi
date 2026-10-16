package com.nyamnyam.designsystem.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable

/**
 * 꾸기 폰 테마. 앱 루트에서 한 번 감싸면 Material 3 컴포넌트와 글자가 꾸기 색·Pretendard·모서리를 따른다.
 * 라이트 고정이다(결정 8). 값의 원본은 :core의 토큰 객체다(ADR-0018).
 */
@Composable
fun KkugiTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalKkugiColors provides LightKkugiColors,
        LocalKkugiTypography provides DefaultKkugiTypography,
    ) {
        MaterialTheme(
            colorScheme = kkugiColorScheme(LightKkugiColors),
            typography = KkugiMaterialTypography,
            shapes = KkugiShapes,
            content = content,
        )
    }
}

/** 화면 코드에서 꾸기 토큰을 용도 이름으로 꺼낸다. 예: `KkugiTheme.colors.fgBrand`, `KkugiTheme.typography.t9`. */
object KkugiTheme {
    val colors: KkugiColors
        @Composable
        @ReadOnlyComposable
        get() = LocalKkugiColors.current

    val typography: KkugiTypography
        @Composable
        @ReadOnlyComposable
        get() = LocalKkugiTypography.current

    val spacing: KkugiSpacing get() = KkugiSpacing

    val radius: KkugiRadius get() = KkugiRadius

    val motion: KkugiMotion get() = KkugiMotion
}
