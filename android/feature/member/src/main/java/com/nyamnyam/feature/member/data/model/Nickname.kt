package com.nyamnyam.feature.member.data.model

/** 닉네임이 규칙에 맞지 않는 이유. */
enum class NicknameError {
    /** 비었거나 공백뿐이다 */
    REQUIRED,

    /** 정리한 뒤 2자 미만이다 */
    TOO_SHORT,

    /** 정리한 뒤 12자 초과다 */
    TOO_LONG,

    /** 쓸 수 없는 문자가 있다. 제어 문자(탭과 줄바꿈 포함)와 짝 없는 서로게이트다 */
    INVALID_CHARACTER,
}

/**
 * 닉네임 규칙(REQ-MEMBER-09, Q-MEMBER-05, 모델 문서 1.1). 서버 `Nickname`과 같은 순서로 확인한다.
 * 쓸 수 없는 문자(제어 문자, 짝 없는 서로게이트)를 먼저 보고, 앞뒤 일반 공백(U+0020)을 지우고 이어진 일반 공백을 한 칸으로 줄인 뒤 코드 포인트 수로 센다.
 * 다른 회원과 같은 닉네임도 된다(Q-MEMBER-06).
 */
object Nickname {
    const val MIN_LENGTH = 2
    const val MAX_LENGTH = 12

    private val repeatedSpaces = Regex(" {2,}")

    fun check(raw: String): InputCheck<String, NicknameError> {
        if (raw.codePoints().anyMatch(::isForbidden)) {
            return InputCheck.Invalid(NicknameError.INVALID_CHARACTER)
        }
        val normalized = normalize(raw)
        val length = normalized.codePointLength()
        return when {
            length == 0 -> InputCheck.Invalid(NicknameError.REQUIRED)
            length < MIN_LENGTH -> InputCheck.Invalid(NicknameError.TOO_SHORT)
            length > MAX_LENGTH -> InputCheck.Invalid(NicknameError.TOO_LONG)
            else -> InputCheck.Valid(normalized)
        }
    }

    /** 정리한 닉네임의 글자 수. 길이 오류 안내에 지금 몇 자인지 보여 줄 때 쓴다. */
    fun length(raw: String): Int = normalize(raw).codePointLength()

    /** 짝 없는 서로게이트는 서버 DB(utf8mb4)에 `?`로 저장되므로 막는다. 짝이 맞는 이모지는 한 코드 포인트라 여기 걸리지 않는다 */
    private fun isForbidden(codePoint: Int): Boolean =
        Character.isISOControl(codePoint) || Character.getType(codePoint) == Character.SURROGATE.toInt()

    private fun normalize(raw: String): String = raw.trim(' ').replace(repeatedSpaces, " ")

    private fun String.codePointLength(): Int = codePointCount(0, length)
}
