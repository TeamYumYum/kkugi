package com.nyamnyam.core.designsystem

/**
 * 꾸기 색 토큰(ARGB). 값은 docs/design-system.md 2.1의 라이트 값이다. 다크 모드는 범위 밖이다(결정 8).
 * Compose 의존 없이 값만 둔다. 폰 테마 연결은 :designsystem이 한다(ADR-0018).
 * 화면 코드는 이 값을 직접 쓰지 않고 :designsystem의 KkugiTheme.colors로 꺼내 쓴다.
 */
object KkugiColorTokens {
    const val FG_NEUTRAL: Long = 0xFF1A1C20
    const val FG_NEUTRAL_MUTED: Long = 0xFF555D6D
    const val FG_NEUTRAL_SUBTLE: Long = 0xFF868B94
    const val FG_PLACEHOLDER: Long = 0xFFB0B3BA
    const val FG_DISABLED: Long = 0xFFD1D3D8

    // 흰 배경 위 주황 글자는 carrot-700(결정 1)
    const val FG_BRAND: Long = 0xFFE14D00
    const val FG_BRAND_CONTRAST: Long = 0xFFE14D00
    const val FG_POSITIVE: Long = 0xFF079171
    const val FG_INFORMATIVE: Long = 0xFF217CF9
    const val FG_CRITICAL: Long = 0xFFFA342C

    const val BG_LAYER_DEFAULT: Long = 0xFFFFFFFF
    const val BG_LAYER_FLOATING: Long = 0xFFFFFFFF
    const val BG_LAYER_BASEMENT: Long = 0xFFF3F4F5
    const val BG_NEUTRAL_WEAK: Long = 0xFFF3F4F5

    // 진행 막대·선택 표시는 SEED 주황, 주 버튼 배경만 carrot-700(결정 1)
    const val BG_BRAND_SOLID: Long = 0xFFFF6600
    const val BG_BRAND_SOLID_BUTTON: Long = 0xFFE14D00
    const val BG_BRAND_WEAK: Long = 0xFFFFF2EC
    const val BG_POSITIVE_SOLID: Long = 0xFF079171
    const val BG_POSITIVE_WEAK: Long = 0xFFEDFAF6
    const val BG_INFORMATIVE_SOLID: Long = 0xFF217CF9
    const val BG_INFORMATIVE_WEAK: Long = 0xFFEFF6FF
    const val BG_WARNING_SOLID: Long = 0xFFFBDC65
    const val BG_WARNING_WEAK: Long = 0xFFFFF7DE
    const val BG_CRITICAL_SOLID: Long = 0xFFFA342C

    // 규격의 #00000010은 RGBA 표기다. ARGB로 옮기면 알파 0x10이 앞으로 온다
    const val STROKE_NEUTRAL_MUTED: Long = 0x10000000
    const val STROKE_NEUTRAL_WEAK: Long = 0xFFDCDEE3
    const val STROKE_BRAND_SOLID: Long = 0xFFE14D00

    const val STATIC_WHITE: Long = 0xFFFFFFFF

    // 컴포넌트 상태 색. 규격 2.1 "상태 색" 표. 화면 설계가 쓰는 SEED 3.0.1 라이트 값
    const val BG_BRAND_SOLID_BUTTON_PRESSED: Long = 0xFFB93901
    const val BG_NEUTRAL_SOLID: Long = 0xFF2A3038
    const val BG_NEUTRAL_SOLID_PRESSED: Long = 0xFF555D6D
    const val BG_NEUTRAL_WEAK_PRESSED: Long = 0xFFEEEFF1
    const val BG_CRITICAL_SOLID_PRESSED: Long = 0xFFCA1D13

    // 규격의 #00000007은 RGBA 표기다
    const val BG_TRANSPARENT_PRESSED: Long = 0x07000000
    const val BG_DISABLED: Long = 0xFFF3F4F5
    const val STROKE_NEUTRAL_CONTRAST: Long = 0xFF1A1C20
    const val STROKE_FOCUS_RING: Long = 0xFF5E98FE

    // 체크·라디오·스위치·진행 막대의 채움은 SEED 주황(#FF6600)이고 눌림은 한 단계 진한 carrot-700이다
    const val BG_BRAND_SOLID_PRESSED: Long = 0xFFE14D00

    // 칩·분할 버튼 바탕과 옅은 테두리. 규격의 #0000000C·#00000010은 RGBA 표기다
    const val BG_NEUTRAL_WEAK_ALPHA: Long = 0x0C000000
    const val BG_NEUTRAL_WEAK_ALPHA_PRESSED: Long = 0x10000000
    const val STROKE_NEUTRAL_SUBTLE: Long = 0x0C000000

    // 안내 상자·배지의 글자색과 연한 테두리. SEED 3.0.1 라이트 값
    const val FG_WARNING: Long = 0xFF9B7821
    const val FG_INFORMATIVE_CONTRAST: Long = 0xFF0B4596
    const val FG_POSITIVE_CONTRAST: Long = 0xFF075445
    const val FG_WARNING_CONTRAST: Long = 0xFF4F3E1F

    // 규격의 #000000D0은 RGBA 표기다
    const val FG_ON_WARNING_SOLID: Long = 0xD0000000
    const val STROKE_BRAND_WEAK: Long = 0xFFFFD5C0
    const val STROKE_INFORMATIVE_WEAK: Long = 0xFFCBDFFA

    // 대화상자·바텀시트 뒤 스크림(#00000074), 스켈레톤 반짝임(#FFFFFFAB), 꾸기 말풍선 그림자(#00000014). 모두 RGBA 표기를 ARGB로 옮겼다
    const val BG_OVERLAY: Long = 0x74000000
    const val SKELETON_SHIMMER: Long = 0xABFFFFFF
    const val SHADOW_BUBBLE: Long = 0x14000000

    // 팔레트를 직접 쓰는 두 곳: 분할 버튼 선택 칸 눌림(gray-100), 스위치 꺼짐 트랙(gray-600)
    const val PALETTE_GRAY_100: Long = 0xFFF7F8F9
    const val PALETTE_GRAY_600: Long = 0xFFB0B3BA

    // 영양소 색(결정 4). 차트와 탄단지 막대만 팔레트를 직접 쓴다. 막대 바탕은 같은 계열 200. 값은 DESIGN.md
    const val NUTRIENT_CARB: Long = 0xFFFF9364
    const val NUTRIENT_PROTEIN: Long = 0xFF42C593
    const val NUTRIENT_FAT: Long = 0xFF85B8FD
    const val NUTRIENT_CARB_TRACK: Long = 0xFFFFE8DB
    const val NUTRIENT_PROTEIN_TRACK: Long = 0xFFD9F6E9
    const val NUTRIENT_FAT_TRACK: Long = 0xFFE2EDFC
}
