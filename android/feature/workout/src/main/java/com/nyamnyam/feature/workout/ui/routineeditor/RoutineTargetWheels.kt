package com.nyamnyam.feature.workout.ui.routineeditor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GChip
import com.nyamnyam.designsystem.g.GSheet
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.GWheelPicker
import com.nyamnyam.designsystem.g.gNum
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.WEIGHT_MAX
import com.nyamnyam.feature.workout.data.model.validWeight
import java.math.BigDecimal

/** 무게 휠과 직접 입력의 끝. 저장 규칙과 같은 1,000kg이다. */
internal val WEIGHT_WHEEL_MAX = WEIGHT_MAX
private val WEIGHT_WHEEL_STEP = BigDecimal("2.5")

private const val MINUTE_WHEEL_MAX = 180
private const val SECOND_STEP = 5
private const val SECONDS_PER_MINUTE = 60

/** 시간 시트의 빠른 선택(분) */
internal val QUICK_MINUTES = listOf(10, 20, 30)

/**
 * 무게 휠의 값. 0부터 1,000kg까지 2.5kg 칸이다(D28 처음 칸). 칸에 없는 지금 값은 D27 범위 안이면 끼워 넣는다.
 */
internal fun weightWheelValues(current: String): List<BigDecimal> {
    val grid = generateSequence(BigDecimal.ZERO) { it + WEIGHT_WHEEL_STEP }.takeWhile { it <= WEIGHT_WHEEL_MAX }.toList()
    val now = current.trim().toBigDecimalOrNull()?.takeIf { validWeight(current, required = true) }
    return if (now == null || grid.any { it.compareTo(now) == 0 }) grid else (grid + now).sorted()
}

/** 직접 적은 무게. 0부터 1,000kg, 소수 둘째 자리까지만 받는다 */
internal fun parseWheelWeight(typed: String): BigDecimal? =
    typed.trim().toBigDecimalOrNull()?.takeIf { validWeight(typed, required = true) && it <= WEIGHT_WHEEL_MAX }

/** 무게 직접 입력은 숫자와 소수점 하나, 정수 네 자리(최대 1,000)와 소수 둘째 자리까지만 받는다(S15P31E101-742) */
internal fun weightTypedInput(text: String): String {
    val kept = text.filter { it.isDigit() || it == '.' }
    val dot = kept.indexOf('.')
    if (dot < 0) return kept.take(WEIGHT_INTEGER_DIGITS)
    val fraction = kept.substring(dot + 1).filter(Char::isDigit).take(WEIGHT_FRACTION_DIGITS)
    return kept.take(dot).take(WEIGHT_INTEGER_DIGITS) + "." + fraction
}

private const val WEIGHT_INTEGER_DIGITS = 4
private const val WEIGHT_FRACTION_DIGITS = 2

/** 분 휠은 0-180분, 초 휠은 5초 칸이다(D28). 칸에 없는 지금 값은 끼워 넣는다 */
internal fun minuteWheelValues(current: Int): List<Int> = ((0..MINUTE_WHEEL_MAX) + current).distinct().sorted()

internal fun secondWheelValues(current: Int): List<Int> = ((0 until SECONDS_PER_MINUTE step SECOND_STEP) + current).distinct().sorted()

/** 초를 분과 초로 나눈다. 빈 값이나 숫자가 아니면 0분 0초다 */
internal fun splitDuration(seconds: String): Pair<Int, Int> {
    val total = seconds.trim().toIntOrNull()?.coerceAtLeast(0) ?: 0
    return total / SECONDS_PER_MINUTE to total % SECONDS_PER_MINUTE
}

/** "10:00", "0:45". 빈 값이면 null이다 */
internal fun clockText(seconds: String): String? {
    if (seconds.trim().toIntOrNull() == null) return null
    val (minutes, rest) = splitDuration(seconds)
    return "$minutes:${rest.toString().padStart(2, '0')}"
}

private fun BigDecimal.plain(): String = stripTrailingZeros().toPlainString()

/**
 * 세트 표의 값 칸(`tbox` 모양). 누르면 휠 시트를 연다. 값이 없으면 [placeholder]를 흐리게 보인다.
 * 보조기술은 "세트 무게" 같은 이름과 지금 값을 읽고 단추로 다룬다
 */
