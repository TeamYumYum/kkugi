package com.nyamnyam.feature.workout.ui.recordlist

/**
 * 이름 뒤에 받침에 맞는 조사를 붙인다. 루틴·종목 이름은 회원이 정하므로 문구에 조사를 고정할 수 없다.
 * 마지막 글자가 한글이 아니면(숫자·영문) 받침이 없는 쪽을 쓴다. "푸시 데이" + 가/이 → "푸시 데이가"
 */
internal fun String.withJosa(
    withBatchim: String,
    withoutBatchim: String,
): String = this + if (endsWithBatchim()) withBatchim else withoutBatchim

private fun String.endsWithBatchim(): Boolean {
    val last = trimEnd().lastOrNull() ?: return false
    if (last !in HANGUL_FIRST..HANGUL_LAST) return false
    return (last - HANGUL_FIRST) % JONGSEONG_COUNT != 0
}

private const val HANGUL_FIRST = '가'
private const val HANGUL_LAST = '힣'
private const val JONGSEONG_COUNT = 28
