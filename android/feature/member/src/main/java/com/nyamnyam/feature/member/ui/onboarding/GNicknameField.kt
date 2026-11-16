package com.nyamnyam.feature.member.ui.onboarding

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.nyamnyam.feature.member.data.model.Nickname
import com.nyamnyam.feature.member.ui.g.GMemberField

/**
 * 닉네임 칸. 끝에 글자 수를 보이고, 12자에서 더 치면 마지막 글자가 새 글자로 바뀐다. 그동안 칸을 빨갛게 하고 이유를 보인다(S15P31E101-742).
 * 저장할 때 난 오류가 있으면 그 문구가 먼저다.
 */
@Composable
internal fun GNicknameField(
    value: String,
    onValueChange: (String) -> Unit,
    savedError: String?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    hint: String? = null,
) {
    var limited by remember { mutableStateOf(false) }
    GMemberField(
        "닉네임",
        value,
        { raw ->
            val next = replaceLastWhenFull(value, raw, ::capNickname)
            limited = next != raw
            onValueChange(next)
        },
        modifier = modifier,
        enabled = enabled,
        suffix = OnboardingTexts.nicknameCount(value),
        error = savedError ?: OnboardingTexts.NICKNAME_LIMIT.takeIf { limited } ?: OnboardingTexts.nicknameLiveError(value),
        hint = hint,
    )
}

/** 정리한 길이가 12자를 넘기 전까지만 남긴다. 서버가 세는 방식(공백 정리 뒤 코드 포인트)과 같다 */
internal fun capNickname(raw: String): String {
    if (Nickname.length(raw) <= Nickname.MAX_LENGTH) return raw
    var end = 0
    while (end < raw.length) {
        val next = raw.offsetByCodePoints(end, 1)
        if (Nickname.length(raw.substring(0, next)) > Nickname.MAX_LENGTH) break
        end = next
    }
    return raw.substring(0, end)
}

/**
 * 한도를 넘는 입력을 정리한다. 끝에 이어 친 글자면 마지막 글자를 새 글자로 바꿔, 막힌 동안에도 친 것이 보이게 한다.
 * 붙여 넣기처럼 끝에 이어 친 것이 아니면 한도까지 자른다(S15P31E101-742).
 */
internal fun replaceLastWhenFull(
    old: String,
    raw: String,
    cap: (String) -> String,
): String {
    val capped = cap(raw)
    if (capped == raw) return raw
    if (old.isEmpty() || raw.length <= old.length || !raw.startsWith(old)) return capped
    val typed = raw.substring(raw.offsetByCodePoints(raw.length, -1))
    val replaced = old.substring(0, old.offsetByCodePoints(old.length, -1)) + typed
    return if (cap(replaced) == replaced) replaced else capped
}
