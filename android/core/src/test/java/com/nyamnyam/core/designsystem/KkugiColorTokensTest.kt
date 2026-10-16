package com.nyamnyam.core.designsystem

import org.junit.Assert.assertEquals
import org.junit.Test

/** docs/design-system.md 2.1 색 표의 라이트 값과 토큰이 같은지 확인한다. 표가 바뀌면 이 테스트도 같이 고친다. */
class KkugiColorTokensTest {
    @Test
    fun semanticColorsMatchSpecTable() {
        val expected =
            mapOf(
                "fg-neutral" to 0xFF1A1C20,
                "fg-neutral-muted" to 0xFF555D6D,
                "fg-neutral-subtle" to 0xFF868B94,
                "fg-placeholder" to 0xFFB0B3BA,
                "fg-disabled" to 0xFFD1D3D8,
                "fg-brand" to 0xFFE14D00,
                "fg-brand-contrast" to 0xFFE14D00,
                "fg-positive" to 0xFF079171,
                "fg-informative" to 0xFF217CF9,
                // fg-critical은 규격 2.1 표에 없고 DESIGN.md 색 표와 규격 3.2(오류 글자)에 있다
                "fg-critical" to 0xFFFA342C,
                "bg-layer-default" to 0xFFFFFFFF,
                "bg-layer-floating" to 0xFFFFFFFF,
                "bg-layer-basement" to 0xFFF3F4F5,
                "bg-neutral-weak" to 0xFFF3F4F5,
                "bg-brand-solid" to 0xFFFF6600,
                "bg-brand-solid 버튼" to 0xFFE14D00,
                "bg-brand-weak" to 0xFFFFF2EC,
                "bg-positive-solid" to 0xFF079171,
                "bg-positive-weak" to 0xFFEDFAF6,
                "bg-informative-solid" to 0xFF217CF9,
                "bg-informative-weak" to 0xFFEFF6FF,
                "bg-warning-solid" to 0xFFFBDC65,
                "bg-warning-weak" to 0xFFFFF7DE,
                "bg-critical-solid" to 0xFFFA342C,
                "stroke-neutral-muted" to 0x10000000,
                "stroke-neutral-weak" to 0xFFDCDEE3,
                "stroke-brand-solid" to 0xFFE14D00,
            )
        val actual =
            mapOf(
                "fg-neutral" to KkugiColorTokens.FG_NEUTRAL,
                "fg-neutral-muted" to KkugiColorTokens.FG_NEUTRAL_MUTED,
                "fg-neutral-subtle" to KkugiColorTokens.FG_NEUTRAL_SUBTLE,
                "fg-placeholder" to KkugiColorTokens.FG_PLACEHOLDER,
                "fg-disabled" to KkugiColorTokens.FG_DISABLED,
                "fg-brand" to KkugiColorTokens.FG_BRAND,
                "fg-brand-contrast" to KkugiColorTokens.FG_BRAND_CONTRAST,
                "fg-positive" to KkugiColorTokens.FG_POSITIVE,
                "fg-informative" to KkugiColorTokens.FG_INFORMATIVE,
                "fg-critical" to KkugiColorTokens.FG_CRITICAL,
                "bg-layer-default" to KkugiColorTokens.BG_LAYER_DEFAULT,
                "bg-layer-floating" to KkugiColorTokens.BG_LAYER_FLOATING,
                "bg-layer-basement" to KkugiColorTokens.BG_LAYER_BASEMENT,
                "bg-neutral-weak" to KkugiColorTokens.BG_NEUTRAL_WEAK,
                "bg-brand-solid" to KkugiColorTokens.BG_BRAND_SOLID,
                "bg-brand-solid 버튼" to KkugiColorTokens.BG_BRAND_SOLID_BUTTON,
                "bg-brand-weak" to KkugiColorTokens.BG_BRAND_WEAK,
                "bg-positive-solid" to KkugiColorTokens.BG_POSITIVE_SOLID,
                "bg-positive-weak" to KkugiColorTokens.BG_POSITIVE_WEAK,
                "bg-informative-solid" to KkugiColorTokens.BG_INFORMATIVE_SOLID,
                "bg-informative-weak" to KkugiColorTokens.BG_INFORMATIVE_WEAK,
                "bg-warning-solid" to KkugiColorTokens.BG_WARNING_SOLID,
                "bg-warning-weak" to KkugiColorTokens.BG_WARNING_WEAK,
                "bg-critical-solid" to KkugiColorTokens.BG_CRITICAL_SOLID,
                "stroke-neutral-muted" to KkugiColorTokens.STROKE_NEUTRAL_MUTED,
                "stroke-neutral-weak" to KkugiColorTokens.STROKE_NEUTRAL_WEAK,
                "stroke-brand-solid" to KkugiColorTokens.STROKE_BRAND_SOLID,
            )
        expected.forEach { (name, hex) ->
            assertEquals(name, hex, actual.getValue(name))
        }
    }

