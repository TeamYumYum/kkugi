package com.nyamnyam.feature.workout.ui.exercisestats

import androidx.annotation.StringRes
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.Equipment
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// 운동별 기록(W53-W57)의 표시 규칙. 날짜는 한국 날짜다

private val SEOUL: ZoneId = ZoneId.of("Asia/Seoul")
private val MONTH_DAY = DateTimeFormatter.ofPattern("M월 d일", Locale.KOREAN)
private val SHORT_DAY = DateTimeFormatter.ofPattern("M/d", Locale.KOREAN)
private val SHORT_DAY_WEEK = DateTimeFormatter.ofPattern("M/d E", Locale.KOREAN)

/** "10월 27일" */
internal fun LocalDate.statsMonthDay(): String = MONTH_DAY.format(this)

/** 그래프 아래 "10/27" */
internal fun LocalDate.statsShort(): String = SHORT_DAY.format(this)

/** 날짜별 줄 "10/27 화" */
internal fun LocalDate.statsShortWithDay(): String = SHORT_DAY_WEEK.format(this)

/** PR을 세운 시각의 한국 날짜 "10월 14일" */
internal fun String.statsAchievedDay(): String = MONTH_DAY.format(OffsetDateTime.parse(this).atZoneSameInstant(SEOUL))

/** 82.50 → "82.5" */
internal fun BigDecimal.statsKg(): String = stripTrailingZeros().toPlainString()

/** 볼륨 "3,260". 소수는 반올림한다 */
internal fun BigDecimal.statsVolume(): String =
    NumberFormat.getIntegerInstance(Locale.KOREA).format(setScale(0, RoundingMode.HALF_UP).toLong())

@StringRes
internal fun BodyPart.labelRes(): Int =
    when (this) {
        BodyPart.LOWER_BODY -> R.string.exercise_body_lower
        BodyPart.BACK -> R.string.exercise_body_back
        BodyPart.CHEST -> R.string.exercise_body_chest
        BodyPart.SHOULDER -> R.string.exercise_body_shoulder
        BodyPart.ARM -> R.string.exercise_body_arm
        BodyPart.CORE -> R.string.exercise_body_core
        BodyPart.CARDIO -> R.string.exercise_body_cardio
    }

@StringRes
internal fun Equipment.labelRes(): Int =
    when (this) {
        Equipment.BARBELL -> R.string.exercise_equipment_barbell
        Equipment.DUMBBELL -> R.string.exercise_equipment_dumbbell
        Equipment.CABLE -> R.string.exercise_equipment_cable
        Equipment.MACHINE -> R.string.exercise_equipment_machine
        Equipment.SMITH_MACHINE -> R.string.exercise_equipment_smith
        Equipment.PLATE -> R.string.exercise_equipment_plate
        Equipment.BODYWEIGHT -> R.string.exercise_equipment_bodyweight
    }
