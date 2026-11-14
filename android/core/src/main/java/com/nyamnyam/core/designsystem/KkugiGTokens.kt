package com.nyamnyam.core.designsystem

/**
 * October 28, 2026 screen design G. Separate from the production SEED tokens.
 * 값의 원본은 docs/ui/꾸기-화면-설계-G.html 의 `<style>`과 도우미 함수다. px는 dp, 글자 px는 sp로 1:1 옮긴다.
 */
object KkugiGColorTokens {
    /** E05의 반투명 탭 바, 선택 강조와 부드러운 그림자. */
    const val TAB_SURFACE_ALPHA: Float = 0.88f
    const val TAB_SELECTED_ALPHA: Float = 0.08f
    const val TAB_SHADOW_ALPHA: Float = 0.2f

    const val BACKGROUND: Long = 0xFFF5F7FA
    const val SURFACE: Long = 0xFFFFFFFF
    const val TEXT: Long = 0xFF1F2328
    const val MUTED: Long = 0xFF868E96
    const val LINE: Long = 0xFFE9ECEF
    const val PRIMARY: Long = 0xFF5AA5F0
    const val PRIMARY_INK: Long = 0xFF2E6DB4
    const val PRIMARY_SOFT: Long = 0xFFE7F2FE
    const val SKY: Long = 0xFFA9D3FB
    const val PINK: Long = 0xFFFF7E9D
    const val PINK_SOFT: Long = 0xFFFFE3EA
    const val INK: Long = 0xFF26292E
    const val NEUTRAL: Long = 0xFFF0F2F5
    const val DISABLED: Long = 0xFFADB5BD
    const val SUCCESS: Long = 0xFF51B896
    const val DANGER: Long = 0xFFE5484D
    const val WARNING: Long = 0xFFFFD166
    const val CARB: Long = 0xFF7DB9F5
    const val PROTEIN: Long = 0xFFFF8FAB
    const val FAT: Long = 0xFFF5C26B

    /** `.scene::before` 모눈 rgba(255,255,255,.35) */
    const val GRID: Long = 0x59FFFFFF

    /** `.hero` 모눈 rgba(255,255,255,.38) */
    const val HERO_GRID: Long = 0x61FFFFFF

    /** `.dim` rgba(31,35,40,.45) */
    const val SCRIM: Long = 0x731F2328
    const val TRANSPARENT: Long = 0x00000000
    const val KAKAO: Long = 0xFFFEE500
    const val KAKAO_INK: Long = 0xFF191600
    const val GOOGLE: Long = 0xFF4285F4
    const val CAMERA_BACKGROUND: Long = 0xFF000000
    const val TROPHY_INK: Long = 0xFFD48A12
    const val TROPHY_SOFT: Long = 0xFFFFF2DA

    /** `.cta.off` */
    const val DISABLED_BUTTON: Long = 0xFFD5DAE0

    /** S1 Google 버튼의 안쪽 테두리 `inset 0 0 0 1.5px #DDE2E8` */
    const val OUTLINE: Long = 0xFFDDE2E8

    /** `.grip` 배경, `.opt` 선택 표시의 빈 고리 `inset 0 0 0 2px #CED4DA` */
    const val CONTROL_BORDER: Long = 0xFFCED4DA

    /** `.qbar` 바탕 */
    const val TRACK: Long = 0xFFE3E8EE

    /** `.tab .cam` 그림자 rgba(46,109,180,.6) */
    const val CAPTURE_SHADOW: Long = 0x992E6DB4

    /** 누르는 동안 덮는 색 #1F2328의 투명도 8% */
    const val PRESS_ALPHA: Float = 0.08f

    /** `.card` 그림자 rgba(31,35,40,.05)의 투명도 */
    const val CARD_SHADOW_ALPHA: Float = 0.05f

    /** `.t3` 본문, `.fdlg` 설명, `.r2dif` 글자 #495057 */
    const val SUBTLE_TEXT: Long = 0xFF495057

    /** `.cells i` 빈 칸 */
    const val CELL_EMPTY: Long = 0xFFDCE3EA

    /** W8 주 표시 원의 채움 #FF8FAB */
    const val WEEK_MARK: Long = 0xFFFF8FAB

    /** `.ftoast` 그림자 `0 8px 20px -8px rgba(40,80,120,.35)` */
    const val TOAST_SHADOW: Long = 0x59285078