@Composable
internal fun PickerBox(
    text: String?,
    placeholder: String,
    unit: String,
    width: Dp,
    enabled: Boolean,
    isError: Boolean,
    description: String,
    onClick: () -> Unit,
) {
    val colors = GTheme.colors
    val shape = RoundedCornerShape(10.dp)
    val shown = text ?: placeholder
    Row(
        Modifier
            .width(width)
            .height(34.dp)
            .clip(shape)
            .background(colors.surface)
            .border(1.5.dp, if (isError) colors.danger else colors.line, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = description
                stateDescription = shown + unit
            }.padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GText(
            shown,
            style =
                GTheme.typography.input
                    .copy(fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    .gNum(),
            color = if (text == null) colors.disabled else colors.text,
        )
        if (unit.isNotEmpty()) GText(unit, Modifier.padding(start = 2.dp), style = t4Style(), color = colors.muted)
    }
}

/**
 * 무게 고르기. 0-1,000kg 2.5kg 칸 휠이고, 가운데 숫자를 눌러 직접 적는다. "적용"을 눌러야 세트에 들어간다.
 * 빈 무게로 열면 0kg에서 시작한다
 */
@Composable
internal fun WeightWheelSheet(
    title: String,
    current: String,
    onApply: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by rememberSaveable { mutableStateOf(current.trim().ifEmpty { "0" }) }
    var invalid by rememberSaveable { mutableStateOf(false) }
    val values = remember(value) { weightWheelValues(value) }
    val selected = value.toBigDecimalOrNull()
    val index = values.indexOfFirst { selected != null && it.compareTo(selected) == 0 }.coerceAtLeast(0)
    GSheet(onDismiss = onDismiss, title = title) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GWheelPicker(
                    values = values.map { it.plain() },
                    selectedIndex = index,
                    onSelectedIndexChange = {
                        value = values[it].plain()
                        invalid = false
                    },
                    contentDescription = title,
                    modifier = Modifier.width(120.dp),
                    unit = stringResource(R.string.routine_weight_unit),
                    directInputFilter = ::weightTypedInput,
                    onDirectInput = { typed ->
                        val parsed = parseWheelWeight(typed)
                        invalid = parsed == null
                        if (parsed != null) value = parsed.plain()
                    },
                    viewportHeight = 138.dp,
                )
                GText(
                    stringResource(R.string.routine_weight_unit),
                    Modifier.padding(start = 4.dp),
                    style = GTheme.typography.body,
                    color = GTheme.colors.muted,
                )
            }
        }
        if (invalid) ErrorLine(stringResource(R.string.w_routine_weight_wheel_error))
        GButton(
            text = stringResource(R.string.w_routine_rest_apply),
            onClick = {
                onApply(value)
                dismiss()
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * 유산소 시간 고르기. 분 휠과 초 휠을 따로 굴리고, 10·20·30분 단추로 한 번에 정한다. 초안에는 초로 넘긴다(서버 단위는 초).
 * 0분 0초는 적용할 수 없다(D27 1초 이상)
 */
@Composable
internal fun DurationWheelSheet(
    title: String,
    current: String,
    onApply: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val (startMinutes, startSeconds) = remember { splitDuration(current) }
    var minutes by rememberSaveable { mutableIntStateOf(startMinutes) }
    var seconds by rememberSaveable { mutableIntStateOf(startSeconds) }
    val minuteValues = remember(minutes) { minuteWheelValues(minutes) }
    val secondValues = remember(seconds) { secondWheelValues(seconds) }
    val total = minutes * SECONDS_PER_MINUTE + seconds
    val minuteUnit = stringResource(R.string.w_routine_minute_unit)
    val secondUnit = stringResource(R.string.w_routine_second_unit)
    GSheet(onDismiss = onDismiss, title = title) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QUICK_MINUTES.forEach { quick ->
                GChip(
                    text = stringResource(R.string.w_routine_quick_minutes, quick),
                    selected = minutes == quick && seconds == 0,
                    onClick = {
                        minutes = quick
                        seconds = 0
                    },
                )
            }
        }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GWheelPicker(
                    values = minuteValues.map { it.toString() },
                    selectedIndex = minuteValues.indexOf(minutes),
                    onSelectedIndexChange = { minutes = minuteValues[it] },
                    contentDescription = minuteUnit,
                    modifier = Modifier.width(72.dp),
                    unit = minuteUnit,
                    viewportHeight = 138.dp,
                )
                GText(minuteUnit, Modifier.padding(start = 4.dp, end = 16.dp), style = GTheme.typography.body, color = GTheme.colors.muted)
                GWheelPicker(
                    values = secondValues.map { it.toString().padStart(2, '0') },
                    selectedIndex = secondValues.indexOf(seconds),
                    onSelectedIndexChange = { seconds = secondValues[it] },
                    contentDescription = secondUnit,
                    modifier = Modifier.width(72.dp),
                    unit = secondUnit,
                    viewportHeight = 138.dp,
                )
                GText(secondUnit, Modifier.padding(start = 4.dp), style = GTheme.typography.body, color = GTheme.colors.muted)
            }
        }
        if (total == 0) ErrorLine(stringResource(R.string.w_routine_duration_zero))
        GButton(
            text = stringResource(R.string.w_routine_rest_apply),
            onClick = {
                onApply(total.toString())
                dismiss()
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = total > 0,
        )
    }
}
