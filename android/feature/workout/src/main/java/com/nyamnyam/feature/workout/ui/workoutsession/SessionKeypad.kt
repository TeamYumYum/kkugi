package com.nyamnyam.feature.workout.ui.workoutsession

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GSheet
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.gNum
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.DURATION_RANGE
import com.nyamnyam.feature.workout.data.model.REPS_RANGE
import com.nyamnyam.feature.workout.data.model.SessionExercise
import com.nyamnyam.feature.workout.data.model.validInt
import com.nyamnyam.feature.workout.data.model.validWeight

// 세트 값 키패드. W5′-1 메모의 "가운데 숫자를 눌러 직접 입력"을 체중(C5′-1)·그램(M21′) 키패드와 같은 모양으로 그린다

/** 키패드를 연 곳. [edit]이면 끝낸 세트 고치기 창(W5′-2)의 칸이고, 아니면 지금 세트 카드의 칸이다 */
internal data class KeypadTarget(
    val edit: Boolean,
    val field: InputField,
)

/** 화면 회전과 프로세스 재생성에도 열린 키패드가 남도록 문자열로 저장한다 */
internal fun KeypadTarget.encode(): String = "${if (edit) "edit" else "set"}:${field.name}"

internal fun decodeKeypadTarget(text: String?): KeypadTarget? {
    val parts = text?.split(":")?.takeIf { it.size == 2 } ?: return null
    val field = InputField.entries.find { it.name == parts[1] } ?: return null
    return KeypadTarget(edit = parts[0] == "edit", field = field)
}

/**
 * 세트 값 키패드 시트. 머리에 "3세트 무게"와 종목 이름, 큰 입력칸(`.kdisp`), 범위 안내, 3열 키패드(`.kp`), "취소"와 "적용"이다.
 * 처음 값은 휠의 지금 값이며, 첫 키가 그 값을 덮어 쓴다. 범위(D27) 밖이면 입력칸을 빨갛게 하고 이유를 적고 "적용"을 끈다(C5′-1과 같은 방식).
 * 무게만 소수점 키가 있다. 시간은 초로 적는다
 */
@Composable
internal fun SetValueKeypadSheet(
    setNumber: Int,
    exercise: SessionExercise,
    field: InputField,
    initial: String,
    onApply: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by rememberSaveable { mutableStateOf(initial) }
    var fresh by rememberSaveable { mutableStateOf(true) }
    val valid = keypadValid(field, text)
    val showError = text.isNotEmpty() && !valid && !text.endsWith(".")
    val colors = GTheme.colors
    val label = stringResource(field.labelText(exercise.weightType))
    GSheet(onDismiss = onDismiss) {
        val sheet = this
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            GText(
                stringResource(R.string.session_keypad_title, setNumber, label),
                Modifier.weight(1f),
                style = GTheme.typography.body.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold),
            )
            GText(exercise.exerciseName, style = GTheme.typography.small.copy(fontSize = 11.5.sp), color = colors.muted, maxLines = 1)
        }
        val shape = RoundedCornerShape(16.dp)
        Row(
            Modifier
                .fillMaxWidth()
                .background(if (showError) SessionColors.errorSoft else colors.neutral, shape)
                .then(if (showError) Modifier.border(1.5.dp, colors.danger, shape) else Modifier)
                .padding(horizontal = 14.dp, vertical = 8.dp)
                .semantics(mergeDescendants = true) {
                    contentDescription = "$label $text"
                    liveRegion = LiveRegionMode.Polite
                },
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.Bottom,
        ) {
            GText(
                text,
                style =
                    GTheme.typography.body
                        .copy(fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 38.sp)
                        .gNum(),
                maxLines = 1,
            )
            Box(
                Modifier
                    .padding(start = 2.dp, bottom = 5.dp)
                    .size(width = 2.dp, height = 28.dp)
                    .background(if (showError) colors.danger else colors.primaryInk),
            )
            GText(
                stringResource(field.unitText(exercise.weightType)),
                Modifier.padding(start = 4.dp, bottom = 5.dp),
                style = GTheme.typography.body.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold),
            )
        }
        if (showError) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(SessionIcons.alert, null, Modifier.size(14.dp), tint = SessionColors.errorInk)
                GText(
                    stringResource(field.keypadError()),
                    style = GTheme.typography.small.copy(fontWeight = FontWeight.SemiBold),
                    color = SessionColors.errorInk,
                )
            }
        } else {
            GText(
                stringResource(field.keypadHint()),
                Modifier.fillMaxWidth(),
                style = GTheme.typography.small.copy(fontSize = 11.5.sp),
                color = colors.muted,
                textAlign = TextAlign.Center,
            )
        }
        Keypad(
            decimal = field == InputField.WEIGHT,
            onKey = { key ->
                text = typeKey(field, if (fresh) "" else text, key)
                fresh = false
            },
            onDelete = {
                text = text.dropLast(1)
                fresh = false
            },
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GText(
                stringResource(R.string.session_keypad_cancel),
                Modifier
                    .heightIn(min = 52.dp)
                    .clickable(role = Role.Button) { sheet.dismiss() }
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                style = GTheme.typography.chip,
                color = colors.primaryInk,
            )
            GButton(
                stringResource(R.string.session_keypad_apply),
                {
                    onApply(text)
                    sheet.dismiss()
                },
                Modifier.weight(1f),
                enabled = valid,
            )
        }
    }
}