    /** `.ftoast` 두 번째 그림자 `0 1px 3px rgba(31,35,40,.08)` */
    const val TOAST_SHADOW_NEAR: Long = 0x141F2328

    /** `.fdlg` 그림자 `0 20px 40px -16px rgba(0,0,0,.35)` */
    const val DIALOG_SHADOW: Long = 0x59000000
}

object KkugiGDimenTokens {
    const val HAIRLINE: Int = 1
    const val TINY: Int = 4
    const val SMALL: Int = 8
    const val COMPONENT_GAP: Int = 12
    const val GRID_STEP: Int = 14
    const val CARD_PADDING: Int = 14
    const val MEDIUM: Int = 16
    const val GUTTER: Int = 18
    const val LARGE: Int = 24
    const val XLARGE: Int = 32
    const val ICON: Int = 22

    /** 누르는 영역의 최소 크기. 레이아웃이 아니라 Compose 히트 테스트가 이만큼 넓혀 준다 */
    const val TOUCH_TARGET: Int = 48
    const val BUTTON_HEIGHT: Int = 52
    const val INPUT_HEIGHT: Int = 48
    const val CHARACTER_SMALL: Int = 40
    const val CHARACTER_HERO: Int = 160
    const val CARD_RADIUS: Int = 16
    const val BUTTON_RADIUS: Int = 100
    const val FIELD_RADIUS: Int = 14
    const val SHEET_RADIUS: Int = 26
    const val CHIP_RADIUS: Int = 100
    const val BOTTOM_SPACE: Int = 24
    const val GRID_STROKE: Float = 1f

    // .cta / .cta2, M5 보조 버튼 height:44px
    const val BUTTON_HEIGHT_SMALL: Int = 44
    const val BUTTON_GAP: Int = 8
    const val BUTTON_GAP_NEUTRAL: Int = 6
    const val BUTTON_OUTLINE: Float = 1.5f

    // .card box-shadow: 0 1px 3px
    const val CARD_SHADOW_Y: Int = 1
    const val CARD_SHADOW_BLUR: Int = 3

    // .chip
    const val CHIP_HEIGHT: Int = 30
    const val CHIP_PADDING: Int = 12
    const val CHIP_GAP: Int = 4
    const val CHIP_ICON: Int = 14

    // .nv
    const val APP_BAR_HEIGHT: Int = 32

    // .gl, .gl>.it
    const val LIST_PADDING: Int = 14
    const val LIST_ITEM_MIN_HEIGHT: Int = 44
    const val LIST_ITEM_PADDING: Int = 11
    const val LIST_ITEM_GAP: Int = 10
    const val LIST_ICON: Int = 16

    // .field
    const val FIELD_PADDING_V: Int = 12
    const val FIELD_PADDING_H: Int = 14
    const val FIELD_GAP: Int = 8
    const val FIELD_RING: Float = 1.5f
    const val FIELD_LEADING_ICON: Int = 18
    const val FIELD_CLEAR_ICON: Int = 16

    // .sheet, .grip
    const val SHEET_PADDING_TOP: Int = 10
    const val SHEET_PADDING_BOTTOM: Int = 26
    const val GRIP_WIDTH: Int = 40
    const val GRIP_HEIGHT: Int = 5
    const val GRIP_RADIUS: Int = 3
    const val GRIP_MARGIN_BOTTOM: Int = 2

    // .hero
    const val HERO_RADIUS: Int = 18
    const val HERO_PADDING: Int = 16

    // .qbar
    const val QBAR_HEIGHT: Int = 4
    const val QBAR_RADIUS: Int = 4

    // .kw, .stat, .banner
    const val KW_PADDING_V: Int = 6
    const val KW_PADDING_H: Int = 12
    const val STAT_PADDING_V: Int = 5
    const val STAT_PADDING_H: Int = 10
    const val BANNER_RADIUS: Int = 12
    const val BANNER_PADDING_V: Int = 9
    const val BANNER_PADDING_H: Int = 12
    const val BANNER_ICON: Int = 16

    // say(), .bub
    const val BUBBLE_RADIUS: Int = 14
    const val BUBBLE_PADDING_V: Int = 10
    const val BUBBLE_PADDING_H: Int = 12

    // .opt
    const val OPTION_RADIUS: Int = 14
    const val OPTION_PADDING_V: Int = 13
    const val OPTION_PADDING_H: Int = 14
    const val OPTION_GAP: Int = 10
    const val OPTION_MARK: Int = 24
    const val OPTION_MARK_RING: Int = 2
    const val OPTION_SELECTED_RING: Float = 1.5f

