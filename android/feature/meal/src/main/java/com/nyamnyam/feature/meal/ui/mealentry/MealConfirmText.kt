package com.nyamnyam.feature.meal.ui.mealentry

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalTime
import java.util.Locale
import kotlin.math.roundToInt

/** 한글 음절의 첫 글자 '가'와 받침 갈래 수. 음절 번호를 28로 나눈 나머지가 0이면 받침이 없다 */
private const val HANGUL_FIRST = '가'
private const val HANGUL_LAST = '힣'
private const val FINAL_CONSONANTS = 28

/** [word]의 마지막 글자가 받침 있는 한글인지. 한글이 아니면 받침이 없는 것으로 본다 */
internal fun hasFinalConsonant(word: String): Boolean {
    val last = word.trimEnd().lastOrNull() ?: return false
    if (last !in HANGUL_FIRST..HANGUL_LAST) return false
    return (last - HANGUL_FIRST) % FINAL_CONSONANTS != 0
}

/** 받침에 따라 조사를 붙인다. 예: `withParticle("밥", "이", "가")` = `밥이` */
internal fun withParticle(
    word: String,
    afterConsonant: String,
    afterVowel: String,
): String = word + if (hasFinalConsonant(word)) afterConsonant else afterVowel

/**
 * M3 제목. 음식 1개 `김치찌개가 맞나요?`, 2개 `김치찌개와 공깃밥이 맞나요?`, 3개 이상 `김치찌개 외 2개가 맞나요?`.
 * 담은 음식이 없으면 null이다.
 */
internal fun mealConfirmTitle(names: List<String>): String? =
    when (names.size) {
        0 -> null
        1 -> "${withParticle(names[0], "이", "가")} 맞나요?"
        2 -> "${withParticle(names[0], "과", "와")} ${withParticle(names[1], "이", "가")} 맞나요?"
        else -> "${names[0]} 외 ${names.size - 1}개가 맞나요?"
    }

/** M4의 인분 칩. 1인분은 기준 중량(인식 후보의 `grams`)이다 */
internal enum class MealPortion(
    val label: String,
    private val halves: Int,
) {
    HALF("½인분", 1),
    ONE("1인분", 2),
    ONE_AND_HALF("1½인분", 3),
    TWO("2인분", 4),
    ;

    /** 이 인분의 그램. 기준 중량이 홀수면 ½인분 등은 반올림한다 */
    fun grams(baseGrams: Int): Int = (baseGrams * halves / 2.0).roundToInt()
}

/** [grams]가 기준 중량의 ½·1·1½·2배와 같으면 그 인분, 아니면 null(common.md 3장 인분 표기 규칙) */
internal fun portionOf(
    grams: Int?,
    baseGrams: Int?,
): MealPortion? {
    if (grams == null || baseGrams == null || baseGrams <= 0) return null
    return MealPortion.entries.firstOrNull { it.grams(baseGrams) == grams }
}

/** 음식 행 아래 줄. `1인분 · 400g`, 기준 중량이 없거나 맞는 인분이 없으면 `400g`, 양이 없으면 null */
internal fun foodAmountText(
    grams: Int?,
    baseGrams: Int?,
): String? {
    if (grams == null) return null
    val portion = portionOf(grams, baseGrams) ?: return "${grams}g"
    return "${portion.label} · ${grams}g"
}

/** 천 단위 쉼표를 붙인 정수. 소수는 반올림한다. 예: 1850 → `1,850` */
internal fun formatNumber(value: BigDecimal): String = String.format(Locale.US, "%,d", value.setScale(0, RoundingMode.HALF_UP).toLong())

/** `610kcal` */
internal fun formatKcal(value: BigDecimal): String = "${formatNumber(value)}kcal"

/** 12시간제 시각. `오전 8:10`, `오후 6:42`(common.md 3장) */
internal fun formatClock(time: LocalTime): String {
    val hour12 = if (time.hour % 12 == 0) 12 else time.hour % 12
    val half = if (time.hour < 12) "오전" else "오후"
    return String.format(Locale.US, "%s %d:%02d", half, hour12, time.minute)
}

/** M3 상단 칩 `저녁 · 오후 6:42`. 시각 입력이 형식에 맞지 않으면 끼니만 쓴다 */
internal fun mealTimeChipText(
    mealType: MealType,
    timeInput: String,
): String = parseMealTime(timeInput)?.let { "${mealType.label} · ${formatClock(it)}" } ?: mealType.label

/**
 * M3 카드 아래 문장. `탄수화물 78g · 단백질 27g · 지방 20g.` 다음에 목표 문장을 잇는다.
 * 오늘 먹은 칼로리나 목표를 읽지 못했으면 영양 문장만 쓴다.
 */
internal fun mealNutritionSentence(
    total: MealNutrition,
    todayKcal: BigDecimal?,
    targetKcal: BigDecimal?,
): String {
    val nutrition =
        "탄수화물 ${formatNumber(total.carbohydrateG)}g · 단백질 ${formatNumber(total.proteinG)}g · 지방 ${formatNumber(total.fatG)}g."
    val goal = mealGoalSentence(todayKcal, targetKcal, total.kcal) ?: return nutrition
    return "$nutrition $goal"
}

/** 저장 뒤 오늘 합계가 목표 이상이면 `저장하면 오늘 목표 1,850kcal를 채워요.`, 아니면 `저장하면 오늘 목표까지 240kcal 남아요.` */
internal fun mealGoalSentence(
    todayKcal: BigDecimal?,
    targetKcal: BigDecimal?,
    mealKcal: BigDecimal,
): String? {
    if (todayKcal == null || targetKcal == null) return null
    val afterSave = todayKcal + mealKcal
    return if (afterSave >= targetKcal) {
        "저장하면 오늘 목표 ${formatKcal(targetKcal)}를 채워요."
    } else {
        "저장하면 오늘 목표까지 ${formatKcal(targetKcal - afterSave)} 남아요."
    }
}