    @Test
    fun nutrientColorsMatchDesignMd() {
        // DESIGN.md 영양소 색(결정 4): 탄수화물 carrot-500, 단백질 green-500, 지방 blue-500, 막대 바탕은 같은 계열 200
        assertEquals(
            listOf(0xFFFF9364, 0xFF42C593, 0xFF85B8FD, 0xFFFFE8DB, 0xFFD9F6E9, 0xFFE2EDFC),
            listOf(
                KkugiColorTokens.NUTRIENT_CARB,
                KkugiColorTokens.NUTRIENT_PROTEIN,
                KkugiColorTokens.NUTRIENT_FAT,
                KkugiColorTokens.NUTRIENT_CARB_TRACK,
                KkugiColorTokens.NUTRIENT_PROTEIN_TRACK,
                KkugiColorTokens.NUTRIENT_FAT_TRACK,
            ),
        )
    }

    @Test
    fun stateColorsMatchSpecTable() {
        // 규격 2.1 "상태 색" 표. 화면 설계가 쓰는 SEED 3.0.1 라이트 값과 결정 1의 주 버튼 눌림 색
        assertEquals(
            listOf(
                0xFFB93901,
                0xFFE14D00,
                0xFF2A3038,
                0xFF555D6D,
                0xFFEEEFF1,
                0xFFCA1D13,
                0x07000000,
                0xFFF3F4F5,
                0x0C000000,
                0x10000000,
                0x0C000000,
                0xFF1A1C20,
                0xFF5E98FE,
                0xFFF7F8F9,
                0xFFB0B3BA,
            ),
            listOf(
                KkugiColorTokens.BG_BRAND_SOLID_BUTTON_PRESSED,
                KkugiColorTokens.BG_BRAND_SOLID_PRESSED,
                KkugiColorTokens.BG_NEUTRAL_SOLID,
                KkugiColorTokens.BG_NEUTRAL_SOLID_PRESSED,
                KkugiColorTokens.BG_NEUTRAL_WEAK_PRESSED,
                KkugiColorTokens.BG_CRITICAL_SOLID_PRESSED,
                KkugiColorTokens.BG_TRANSPARENT_PRESSED,
                KkugiColorTokens.BG_DISABLED,
                KkugiColorTokens.BG_NEUTRAL_WEAK_ALPHA,
                KkugiColorTokens.BG_NEUTRAL_WEAK_ALPHA_PRESSED,
                KkugiColorTokens.STROKE_NEUTRAL_SUBTLE,
                KkugiColorTokens.STROKE_NEUTRAL_CONTRAST,
                KkugiColorTokens.STROKE_FOCUS_RING,
                KkugiColorTokens.PALETTE_GRAY_100,
                KkugiColorTokens.PALETTE_GRAY_600,
            ),
        )
    }

    @Test
    fun guidanceAndOverlayColorsMatchSpecTable() {
        // 규격 2.1 "안내·겹침 색" 표. 화면 설계가 쓰는 SEED 3.0.1 라이트 값
        assertEquals(
            listOf(
                0xFF9B7821,
                0xFF0B4596,
                0xFF075445,
                0xFF4F3E1F,
                0xD0000000,
                0xFFFFD5C0,
                0xFFCBDFFA,
                0x74000000,
                0xABFFFFFF,
                0x14000000,
            ),
            listOf(
                KkugiColorTokens.FG_WARNING,
                KkugiColorTokens.FG_INFORMATIVE_CONTRAST,
                KkugiColorTokens.FG_POSITIVE_CONTRAST,
                KkugiColorTokens.FG_WARNING_CONTRAST,
                KkugiColorTokens.FG_ON_WARNING_SOLID,
                KkugiColorTokens.STROKE_BRAND_WEAK,
                KkugiColorTokens.STROKE_INFORMATIVE_WEAK,
                KkugiColorTokens.BG_OVERLAY,
                KkugiColorTokens.SKELETON_SHIMMER,
                KkugiColorTokens.SHADOW_BUBBLE,
            ),
        )
    }

    @Test
    fun primaryButtonUsesCarrot700AndProgressUsesSeedOrange() {
        // 결정 1: 버튼 글자 대비를 위해 주 버튼만 한 단계 진하게 쓴다
        assertEquals(0xFFE14D00, KkugiColorTokens.BG_BRAND_SOLID_BUTTON)
        assertEquals(0xFFFF6600, KkugiColorTokens.BG_BRAND_SOLID)
    }
}