/** `.kp`: 3열, 간격 6, 높이 44, 모서리 12, 회색 바탕, 19px 700. 왼쪽 아래는 무게일 때만 소수점이다 */
@Composable
private fun Keypad(
    decimal: Boolean,
    onKey: (Char) -> Unit,
    onDelete: () -> Unit,
) {
    val rows = listOf("123", "456", "789")
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { key -> KeypadKey(key.toString(), Modifier.weight(1f)) { onKey(key) } }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (decimal) {
                KeypadKey(".", Modifier.weight(1f)) { onKey('.') }
            } else {
                Spacer(Modifier.weight(1f))
            }
            KeypadKey("0", Modifier.weight(1f)) { onKey('0') }
            val delete = stringResource(R.string.session_keypad_delete)
            Box(
                Modifier
                    .weight(1f)
                    .height(44.dp)
                    .background(GTheme.colors.neutral, RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button, onClickLabel = delete, onClick = onDelete)
                    .semantics { contentDescription = delete },
                contentAlignment = Alignment.Center,
            ) {
                Icon(SessionIcons.backspace, null, Modifier.size(20.dp), tint = GTheme.colors.text)
            }
        }
    }
}

@Composable
private fun KeypadKey(
    key: String,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .height(44.dp)
            .background(GTheme.colors.neutral, RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        GText(
            key,
            style =
                GTheme.typography.body
                    .copy(fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    .gNum(),
        )
    }
}

/** 키 하나를 더한 문자열. 자리 수 상한을 넘거나 둘째 소수점·소수 셋째 자리는 받지 않는다. 앞자리 0 하나는 새 숫자로 바뀐다 */
internal fun typeKey(
    field: InputField,
    text: String,
    key: Char,
): String {
    if (key == '.') {
        if (field != InputField.WEIGHT || '.' in text) return text
        return if (text.isEmpty()) "0." else "$text."
    }
    if (!key.isDigit()) return text
    val dot = text.indexOf('.')
    if (dot >= 0 && text.length - dot > WEIGHT_DECIMALS) return text
    val next = if (text == "0") key.toString() else text + key
    return if (next.length > field.maxChars()) text else next
}

internal fun keypadValid(
    field: InputField,
    text: String,
): Boolean =
    when (field) {
        InputField.WEIGHT -> validWeight(text, required = true)
        InputField.REPS -> validInt(text, REPS_RANGE, required = true)
        InputField.DURATION -> validInt(text, DURATION_RANGE, required = true)
    }

private fun InputField.maxChars(): Int =
    when (this) {
        InputField.WEIGHT -> WEIGHT_MAX_CHARS
        InputField.REPS -> REPS_MAX_CHARS
        InputField.DURATION -> DURATION_MAX_CHARS
    }

private fun InputField.keypadHint(): Int =
    when (this) {
        InputField.WEIGHT -> R.string.session_keypad_weight_hint
        InputField.REPS -> R.string.session_keypad_reps_hint
        InputField.DURATION -> R.string.session_keypad_duration_hint
    }

private fun InputField.keypadError(): Int =
    when (this) {
        InputField.WEIGHT -> R.string.session_keypad_weight_error
        InputField.REPS -> R.string.session_keypad_reps_error
        InputField.DURATION -> R.string.session_keypad_duration_error
    }

/** "1000.25"까지 */
private const val WEIGHT_MAX_CHARS = 7

/** 범위를 넘는 한 자리(1000회, 100000초)까지 받아 무엇이 틀렸는지 보이게 한다(M21′-오류와 같은 방식) */
private const val REPS_MAX_CHARS = 4
private const val DURATION_MAX_CHARS = 6
private const val WEIGHT_DECIMALS = 2
