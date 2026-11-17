package com.nyamnyam.feature.meal.ui.mealentry

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.textSelectionRange
import androidx.compose.ui.text.TextRange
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

/**
 * 후보 줄과 키패드 칸의 높이. 시안은 44이지만 [com.nyamnyam.designsystem.g.G_DESIGN_SCALE]로 1.2배가 되어 48dp가 된다.
 * 40으로 줄여 후보 세 개, 그램 카드, 키패드, 단추가 360×800dp 화면(상태 표시줄·내비게이션 막대 제외)에 스크롤 없이 들어가게 한다.
 */
private val SheetRowHeight = 40.dp
private val SheetGap = 4.dp

/** 영양 정보가 없는 음식에서 그램 카드와 키패드를 흐리게 보이는 투명도. 시안 `.off`의 .35다 */
private const val OFF_ALPHA = 0.35f

/** 시트의 그램 카드 테스트 태그 */
internal const val MEAL_GRAM_CARD_TAG = "mealGramCard"
internal const val MEAL_GRAM_CURSOR_TAG = "mealGramCursor"

/**
 * 음식 하나를 고치는 시트(A안). 위에서부터 머리 행(이름·kcal), 후보 목록과 `다른 음식 검색`, 그램 카드, 키패드, 단추다.
 * 후보를 고르거나 그램을 쳐도 시트 안에서만 바뀌고, `확인`을 눌러야 [onConfirm]으로 목록에 반영된다. 바깥을 눌러 닫으면 아무것도 바뀌지 않는다.
 * 빼기와 담기는 시트가 내려간 뒤 실행한다. `다른 음식 검색`은 시트를 닫지 않고 곧바로 [onSearch]를 부른다.
 * 그래서 화면이 음식 찾기로 바뀌어도 시트는 열린 채로 남고, 경로가 맡겨 둔 상태([MealConfirmStateKeeper])로 뒤로 돌아오면 고른 후보와 친 그램째 다시 열린다.
 *
 * @param candidates 이 음식이 온 사진 인식 영역의 후보. 사진 후보가 없는 음식이면 비어 있고 `다른 음식 검색`만 보인다
 * @param onSearch `다른 음식 검색`. 바꾸기 모드의 음식 찾기를 연다
 * @param adding 검색에서 고른 음식을 담는 시트. 후보 목록 없이 `취소` · `담기`만 둔다
 */
@Composable
internal fun MealPortionSheet(
    food: MealEntryFood,
    onConfirm: (MealFoodChoice) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    onSearch: () -> Unit = {},
    candidates: List<MealCandidateOption> = emptyList(),
    adding: Boolean = false,
) {
    val initialRank = candidates.selectedRankOf(food)
    var chosenRank by rememberSaveable(food.key) { mutableStateOf<Int?>(null) }
    var text by rememberSaveable(food.key) { mutableStateOf(food.gramsInput.orEmpty()) }
    var fresh by rememberSaveable(food.key) { mutableStateOf(true) }
    var afterClose by remember { mutableStateOf<(() -> Unit)?>(null) }
    val chosen = chosenRank?.let { rank -> candidates.firstOrNull { it.rank == rank } }
    val name = chosen?.name ?: food.name
    val known = (chosen?.catalogId ?: food.catalogId.takeIf { chosen == null }) != null
    val per100g = chosen?.nutritionPer100g ?: food.nutritionPer100g
    val grams = validGrams(text).takeIf { known }
    val showError = known && text.isNotEmpty() && grams == null
    val nutrition = per100g.forGrams(text.toIntOrNull() ?: 0)
    val choose: (MealCandidateOption) -> Unit = { candidate ->
        chosenRank = candidate.rank.takeIf { it != initialRank }
        // 회원이 이 시트에서 그램을 친 뒤면 친 그램을 지키고, 아니면 고른 후보의 추정 그램으로 바꾼다
        if (fresh) {
            text = if (chosenRank == null) food.gramsInput.orEmpty() else candidate.grams?.toString().orEmpty()
        }
    }
    GSheet(onDismiss = {
        afterClose?.invoke()
        onDismiss()
    }) {
        val sheet = this
        SheetHeader(name, kcal = if (grams != null) formatNumber(nutrition.kcal) else "-")
        if (!adding) {
            CandidateGroup(
                candidates = candidates,
                selectedRank = chosenRank ?: initialRank,
                onChoose = choose,
                onSearch = onSearch,
            )
        }
        GramCard(text, showError, nutrition, known, fresh)
        MealGramKeypad(enabled = known, onKey = { key ->
            text = typeGramKey(if (fresh) "" else text, key)
            fresh = false
        }, onDelete = {
            text = text.dropLast(1)
            fresh = false
        })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GButton(if (adding) "취소" else "빼기", onClick = {
                if (!adding) afterClose = onDelete
                sheet.dismiss()
            }, modifier = Modifier.weight(1f), tone = GButtonTone.Neutral, horizontalPadding = 12.dp)
            GButton(if (adding) "담기" else "확인", onClick = {
                if (!known || grams != null) {
                    val choice = MealFoodChoice(rank = chosenRank, grams = grams)
                    // 담기는 검색 화면을 닫으므로 전환이 끝난 뒤 반영한다.
                    if (adding) afterClose = { onConfirm(choice) } else onConfirm(choice)
                    sheet.dismiss()
                }
            }, modifier = Modifier.weight(1.5f), enabled = !known || grams != null, horizontalPadding = 12.dp)
        }
    }
}