    // days()
    const val DAY_MARK: Int = 32
    const val DAY_TODAY_RING: Int = 2
    const val DAY_CHECK_ICON: Int = 14

    // .foot
    const val FOOT_PADDING_TOP: Int = 12
    const val FOOT_PADDING_BOTTOM: Int = 26
    const val FOOT_GAP: Int = 8

    /** linear-gradient(to top, #F5F7FA 78%, 투명) */
    const val FOOT_SOLID_FRACTION: Float = 0.78f

    // E05 .kk-tabbar.kk-ac-off
    const val TAB_HEIGHT: Int = 62
    const val TAB_MARGIN_H: Int = 44
    const val TAB_MARGIN_BOTTOM: Int = 22
    const val TAB_CONTENT_GAP: Int = 12
    const val TAB_ITEM_HEIGHT: Int = 52
    const val TAB_SHADOW_Y: Int = 10
    const val TAB_SHADOW_BLUR: Int = 30
    const val TAB_SHADOW_SPREAD: Int = -12
    const val TAB_RADIUS: Int = 24
    const val TAB_PADDING_TOP: Int = 12
    const val TAB_PADDING_H: Int = 6
    const val TAB_ITEM_MIN_WIDTH: Int = 48
    const val TAB_ITEM_GAP: Int = 2
    const val CAPTURE_SIZE: Int = 54
    const val CAPTURE_LIFT: Int = 26
    const val CAPTURE_RING: Int = 5
    const val CAPTURE_ICON: Int = 24
    const val CAPTURE_SHADOW_Y: Int = 10
    const val CAPTURE_SHADOW_BLUR: Int = 20
    const val CAPTURE_SHADOW_SPREAD: Int = -8

    // .whl, .r2 .inbox(높이 104, 항목 46, 이웃은 .76배와 .53 투명도), .r2 mask-image(.3 → 22% → 82% → .3)
    const val WHEEL_HEIGHT: Int = 104
    const val WHEEL_ITEM_HEIGHT: Int = 46
    const val WHEEL_PADDING_END: Int = 2
    const val WHEEL_SIDE_SCALE: Float = 0.76f
    const val WHEEL_SIDE_ALPHA: Float = 0.53f
    const val WHEEL_FADE_ALPHA: Float = 0.3f
    const val WHEEL_FADE_START: Float = 0.22f
    const val WHEEL_FADE_END: Float = 0.82f

    /** 직접 입력칸 모서리(`.inband` 12) */
    const val WHEEL_INPUT_RADIUS: Int = 12

    // gauge(124, 13, …)
    const val GAUGE_WIDTH: Int = 124
    const val GAUGE_STROKE: Int = 13

    // .r2seg, .r2 .schip, .r2pill
    const val SEGMENT_HEIGHT: Int = 34
    const val SEGMENT_PADDING_H: Int = 8
    const val SEGMENT_PILL_TOP: Int = 3
    const val SEGMENT_PILL_HEIGHT: Int = 28
    const val SEGMENT_PILL_RADIUS: Int = 9

    /** `.r2pill` transition .32s cubic-bezier(.3,.9,.3,1.15) */
    const val SEGMENT_DURATION_MS: Int = 320
    const val SEGMENT_EASING_X1: Float = 0.3f
    const val SEGMENT_EASING_Y1: Float = 0.9f
    const val SEGMENT_EASING_X2: Float = 0.3f
    const val SEGMENT_EASING_Y2: Float = 1.15f

    /** `.r2 .schip` transition: color .2s */
    const val SEGMENT_COLOR_DURATION_MS: Int = 200

    // .fswipe, .fswbg, .fswipe .srow translateX(-68px)
    const val SWIPE_RADIUS: Int = 12
    const val SWIPE_REVEAL: Int = 68
    const val SWIPE_ICON: Int = 18
    const val SWIPE_ICON_END: Int = 23

    // .ftoast, .fck
    const val TOAST_RADIUS: Int = 14
    const val TOAST_MIN_HEIGHT: Int = 40
    const val TOAST_PADDING_V: Int = 8
    const val TOAST_PADDING_H: Int = 14
    const val TOAST_GAP: Int = 8
    const val TOAST_CHECK: Int = 18
    const val TOAST_CHECK_ICON: Int = 12
    const val TOAST_BOTTOM: Int = 96
    const val TOAST_SHADOW_Y: Int = 8
    const val TOAST_SHADOW_BLUR: Int = 20
    const val TOAST_SHADOW_SPREAD: Int = -8

