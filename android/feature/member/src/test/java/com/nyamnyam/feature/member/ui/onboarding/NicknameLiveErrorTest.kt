package com.nyamnyam.feature.member.ui.onboarding

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 닉네임은 치는 동안 글자 수를 보이고, 너무 길거나 쓸 수 없는 글자면 바로 알린다(S15P31E101-742) */
class NicknameLiveErrorTest {
    @Test
    fun tooLongOrForbiddenShowsImmediately() {
        assertEquals("12자까지 쓸 수 있어요. 지금 13자예요", OnboardingTexts.nicknameLiveError("가".repeat(13)))
        assertEquals("줄바꿈이나 탭, 깨진 문자는 쓸 수 없어요", OnboardingTexts.nicknameLiveError("꾸기\t왕"))
    }

    @Test
    fun shortOrValidWaitsForSave() {
        assertNull(OnboardingTexts.nicknameLiveError(""))
        assertNull(OnboardingTexts.nicknameLiveError("꾸"))
        assertNull(OnboardingTexts.nicknameLiveError("가".repeat(12)))
    }

    @Test
    fun capKeepsTwelveCharactersAfterNormalizing() {
        assertEquals("가".repeat(12), capNickname("가".repeat(13)))
        assertEquals("꾸기  왕", capNickname("꾸기  왕"))
        assertEquals("가".repeat(12) + "  ", capNickname("가".repeat(12) + "  나"))
        assertEquals("닉네임은 12자까지 쓸 수 있어요", OnboardingTexts.NICKNAME_LIMIT)
    }

    /** 12자에서 더 치면 마지막 글자가 새 글자로 바뀐다. 붙여 넣기는 12자까지 자른다(S15P31E101-742) */
    @Test
    fun typingPastLimitReplacesLastCharacter() {
        val full = "가".repeat(12)
        assertEquals("가".repeat(11) + "나", replaceLastWhenFull(full, full + "나", ::capNickname))
        assertEquals("가".repeat(11) + "다", replaceLastWhenFull("가".repeat(11) + "나", "가".repeat(11) + "나다", ::capNickname))
        assertEquals(full, replaceLastWhenFull("", "가".repeat(20), ::capNickname))
        assertEquals("꾸기", replaceLastWhenFull("꾸", "꾸기", ::capNickname))
    }

    @Test
    fun countUsesNormalizedLength() {
        assertEquals("4/12", OnboardingTexts.nicknameCount("  꾸기   왕 "))
    }
}
