package com.nyamnyam.feature.home.ui.home.garden

/**
 * 장면 크기에서 정원 층과 꾸기의 자리를 계산한다. 모든 값은 픽셀이다.
 *
 * 크기 기준은 시안이다. 폭 360 화면에서 꾸기 폭이 204이고, 뒤 층은 원본 그림 1픽셀을 0.58로 그린다.
 * 꾸기의 발은 장면 높이의 [pathFraction] 지점에 오고, 그 줄이 원본의 길 띠(776~860행) 60% 지점과 맞는다.
 * 앞 층은 뒤 층보다 1.15배 크게 그려 가까워 보이게 하고, 길 아래 끝(860행)을 뒤 층과 맞춘다.
 * 그래서 길로 솟은 앞 덤불 꼭대기가 발보다 위로 올라와 지나갈 때 발과 다리 아래를 가린다.
 */
internal class GardenGeometry(
    width: Float,
    height: Float,
    density: Float,
    pathFraction: Float,
) {
    val kkugiWidth: Float = minOf(width * MOCK_KKUGI / MOCK_WIDTH, height * MAX_KKUGI_SHARE, MAX_KKUGI_DP * density)
    val kkugiHeight: Float = kkugiWidth * SPRITE_HEIGHT / SPRITE_WIDTH

    /** 시안 1픽셀이 이 장면에서 몇 픽셀인지. 걷는 속도와 층 이동에 곱한다. */
    val unit: Float = kkugiWidth / MOCK_KKUGI
    val feetY: Float = height * pathFraction
    val backScale: Float = BACK_SCALE * unit
    val frontScale: Float = backScale * FRONT_DEPTH
    val backTop: Float = feetY - BACK_FEET_ROW * backScale
    val frontTop: Float = feetY + (PATH_BOTTOM_ROW - BACK_FEET_ROW) * backScale - (PATH_BOTTOM_ROW - FRONT_TOP_ROW) * frontScale
    val frontBottom: Float = frontTop + FRONT_HEIGHT * frontScale

    /** 하늘 덧칠과 별은 발 위쪽만 덮는다(시안 800 높이에서 560까지, 별은 300까지). */
    val skyBottom: Float = feetY * SKY_SHARE
    val starsBottom: Float = feetY * STARS_SHARE

    companion object {
        const val MOCK_WIDTH = 360f
        const val MOCK_KKUGI = 204f
        const val MAX_KKUGI_SHARE = .3f
        const val MAX_KKUGI_DP = 240f
        const val SPRITE_WIDTH = 247f
        const val SPRITE_HEIGHT = 270f

        /** 뒤 층 그림(`kkugi_garden_back`) 크기. 원본 그림의 1052~3112열, 0~872행을 같은 배율로 잘랐다. */
        const val BACK_WIDTH = 2060
        const val BACK_HEIGHT = 872

        /** 앞 층 그림(`kkugi_garden_front`) 크기. 원본의 800~3100열, 778~1024행이다. */
        const val FRONT_WIDTH = 2300
        const val FRONT_HEIGHT = 246

        const val PATH_TOP_ROW = 776
        const val PATH_BOTTOM_ROW = 860
        const val BACK_FEET_ROW = 846
        const val FRONT_TOP_ROW = 778
        const val BACK_SCALE = .58f
        const val FRONT_DEPTH = 1.15f

        /** 층마다 흐르는 빠르기(길 층 대비). 나무 층은 느리게, 앞 덤불은 빠르게 흘러 깊이가 생긴다. */
        const val BACK_PARALLAX = .5f
        const val FRONT_PARALLAX = 1.45f

        /** 한 벌이 되풀이되는 거리(시안 픽셀). 층 이동 값을 이 범위로 감아 오래 걸어도 정밀도를 잃지 않게 한다. */
        const val BACK_PERIOD = BACK_WIDTH * BACK_SCALE
        const val FRONT_PERIOD = FRONT_WIDTH * BACK_SCALE * FRONT_DEPTH

        private const val SKY_SHARE = 560f / 640f
        private const val STARS_SHARE = 300f / 640f
    }
}
