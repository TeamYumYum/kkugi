package com.nyamnyam.feature.member.data.model

import org.junit.Assert.assertEquals
import org.junit.Test

/** 닉네임 규칙. 예시는 모델 문서 1.1과 같다. */
class NicknameTest {
    @Test
    fun normalizesSpaces() {
        assertEquals(InputCheck.Valid("꾸기 왕"), Nickname.check("  꾸기   왕 "))
    }

    @Test
    fun rejectsShorterThanTwo() {
        assertEquals(InputCheck.Invalid(NicknameError.TOO_SHORT), Nickname.check("a"))
    }

    @Test
    fun rejectsLongerThanTwelve() {
        assertEquals(InputCheck.Valid("가나다라마바사아자차카타"), Nickname.check("가나다라마바사아자차카타"))
        assertEquals(InputCheck.Invalid(NicknameError.TOO_LONG), Nickname.check("가나다라마바사아자차카타파"))
        assertEquals(13, Nickname.length("가나다라마바사아자차카타파"))
    }

    @Test
    fun countsCodePoints() {
        assertEquals(3, Nickname.length("꾸기👍"))
        assertEquals(InputCheck.Valid("꾸기👍"), Nickname.check("꾸기👍"))
        assertEquals(2, Nickname.length("👍🏻"))
        assertEquals(InputCheck.Valid("👍🏻"), Nickname.check("👍🏻"))
    }

    @Test
    fun rejectsControlCharacters() {
        assertEquals(InputCheck.Invalid(NicknameError.INVALID_CHARACTER), Nickname.check("꾸기\t왕"))
        assertEquals(InputCheck.Invalid(NicknameError.INVALID_CHARACTER), Nickname.check("꾸기\n왕"))
    }

    /** 짝 없는 서로게이트는 서버도 거절한다. 짝이 맞는 이모지는 한 글자다 */
    @Test
    fun unpairedSurrogateIsInvalidCharacter() {
        assertEquals(InputCheck.Invalid(NicknameError.INVALID_CHARACTER), Nickname.check("꾸기\uD800"))
        assertEquals(InputCheck.Invalid(NicknameError.INVALID_CHARACTER), Nickname.check("\uDC00꾸기"))
        assertEquals(InputCheck.Valid("꾸기\uD83D\uDE00"), Nickname.check("꾸기\uD83D\uDE00"))
    }

    @Test
    fun blankIsRequired() {
        assertEquals(InputCheck.Invalid(NicknameError.REQUIRED), Nickname.check(""))
        assertEquals(InputCheck.Invalid(NicknameError.REQUIRED), Nickname.check("   "))
    }
}
