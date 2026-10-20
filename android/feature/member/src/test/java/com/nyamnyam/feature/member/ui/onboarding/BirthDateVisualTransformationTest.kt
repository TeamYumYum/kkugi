package com.nyamnyam.feature.member.ui.onboarding

import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Test

/** 생년월일 점 넣기. 커서가 점만큼 뒤처지지 않는지 본다. */
class BirthDateVisualTransformationTest {
    private fun transform(digits: String) = BirthDateVisualTransformation.filter(AnnotatedString(digits))

    @Test
    fun insertsDotsOnlyAfterFollowingDigitsExist() {
        assertEquals("1998", transform("1998").text.text)
        assertEquals("1998.0", transform("19980").text.text)
        assertEquals("1998.03.1", transform("1998031").text.text)
        assertEquals("1998.03.14", transform("19980314").text.text)
    }

    @Test
    fun cursorAtEndStaysAtEnd() {
        listOf("1998", "19980", "199803", "1998031", "19980314").forEach { digits ->
            val transformed = transform(digits)
            assertEquals(transformed.text.length, transformed.offsetMapping.originalToTransformed(digits.length))
            assertEquals(digits.length, transformed.offsetMapping.transformedToOriginal(transformed.text.length))
        }
    }

    @Test
    fun cursorOnDotMapsToDigitBeforeIt() {
        val mapping = transform("19980314").offsetMapping

        assertEquals(4, mapping.transformedToOriginal(5))
        assertEquals(6, mapping.transformedToOriginal(8))
    }
}
