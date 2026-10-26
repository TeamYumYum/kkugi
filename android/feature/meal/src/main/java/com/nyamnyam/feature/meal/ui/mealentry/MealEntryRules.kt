package com.nyamnyam.feature.meal.ui.mealentry

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Clock
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle

private val korea = ZoneId.of("Asia/Seoul")
private val timeFormat = DateTimeFormatter.ofPattern("HH:mm").withResolverStyle(ResolverStyle.STRICT)

enum class MealType(
    val label: String,
) {
    BREAKFAST("아침"),
    LUNCH("점심"),
    DINNER("저녁"),
    SNACK("간식"),
}

fun defaultMealType(time: LocalTime): MealType =
    when {
        !time.isBefore(LocalTime.of(6, 0)) && time.isBefore(LocalTime.of(9, 0)) -> MealType.BREAKFAST
        !time.isBefore(LocalTime.of(11, 0)) && time.isBefore(LocalTime.of(14, 0)) -> MealType.LUNCH
        !time.isBefore(LocalTime.of(17, 0)) && time.isBefore(LocalTime.of(19, 0)) -> MealType.DINNER
        else -> MealType.SNACK
    }

fun validGrams(input: String): Int? =
    if (input.isNotEmpty() && input.all(Char::isDigit)) {
        input.toIntOrNull()?.takeIf { it in 1..5000 }
    } else {
        null
    }

fun parseMealTime(input: String): LocalTime? =
    try {
        if (input.length != 5) null else LocalTime.parse(input, timeFormat)
    } catch (_: DateTimeParseException) {
        null
    }

fun validMealDateTime(
    dateTime: LocalDateTime,
    clock: Clock,
): Boolean = validMealDateTime(dateTime, ZonedDateTime.now(clock).withZoneSameInstant(korea).toLocalDateTime())

fun validMealDateTime(
    dateTime: LocalDateTime,
    now: LocalDateTime,
): Boolean = dateTime.toLocalDate() == now.toLocalDate() && !dateTime.isAfter(now)

fun currentMealTime(clock: Clock = Clock.system(korea)): LocalDateTime =
    ZonedDateTime
        .now(clock)
        .withZoneSameInstant(korea)
        .toLocalDateTime()
        .withSecond(0)
        .withNano(0)

fun formatMealTime(time: LocalTime): String = time.format(timeFormat)

data class MealNutrition(
    val kcal: BigDecimal,
    val carbohydrateG: BigDecimal,
    val proteinG: BigDecimal,
    val fatG: BigDecimal,
) {
    companion object {
        val ZERO = MealNutrition(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO)
    }
}

fun MealNutrition.forGrams(grams: Int): MealNutrition {
    val factor = BigDecimal.valueOf(grams.toLong()).movePointLeft(2)
    return MealNutrition(
        kcal.multiply(factor).setScale(0, RoundingMode.HALF_UP),
        carbohydrateG.multiply(factor).setScale(1, RoundingMode.HALF_UP),
        proteinG.multiply(factor).setScale(1, RoundingMode.HALF_UP),
        fatG.multiply(factor).setScale(1, RoundingMode.HALF_UP),
    )
}

operator fun MealNutrition.plus(other: MealNutrition): MealNutrition =
    MealNutrition(
        kcal + other.kcal,
        carbohydrateG + other.carbohydrateG,
        proteinG + other.proteinG,
        fatG + other.fatG,
    )