    /** `.dim2` transition: opacity .25s. 토스트가 나타나고 사라질 때도 쓴다 */
    const val FADE_DURATION_MS: Int = 250

    // .fdlg
    const val DIALOG_MARGIN_H: Int = 26
    const val DIALOG_RADIUS: Int = 22
    const val DIALOG_PADDING_TOP: Int = 22
    const val DIALOG_PADDING_H: Int = 18
    const val DIALOG_PADDING_BOTTOM: Int = 16
    const val DIALOG_GAP: Int = 6
    const val DIALOG_ACTIONS_TOP: Int = 8
    const val DIALOG_BUTTON_HEIGHT: Int = 46
    const val DIALOG_SHADOW_Y: Int = 20
    const val DIALOG_SHADOW_BLUR: Int = 40
    const val DIALOG_SHADOW_SPREAD: Int = -16

    /** W12 시트의 버튼 줄 `margin-top:4px` */
    const val CONFIRM_SHEET_ACTIONS_TOP: Int = 4

    // .sec, .sec .sn
    const val SECTION_ROW_HEIGHT: Int = 20
    const val SECTION_ROW_GAP: Int = 7
    const val SECTION_NO_RADIUS: Int = 7
    const val SECTION_NO_PADDING_V: Int = 1
    const val SECTION_NO_PADDING_H: Int = 6

    // .cells i
    const val CELL_SIZE: Int = 6
    const val CELL_RADIUS: Int = 2
    const val CELL_GAP: Int = 2

    // W8 주 표시 원
    const val WEEK_MARK: Int = 30
    const val WEEK_MARK_GAP: Int = 10
    const val WEEK_LABEL_GAP: Int = 4
    const val WEEK_CHECK_ICON: Int = 14
    const val WEEK_FLAME: Int = 16

    /** `.gsh` transition: transform .35s cubic-bezier(.2,.8,.2,1) */
    const val SHEET_DURATION_MS: Int = 350
    const val SHEET_EASING_X1: Float = 0.2f
    const val SHEET_EASING_Y1: Float = 0.8f
    const val SHEET_EASING_X2: Float = 0.2f
    const val SHEET_EASING_Y2: Float = 1f
}

object KkugiGTypeTokens {
    const val TAB_LABEL: Int = 10
    const val CAPTION: Int = 11
    const val LABEL: Int = 12
    const val BODY: Int = 13
    const val BUTTON_SMALL: Int = 13
    const val OPTION: Int = 14
    const val BUTTON: Int = 15
    const val APP_BAR: Int = 15
    const val INPUT: Int = 15
    const val SECTION: Int = 18
    const val HEADING: Int = 21
    const val TITLE: Int = 24
    const val HERO: Int = 30
    const val DISPLAY: Int = 42
    const val STREAK: Int = 38
    const val SHEET_TITLE: Int = 22

    /** `.chip`, `.bub` 12.5px */
    const val CHIP: Float = 12.5f
    const val LINE_HEIGHT: Float = 1.45f
    const val LETTER_SPACING: Float = -0.01f

    /** `.h` line-height 1.35, letter-spacing -.02em */
    const val HEADING_LINE_HEIGHT: Float = 1.35f

    /** `.num`, `.h` letter-spacing -.02em */
    const val TIGHT_LETTER_SPACING: Float = -0.02f

    /** `.inbox .whl .trk div` 28px */
    const val WHEEL: Int = 28

    /** `.r2 .schip` 12px 500 */
    const val SEGMENT: Int = 12

    /** `.ftoast` 12.5px 500 */
    const val TOAST: Float = 12.5f

    /** `.fdlg` 제목 16px */
    const val DIALOG_TITLE: Int = 16

    /** W12 시트 제목 17px */
    const val CONFIRM_SHEET_TITLE: Int = 17

    /** `.sec .sn` 10.5px 800, `.sec b` 14.5px, `.sec .st` 11.5px 600 */
    const val SECTION_NO: Float = 10.5f
    const val SECTION_TITLE: Float = 14.5f
    const val SECTION_TRAILING: Float = 11.5f

    /** W8 주 표시 원 아래 날짜 10.5px */
    const val WEEK_LABEL: Float = 10.5f
}
