package com.nyamnyam.feature.meal.ui.mealdetail

import com.nyamnyam.feature.meal.ui.mealentry.portionOf
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.time.LocalDate
import java.time.LocalTime

/*
 * 식사 목록(M7·M9), 식사 상세(M8), 삭제 확인 시트가 함께 쓰는 표기 규칙(오케스트레이터 공통 규칙 3장).
 */

/** 끼니 이름. 알 수 없는 값은 그대로 보인다 */
internal fun mealTypeLabel(mealType: String): String =
    when (mealType) {
        "BREAKFAST" -> "아침"
        "LUNCH" -> "점심"
        "DINNER" -> "저녁"
        "SNACK" -> "간식"
        else -> mealType
    }

/** 식사 이름. 첫 음식 이름이고, 음식이 둘 이상이면 `제육덮밥 외 2개`다 */
internal fun mealName(foodNames: List<String>): String =
    when (foodNames.size) {
        0 -> ""
        1 -> foodNames.first()
        else -> "${foodNames.first()} 외 ${foodNames.size - 1}개"
    }

/** 12시간제 시각. `오전 8:10`, `오후 12:31` */
internal fun formatClock(time: LocalTime): String {
    val hour = time.hour % 12
    val half = if (time.hour < 12) "오전" else "오후"
    return "$half ${if (hour == 0) 12 else hour}:${time.minute.toString().padStart(2, '0')}"
}

/** 오늘이면 `오늘`, 그 밖에는 `10월 25일` */
internal fun formatDay(
    date: LocalDate,
    today: LocalDate,
): String = if (date == today) "오늘" else "${date.monthValue}월 ${date.dayOfMonth}일"

/** 칼로리 정수, 천 단위 쉼표. `1,240` */
internal fun formatKcal(kcal: BigDecimal): String = DecimalFormat("#,##0").format(kcal.setScale(0, RoundingMode.HALF_UP))

/** 영양소 그램 숫자. 소수 한 자리까지, 끝의 0은 지운다. `148`, `84.5` */
internal fun formatGrams(grams: BigDecimal): String = grams.setScale(1, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

/**
 * 인분 표기. M4 인분 칩이 저장하는 g과 같은 규칙([portionOf])을 쓴다. 기준 중량 [baseGrams]의 ½·1·1½·2배(홀수 기준은 반올림한 g)와
 * 같을 때만 `½인분`, `1인분`, `1½인분`, `2인분`이고, 그 밖이거나 기준 중량이 없으면 null이다.
 * 확인·수정 화면과 상세가 같은 식사를 같은 인분으로 보이게 하려는 것이다.
 */
internal fun portionLabel(
    grams: Int,
    baseGrams: Int?,
): String? = portionOf(grams, baseGrams)?.label

/** 양 표기. 인분을 쓸 수 있으면 `1인분 · 400g`, 아니면 `400g` */
internal fun amountLabel(
    grams: Int,
    baseGrams: Int?,
): String = portionLabel(grams, baseGrams)?.let { "$it · ${grams}g" } ?: "${grams}g"