/**
 * 머리 행(시안 A `.shd`). 왼쪽 음식 이름, 오른쪽 kcal. 범위 밖이거나 빈 입력이거나 영양 정보가 없으면 kcal은 `-`다.
 * 이름 위 작은 라벨은 두지 않는다. 후보 목록이 들어온 시트가 작은 화면에서 스크롤 없이 들어가야 하기 때문이다.
 */
@Composable
private fun SheetHeader(
    name: String,
    kcal: String,
) {
    val colors = GTheme.colors
    val type = GTheme.typography
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        GText(
            name,
            Modifier.weight(1f),
            style = type.body.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(verticalAlignment = Alignment.Bottom) {
            GText(kcal, style = type.body.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold).gNum())
            GText(" kcal", style = type.small.copy(fontSize = 11.5.sp), color = colors.muted)
        }
    }
}

/**
 * 후보 라디오 목록과 맨 아래 `다른 음식 검색`을 회색 묶음 하나에 붙인다. 고른 줄은 연한 파랑 바탕과 진한 파랑 글자다.
 * 각 줄 오른쪽은 `100g당 160kcal`이다. 그램을 직접 친 뒤에는 추정 그램이 실제 그램과 달라지므로 100g당 값을 쓴다.
 */
@Composable
private fun CandidateGroup(
    candidates: List<MealCandidateOption>,
    selectedRank: Int?,
    onChoose: (MealCandidateOption) -> Unit,
    onSearch: () -> Unit,
) {
    val colors = GTheme.colors
    val type = GTheme.typography
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.neutral),
    ) {
        candidates.forEachIndexed { index, candidate ->
            val selected = candidate.rank == selectedRank
            if (index > 0) Spacer(Modifier.fillMaxWidth().height(1.dp).background(colors.surface))
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(SheetRowHeight)
                    .background(if (selected) colors.primarySoft else colors.transparent)
                    .selectable(selected = selected, role = Role.RadioButton, onClick = { onChoose(candidate) })
                    .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioMark(selected)
                GText(
                    candidate.name,
                    Modifier.weight(1f),
                    style = type.body.copy(fontSize = 14.5.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium),
                    color = if (selected) colors.primaryInk else colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                GText(
                    if (candidate.catalogId == null) "영양 정보 없음" else "100g당 ${formatKcal(candidate.nutritionPer100g.kcal)}",
                    style = type.small.copy(fontSize = 12.sp).gNum(),
                    color = if (selected) colors.primaryInk else colors.muted,
                    maxLines = 1,
                )
            }
        }
        if (candidates.isNotEmpty()) Spacer(Modifier.fillMaxWidth().height(1.dp).background(colors.surface))
        Row(
            Modifier
                .fillMaxWidth()
                .height(SheetRowHeight)
                .clickable(role = Role.Button, onClick = onSearch)
                .padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GIcon("search", null, tint = colors.primaryInk, size = 18.dp)
            GText("다른 음식 검색", style = type.body.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold), color = colors.primaryInk)
        }
    }
}

