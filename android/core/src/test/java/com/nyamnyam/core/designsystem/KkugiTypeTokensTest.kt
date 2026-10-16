package com.nyamnyam.core.designsystem

import org.junit.Assert.assertEquals
import org.junit.Test

/** docs/design-system.md 2.2 글자 크기 표와 토큰이 같은지 확인한다. */
class KkugiTypeTokensTest {
    @Test
    fun typeStepsMatchSpecTable() {
        val expected =
            listOf(
                11 to 15,
                12 to 16,
                13 to 18,
                14 to 19,
                16 to 22,
                18 to 24,
                20 to 27,
                22 to 30,
                24 to 32,
                26 to 35,
            )
        val actual =
            listOf(
                KkugiTypeTokens.T1,
                KkugiTypeTokens.T2,
                KkugiTypeTokens.T3,
                KkugiTypeTokens.T4,
                KkugiTypeTokens.T5,
                KkugiTypeTokens.T6,
                KkugiTypeTokens.T7,
                KkugiTypeTokens.T8,
                KkugiTypeTokens.T9,
                KkugiTypeTokens.T10,
            ).map { it.size to it.lineHeight }
        assertEquals(expected, actual)
    }

    @Test
    fun weightsAreRegularMediumBoldOnly() {
        assertEquals(
            listOf(400, 500, 700),
            listOf(KkugiTypeTokens.WEIGHT_REGULAR, KkugiTypeTokens.WEIGHT_MEDIUM, KkugiTypeTokens.WEIGHT_BOLD),
        )
    }
}
