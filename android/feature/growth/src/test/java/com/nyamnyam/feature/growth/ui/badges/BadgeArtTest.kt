package com.nyamnyam.feature.growth.ui.badges

import com.nyamnyam.designsystem.g.GBadgeAssets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 배지 그림 대응표(S15P31E101-636).
 *
 * 그림이 배지마다 다른지, 없는 code가 묶음 기본으로 떨어지는지를 값으로 고정한다.
 * 실제로 그려지는 모습은 에뮬레이터로 확인한다.
 */
class BadgeArtTest {
    @Test
    fun `서버가_주는_모든_배지에_그림이_있다`() {
        listOf(
            "DIET_FIRST_RECORD",
            "WORKOUT_FIRST_RECORD",
            "DIET_STREAK_3_DAYS",
            "DIET_STREAK_7_DAYS",
            "DIET_STREAK_30_DAYS",
            "DIET_STREAK_100_DAYS",
            "WORKOUT_STREAK_1_WEEKS",
            "WORKOUT_STREAK_4_WEEKS",
            "WORKOUT_STREAK_12_WEEKS",
            "WORKOUT_STREAK_26_WEEKS",
            "WORKOUT_VOLUME_1000",
            "WORKOUT_VOLUME_5000",
            "WORKOUT_VOLUME_50000",
            "WORKOUT_VOLUME_500000",
            "DIET_PROTEIN_500",
            "DIET_PROTEIN_3000",
            "DIET_PROTEIN_15000",
            "DIET_PROTEIN_50000",
        ).forEach { assertNotNull("그림이 없다: $it", GBadgeAssets.art[it]) }
    }

    @Test
    fun `같은_묶음_안에서도_배지마다_그림이_다르다`() {
        val dietStreak =
            listOf("DIET_STREAK_3_DAYS", "DIET_STREAK_7_DAYS", "DIET_STREAK_30_DAYS", "DIET_STREAK_100_DAYS")
                .map { GBadgeAssets.art.getValue(it) }
        assertEquals("식단 스트릭 넷이 같은 그림이면 3일과 100일을 구별할 수 없다", 4, dietStreak.toSet().size)
    }

    @Test
    fun `같은_그림을_두_배지가_쓰지_않는다`() {
        val art = GBadgeAssets.art.values
        assertEquals(art.size, art.toSet().size)
    }

    @Test
    fun `대응표에_없는_code는_그림이_없다`() {
        assertNull(GBadgeAssets.art["모르는_코드"])
    }

    @Test
    fun `대응표의_code는_서버가_주는_것과_같은_꼴이다`() {
        // 소문자가 섞이면 서버 값과 안 맞아 그림이 영영 안 나온다. 눈으로는 안 보이는 실수다
        GBadgeAssets.art.keys.forEach {
            assertTrue("code 꼴이 다르다: $it", it.matches(Regex("[A-Z0-9_]+")))
        }
    }

    @Test
    fun `잠금_그림은_따로_있다`() {
        assertTrue(GBadgeAssets.locked != 0)
        assertTrue("잠금 그림이 배지 그림과 겹친다", GBadgeAssets.locked !in GBadgeAssets.art.values)
    }

    @Test
    fun `그림이_없는_code도_묶음_기본_메달을_고른다`() {
        val unknown =
            BadgeItem(
                code = "서버가_나중에_더한_배지",
                name = "새 배지",
                earnedOn = java.time.LocalDate.of(2026, 11, 11),
                remaining = null,
                top = false,
                category = "DIET",
                conditionKind = "STREAK_DAYS",
            )
        assertEquals(BadgeMedalKind.DIET, medalKindOf(unknown))
    }
}
