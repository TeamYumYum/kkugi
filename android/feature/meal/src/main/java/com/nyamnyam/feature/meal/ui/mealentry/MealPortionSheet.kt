package com.nyamnyam.feature.meal.ui.mealentry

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GSheet
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.gNum

/** 그램 입력을 고치기와 담기에서 공유한다. 화면을 바꾸는 동작은 시트가 내려간 뒤 실행한다. */
@Composable
internal fun MealPortionSheet(
    food: MealEntryFood,
    onReplace: () -> Unit,
    onApply: (grams: Int) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    adding: Boolean = false,
) {
    var text by rememberSaveable(food.key) { mutableStateOf(food.gramsInput.orEmpty()) }
    var fresh by rememberSaveable(food.key) { mutableStateOf(true) }
    var afterClose by remember { mutableStateOf<(() -> Unit)?>(null) }
    val grams = validGrams(text)
    val showError = text.isNotEmpty() && grams == null
    val known = food.catalogId != null
    val nutrition = food.nutritionPer100g.forGrams(text.toIntOrNull() ?: 0)
    val colors = GTheme.colors
    val type = GTheme.typography
    GSheet(onDismiss = {
        afterClose?.invoke()
        onDismiss()
    }) {
        val sheet = this
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                GText(if (adding) "음식 찾기" else "담은 음식", style = type.small, color = colors.muted)
                GText(
                    food.name,
                    style = type.body.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (known) {
                Row(verticalAlignment = Alignment.Bottom) {
                    GText(
                        if (grams != null) formatNumber(nutrition.kcal) else "-",
                        style = type.body.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold).gNum(),
                    )
                    GText(" kcal", style = type.small.copy(fontSize = 11.5.sp), color = colors.muted)
                }
            }
        }
        if (known) {
            val shape = RoundedCornerShape(16.dp)
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(colors.neutral, shape)
                    .then(if (showError) Modifier.border(1.5.dp, colors.danger, shape) else Modifier)
                    .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    GText(
                        text.ifEmpty { "0" },
                        style = type.body.copy(fontSize = 40.sp, lineHeight = 48.sp, fontWeight = FontWeight.ExtraBold).gNum(),
                        color =
                            if (showError) {
                                colors.danger
                            } else if (text.isEmpty()) {
                                colors.muted
                            } else {
                                colors.text
                            },
                    )
                    GText(
                        "g",
                        style = type.body.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
                        color = if (showError) colors.danger else colors.muted,
                    )
                }
                if (showError) {
                    GText(
                        "1~5000g 사이로 입력해 주세요",
                        style = type.small.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold),
                        color = colors.danger,
                    )
                } else {
                    MealMacroNumbers(nutrition, detailed = true)
                }
            }
        } else {
            GText("영양 정보가 없어 양은 따로 받지 않아요", style = type.small, color = colors.muted)
        }
        if (!adding) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Row(
                    Modifier.clickable(role = Role.Button) {
                        afterClose = onReplace
                        sheet.dismiss()
                    },
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GIcon("sync", null, tint = colors.primaryInk, size = 13.dp)
                    GText("다른 음식으로", style = type.body.copy(fontSize = 12.sp), color = colors.primaryInk)
                }
            }
        }
        if (known) {
            MealGramKeypad(onKey = { key ->
                text = typeGramKey(if (fresh) "" else text, key)
                fresh = false
            }, onDelete = {
                text = text.dropLast(1)
                fresh = false
            })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GButton(if (adding) "취소" else "이 음식 빼기", onClick = {
                if (!adding) afterClose = onDelete
                sheet.dismiss()
            }, modifier = Modifier.weight(1f), tone = GButtonTone.Neutral, horizontalPadding = 12.dp)
            if (known) {
                GButton(if (adding) "담기" else "적용", onClick = {
                    if (grams != null) {
                        // 담기는 검색 화면을 닫으므로 전환이 끝난 뒤 반영한다.
                        if (adding) afterClose = { onApply(grams) } else onApply(grams)
                        sheet.dismiss()
                    }
                }, modifier = Modifier.weight(1.2f), enabled = grams != null, horizontalPadding = 12.dp)
            }
        }
    }
}

/** 범위 밖 입력도 오류를 읽을 수 있도록 다섯 자리까지 받는다. 앞의 0은 다음 숫자로 바뀐다. */
internal fun typeGramKey(
    text: String,
    key: Char,
): String {
    if (key !in '0'..'9') return text
    val next = if (text == "0") key.toString() else text + key
    return if (next.length <= 5) next else text
}

/** 운동 키패드와 같은 모양을 meal 안에서 그려 feature 사이 의존을 피한다. */
@Composable
private fun MealGramKeypad(
    onKey: (Char) -> Unit,
    onDelete: () -> Unit,
) {
    val backspace =
        remember {
            ImageVector
                .Builder("MealBackspace", 24.dp, 24.dp, 24f, 24f)
                .apply {
                    listOf("M9 6h11v12H9l-6-6z", "M12.5 9.5l5 5M17.5 9.5l-5 5").forEach { path ->
                        addPath(
                            PathParser().parsePathString(path).toNodes(),
                            stroke = SolidColor(Color.Black),
                            strokeLineWidth = 2f,
                            strokeLineCap = StrokeCap.Round,
                            strokeLineJoin = StrokeJoin.Round,
                        )
                    }
                }.build()
        }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("123", "456", "789", " 0 ").forEachIndexed { rowIndex, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEachIndexed { columnIndex, key ->
                    val deleting = rowIndex == 3 && columnIndex == 2
                    val modifier = Modifier.weight(1f).height(44.dp)
                    if (key == ' ' && !deleting) {
                        Spacer(modifier)
                    } else {
                        Box(
                            modifier
                                .background(GTheme.colors.neutral, RoundedCornerShape(12.dp))
                                .clickable(role = Role.Button) { if (deleting) onDelete() else onKey(key) }
                                .then(if (deleting) Modifier.semantics { contentDescription = "그램 지우기" } else Modifier),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (deleting) {
                                Icon(backspace, null, Modifier.size(20.dp), tint = GTheme.colors.text)
                            } else {
                                GText(
                                    key.toString(),
                                    style =
                                        GTheme.typography.body
                                            .copy(fontSize = 19.sp, fontWeight = FontWeight.Bold)
                                            .gNum(),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