/** 시안 `.rd`: 지름 20, 흰 바탕에 2 회색 테두리. 고르면 진한 파랑 6 테두리다 */
@Composable
private fun RadioMark(selected: Boolean) {
    val colors = GTheme.colors
    Box(
        Modifier
            .size(20.dp)
            .background(colors.surface, CircleShape)
            .border(if (selected) 6.dp else 2.dp, if (selected) colors.primaryInk else colors.controlBorder, CircleShape),
    )
}

/** S3-c 그램 카드: 숫자 + g, 아래에 탄·단·지. 범위 밖이면 빨간 테두리와 범위 문구, 영양 정보가 없으면 흐리게 꺼진다 */
@Composable
private fun GramCard(
    text: String,
    showError: Boolean,
    nutrition: MealNutrition,
    known: Boolean,
    fresh: Boolean,
) {
    val colors = GTheme.colors
    val type = GTheme.typography
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .alpha(if (known) 1f else OFF_ALPHA)
            .background(colors.neutral, shape)
            .then(if (showError) Modifier.border(1.5.dp, colors.danger, shape) else Modifier)
            .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 6.dp)
            .testTag(MEAL_GRAM_CARD_TAG),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            GText(
                if (known) text.ifEmpty { "0" } else "-",
                Modifier
                    .background(if (known && fresh && text.isNotEmpty()) colors.primarySoft else colors.transparent)
                    .semantics {
                        if (known) textSelectionRange = TextRange(if (fresh) 0 else text.length, text.length)
                        if (known) stateDescription = "양을 입력하고 있어요"
                    },
                style = type.body.copy(fontSize = 38.sp, lineHeight = 44.sp, fontWeight = FontWeight.ExtraBold).gNum(),
                color =
                    when {
                        showError -> colors.danger
                        text.isEmpty() || !known -> colors.muted
                        else -> colors.text
                    },
            )
            if (known) MealGramCursor(showError)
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
            MealMacroNumbers(if (known) nutrition else MealNutrition.ZERO, detailed = true)
        }
    }
}

/** 운동 키패드와 같은 2×28dp 커서다. 애니메이션을 끄면 계속 켜 둔다. */
@Composable
private fun MealGramCursor(showError: Boolean) {
    val resolver = LocalContext.current.contentResolver

    fun animationsOff() = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    var off by remember(resolver) { mutableStateOf(animationsOff()) }
    DisposableEffect(resolver) {
        val observer =
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    off = animationsOff()
                }
            }
        resolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        off = animationsOff()
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    val opacity =
        if (off) {
            null
        } else {
            rememberInfiniteTransition(label = "mealGramCursor").animateFloat(
                initialValue = 1f,
                targetValue = 0f,
                animationSpec =
                    infiniteRepeatable(
                        keyframes {
                            durationMillis = 1000
                            1f at 0
                            1f at 499
                            0f at 500
                            0f at 999
                        },
                    ),
                label = "mealGramCursorOpacity",
            )
        }
    Box(
        Modifier
            .size(width = 2.dp, height = 28.dp)
            .graphicsLayer { alpha = opacity?.value ?: 1f }
            .background(if (showError) GTheme.colors.danger else GTheme.colors.primaryInk)
            .testTag(MEAL_GRAM_CURSOR_TAG),
    )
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

/** 운동 키패드와 같은 모양을 meal 안에서 그려 feature 사이 의존을 피한다. 꺼지면 흐려지고 눌리지 않는다. */
@Composable
private fun MealGramKeypad(
    enabled: Boolean,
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
    Column(Modifier.alpha(if (enabled) 1f else OFF_ALPHA), verticalArrangement = Arrangement.spacedBy(SheetGap)) {
        listOf("123", "456", "789", " 0 ").forEachIndexed { rowIndex, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEachIndexed { columnIndex, key ->
                    val deleting = rowIndex == 3 && columnIndex == 2
                    val modifier = Modifier.weight(1f).height(SheetRowHeight)
                    if (key == ' ' && !deleting) {
                        Spacer(modifier)
                    } else {
                        Box(
                            modifier
                                .background(GTheme.colors.neutral, RoundedCornerShape(12.dp))
                                .clickable(enabled = enabled, role = Role.Button) { if (deleting) onDelete() else onKey(key) }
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
