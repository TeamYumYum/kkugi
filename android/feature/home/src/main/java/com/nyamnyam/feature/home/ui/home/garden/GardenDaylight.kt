package com.nyamnyam.feature.home.ui.home.garden

import java.time.Clock
import java.time.ZoneId

/**
 * 시각별 정원 빛이다. 시안(`kit/home-e.js`)의 `KEYS`와 `matrix()`를 옮겼다.
 *
 * 시안은 16시 30분부터 22시 5분까지만 보여 주므로 0시부터 16시까지를 밤에서 낮으로 천천히 바꿨다. 그대로 두면 아침
 * 9시에도 별이 뜨고 정원이 어둡다. 그래서 5시까지는 밤을 유지하고 6시 30분에 낮에 닿는 두 지점을 더했다.
 */
internal object GardenDaylight {
    /** 꾸기가 잠드는 시각(분). 이때부터 [WAKE_MINUTE]까지 세상이 멈춘다. */
    const val SLEEP_MINUTE = 22 * 60
    const val WAKE_MINUTE = 6 * 60

    private val KOREA: ZoneId = ZoneId.of("Asia/Seoul")
    private val LUMA = floatArrayOf(.3f, .59f, .11f)

    private val NIGHT = floatArrayOf(.6f, .45f, .55f, .66f, 1f)
    private val DAY = floatArrayOf(1f, 0f, 1f, 1f, 1f)
    private val NIGHT_SKY = listOf(0f to 0xFF1B2546, .55f to 0xFF46557F, 1f to 0xFFFFFFFF)
    private val DAY_SKY = listOf(0f to 0xFFBFDDF3, 1f to 0xFFFFFFFF)

    val keys: List<GardenLightKey> =
        listOf(
            GardenLightKey(0, NIGHT, NIGHT_SKY, .85f, 1f),
            GardenLightKey(5 * 60, NIGHT, NIGHT_SKY, .85f, 1f),
            GardenLightKey(6 * 60 + 30, DAY, DAY_SKY, .35f, 0f),
            GardenLightKey(16 * 60, DAY, DAY_SKY, .35f, 0f),
            GardenLightKey(17 * 60 + 40, floatArrayOf(1.02f, .14f, 1f, .86f, .68f), listOf(0f to 0xFFF6C8A4, 1f to 0xFFFFFFFF), .45f, 0f),
            GardenLightKey(
                19 * 60 + 40,
                floatArrayOf(.96f, .24f, 1f, .78f, .64f),
                listOf(0f to 0xFFE99A86, .6f to 0xFFFFF2E8, 1f to 0xFFFFFFFF),
                .55f,
                0f,
            ),
            GardenLightKey(
                21 * 60 + 20,
                floatArrayOf(.78f, .32f, .78f, .74f, 1f),
                listOf(0f to 0xFF4A5888, .6f to 0xFFE7C2B4, 1f to 0xFFFFFFFF),
                .75f,
                .6f,
            ),
            GardenLightKey(SLEEP_MINUTE, NIGHT, NIGHT_SKY, .85f, 1f),
            GardenLightKey(24 * 60, NIGHT, NIGHT_SKY, .85f, 1f),
        )

    /** 한국 시각으로 하루 중 몇 분째인지 돌려준다. */
    fun minuteOfDay(clock: Clock): Int = clock.instant().atZone(KOREA).let { it.hour * 60 + it.minute }

    fun isSleepTime(minute: Int): Boolean = minute >= SLEEP_MINUTE || minute < WAKE_MINUTE

    /** 앞뒤 지점 사이를 선형으로 잇는다. 하늘 그라데이션은 섞지 않고 가까운 쪽을 고른다(시안과 같다). */
    fun sample(minute: Int): GardenLight {
        val m = minute.coerceIn(0, 24 * 60)
        var i = 0
        while (i < keys.size - 1 && keys[i + 1].minute <= m) i++
        val a = keys[i]
        val b = keys.getOrElse(i + 1) { a }
        val t = if (b.minute == a.minute) 0f else (m - a.minute).toFloat() / (b.minute - a.minute)
        val tint = FloatArray(5) { j -> a.tint[j] + (b.tint[j] - a.tint[j]) * t }
        return GardenLight(
            tint = tint,
            sky = if (t < .5f) a.sky else b.sky,
            skyAlpha = a.skyAlpha + (b.skyAlpha - a.skyAlpha) * t,
            stars = a.stars + (b.stars - a.stars) * t,
        )
    }

    /**
     * 밝기 [brightness]와 섞는 양 [amount]로 빛 색([red], [green], [blue])을 거는 4x5 색 행렬이다.
     * 각 채널은 `amount × 밝기 × 휘도 × 빛 색 + (1 - amount) × 밝기 × 원래 채널`이 된다.
     * Android `ColorMatrix`와 같은 배열 순서다(행마다 R, G, B, A 계수와 더하는 값).
     */
    fun matrix(
        brightness: Float,
        amount: Float,
        red: Float,
        green: Float,
        blue: Float,
    ): FloatArray {
        val light = floatArrayOf(red, green, blue)
        val values = FloatArray(20)
        for (row in 0 until 3) {
            for (col in 0 until 3) {
                val keep = if (row == col) (1 - amount) * brightness else 0f
                values[row * 5 + col] = amount * brightness * LUMA[col] * light[row] + keep
            }
        }
        values[18] = 1f
        return values
    }
}

/** 시각 지점 하나. [tint]는 밝기, 섞는 양, 빛 R, G, B 순서다. 하늘 색은 ARGB다. */
internal class GardenLightKey(
    val minute: Int,
    val tint: FloatArray,
    val sky: List<Pair<Float, Long>>,
    val skyAlpha: Float,
    val stars: Float,
)

/** 어느 시각의 빛. 같은 [matrix]를 배경, 앞 덤불, 꾸기에 함께 걸어 한 빛 아래 있는 것처럼 보이게 한다. */
internal class GardenLight(
    val tint: FloatArray,
    val sky: List<Pair<Float, Long>>,
    val skyAlpha: Float,
    val stars: Float,
) {
    val matrix: FloatArray = GardenDaylight.matrix(tint[0], tint[1], tint[2], tint[3], tint[4])

    /** 낮처럼 색을 바꾸지 않는 빛이면 필터를 아예 걸지 않는다. */
    val isNeutral: Boolean = tint[0] == 1f && tint[1] == 0f
}
