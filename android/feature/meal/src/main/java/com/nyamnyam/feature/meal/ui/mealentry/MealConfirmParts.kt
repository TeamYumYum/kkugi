package com.nyamnyam.feature.meal.ui.mealentry

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GBanner
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GChip
import com.nyamnyam.designsystem.g.GFootBar
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GListCard
import com.nyamnyam.designsystem.g.GSheet
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTextField
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.gNum
import com.nyamnyam.feature.meal.ui.MEAL_BODY_TOP
import java.math.RoundingMode

/** M3 사진 높이와 모서리. 모눈 테두리(`.hero`) 없이 사진만 폭을 채운다 */
private val PhotoHeight = 160.dp
private val PhotoRadius = 16.dp

/** M3 제목 `.h` 20px, M4 음식 이름 17px */
private val ConfirmTitleSize = 20.sp
private val SheetNameSize = 17.sp

/** 끼니·시각 칩 테두리. 회색 바탕 위에서 흰 칩이 묻히지 않게 한다 */
private val MealTimeChipBorder = 1.dp

private val TotalSize = 15.sp
private val ChipGap = 6.dp
private val FoodRowGap = 6.dp
private val GramChipHeight = 22.dp
private val GramChipRadius = 7.dp
private val GramChipPadding = 9.dp
private val GramChipGap = 3.dp
private val GramSize = 12.5.sp
private val GramIconSize = 11.dp

/** 이름 영역의 최소 터치 높이 */
private val FoodNameMinHeight = 44.dp
private val MacroBarHeight = 6.dp
private val MacroBarRadius = 3.dp
private val MacroBarGap = 2.dp
private const val KCAL_PER_GRAM_CARB_PROTEIN = 4f
private const val KCAL_PER_GRAM_FAT = 9f

/** 음식 행의 탄단지 막대 테스트 태그 */
internal const val MEAL_MACRO_BAR_TAG = "mealMacroBar"

/**
 * M3 화면이 부르는 동작. 식사 수정(에이전트 E)도 같은 묶음으로 [MealConfirmScreen]을 쓴다.
 *
 * @property onMealTimeApplied 끼니·시각 시트의 `적용`. 시각은 `HH:mm`이다
 * @property isTimeValid 시트의 시각 입력이 오늘 00:00부터 지금까지인지. 아니면 `적용`이 꺼진다
 * @property onGramsApplied M4 `적용`. 목록에 있는 음식만 부른다
 * @property onFoodReplace 음식 이름과 M4 `다른 음식으로`. 바꾸기 모드의 M5를 연다
 * @property onFindFood `다른 음식 찾기`. 담기 모드의 M5를 연다
 */
internal class MealConfirmActions(
    val onBack: () -> Unit,
    val onMealTimeApplied: (MealType, String) -> Unit,
    val isTimeValid: (String) -> Boolean,
    val onGramsApplied: (key: String, grams: Int) -> Unit,
    val onFoodRemoved: (key: String) -> Unit,
    val onFoodReplace: (key: String) -> Unit,
    val onFindFood: () -> Unit,
    val onSave: () -> Unit,
)

/**
 * 사진 인식 탐지 하나(HTML `food(120,true)`의 `.tag`와 `.box`). 서버가 아직 주지 않아 화면에 그리지 않는다.
 *
 * @property bounds 사진 안 위치(0~1 비율)
 */
internal data class MealPhotoDetection(
    val label: String,
    val confidencePercent: Int,
    val bounds: Rect,
)

/**
 * M3 배치 전체: 상단 바와 끼니·시각 칩, 라벨과 제목, 사진, 음식 카드, 저장 실패 배너, `저장하기`.
 * 음식 행을 누르면 M4 시트를, 칩을 누르면 끼니·시각 시트를 이 안에서 연다.
 * 사용: `MealConfirmScreen(label = "사진에서 찾은 음식", foods, mealType, timeInput, isSaving, saveError, actions,
 * photo = { MealConfirmPhoto(bitmap) })`. 사진이 없는 화면은 [photo]를 주지 않는다.
 * [canSave]는 `저장하기`를 켤 조건이다. 기본은 담은 음식이 있을 때이며, 식사 수정은 바뀐 것이 있을 때만 켠다.
 */
@Composable
internal fun MealConfirmScreen(
    label: String,
    foods: List<MealEntryFood>,
    mealType: MealType,
    timeInput: String,
    isSaving: Boolean,
    saveError: String?,
    actions: MealConfirmActions,
    modifier: Modifier = Modifier,
    photo: (@Composable () -> Unit)? = null,
    canSave: Boolean = foods.isNotEmpty(),
) {
    var sheetFoodKey by rememberSaveable { mutableStateOf<String?>(null) }
    var timeSheetOpen by rememberSaveable { mutableStateOf(false) }
    var footHeight by rememberSaveable { mutableIntStateOf(0) }
    val footHeightDp = with(LocalDensity.current) { footHeight.toDp() }
    Box(modifier.fillMaxSize().background(GTheme.colors.background)) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = GTheme.spacing.gutter, end = GTheme.spacing.gutter, top = MEAL_BODY_TOP, bottom = footHeightDp),
            verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
        ) {
            MealConfirmTopBar(mealType, timeInput, actions.onBack, onMealTimeClick = { timeSheetOpen = true }, enabled = !isSaving)
            MealConfirmHeading(label, mealConfirmTitle(foods.map { it.name }))
            photo?.invoke()
            MealFoodCard(
                foods,
                onFoodClick = { sheetFoodKey = it },
                onFoodReplace = actions.onFoodReplace,
                onFindFood = actions.onFindFood,
                enabled = !isSaving,
            )
        }
        MealConfirmFoot(
            saving = isSaving,
            canSave = canSave,
            saveError = saveError,
            onSave = actions.onSave,
            modifier = Modifier.align(Alignment.BottomCenter).onSizeChanged { footHeight = it.height },
        )
    }
    val sheetFood = foods.firstOrNull { it.key == sheetFoodKey }
    if (sheetFood != null && !isSaving) {
        val close = { sheetFoodKey = null }
        MealPortionSheet(
            food = sheetFood,
            onReplace = {
                close()
                actions.onFoodReplace(sheetFood.key)
            },
            onApply = { grams -> actions.onGramsApplied(sheetFood.key, grams) },
            onDelete = { actions.onFoodRemoved(sheetFood.key) },
            onDismiss = close,
        )
    }
    if (timeSheetOpen && !isSaving) {
        MealTimeSheet(
            mealType = mealType,
            timeInput = timeInput,
            isTimeValid = actions.isTimeValid,
            onApply = actions.onMealTimeApplied,
            onDismiss = { timeSheetOpen = false },
        )
    }
}

/**
 * M3 `nav(BACK, '', 칩)`: 왼쪽 뒤로, 오른쪽 `.chip` `저녁 · 오후 6:42` + `down` 14.
 * 칩은 흰 바탕에 1 #E9ECEF 테두리, 글자는 기본 글자색 600이라 회색 바탕 위에서도 누를 수 있는 단추로 보인다.
 * 사용: `MealConfirmTopBar(mealType, timeInput, onBack, onChipClick)`
 */
@Composable
internal fun MealConfirmTopBar(
    mealType: MealType,
    timeInput: String,
    onBack: () -> Unit,
    onMealTimeClick: () -> Unit,
    enabled: Boolean = true,
) {
    val colors = GTheme.colors
    GAppBar(
        title = "",
        onBack = onBack,
        action = {
            GChip(
                text = mealTimeChipText(mealType, timeInput),
                selected = false,
                onClick = onMealTimeClick,
                modifier = Modifier.border(MealTimeChipBorder, colors.line, CircleShape),
                enabled = enabled,
                trailingIcon = "down",
                containerColor = colors.surface,
                contentColor = colors.text,
            )
        },
    )
}

/** M3 `.lbl` 라벨과 `.h`(20px) 제목. 제목이 null이면(담은 음식이 없음) 라벨만 둔다. 사용: `MealConfirmHeading("사진에서 찾은 음식", title)` */
@Composable
internal fun MealConfirmHeading(
    label: String,
    title: String?,
) {
    Column {
        GText(label, style = GTheme.typography.lbl, color = GTheme.colors.muted)
        if (title != null) GText(title, style = GTheme.typography.heading.copy(fontSize = ConfirmTitleSize))
    }
}

/**
 * 사진만 폭을 채워 높이 [height], 모서리 16으로 둔다. 모눈 테두리(`GHero`)는 쓰지 않는다. 사진이 없으면 같은 크기의 연한 파랑 바탕만 보인다.
 * 사용: M3 `MealPhotoHero { 사진 }`, M6 `MealPhotoHero(height = 170.dp, alpha = .9f) { 사진 }`.
 */
@Composable
internal fun MealPhotoHero(
    modifier: Modifier = Modifier,
    height: Dp = PhotoHeight,
    alpha: Float = 1f,
    photo: (@Composable (Modifier) -> Unit)? = null,
) {
    val frame =
        modifier
            .fillMaxWidth()
            .height(height)
            .alpha(alpha)
            .clip(RoundedCornerShape(PhotoRadius))
            .background(GTheme.colors.primarySoft)
    if (photo != null) photo(frame) else Spacer(frame)
}

/**
 * M3 사진 영역. 촬영 미리보기를 잘라 넣는다. [detections](인식 이름표·탐지 상자)는 데이터가 생기면 넘기며 지금은 그리지 않는다.
 * 사용: `MealConfirmPhoto(bitmap)`.
 */
@Composable
internal fun MealConfirmPhoto(
    preview: Bitmap?,
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") detections: List<MealPhotoDetection>? = null,
) {
    MealPhotoHero(modifier, photo = preview?.let { bitmap -> { frame -> BitmapPhoto(bitmap, frame) } })
}

@Composable
internal fun BitmapPhoto(
    bitmap: Bitmap,
    modifier: Modifier,
) {
    Image(bitmap.asImageBitmap(), contentDescription = "식사 사진", modifier = modifier, contentScale = ContentScale.Crop)
}

/**
 * 순서는 합계, 음식 행들, `다른 음식 찾기`다. 음식 이름만 한 줄로 줄이고, 그램 칸과 kcal은 고정한다.
 * 영양 정보는 얇은 막대와 숫자로 나눈다. 이름과 연필을 누르면 [onFoodReplace]를, 그램 칸과 행의 나머지를 누르면 [onFoodClick]을 부른다.
 */
@Composable
internal fun MealFoodCard(
    foods: List<MealEntryFood>,
    onFoodClick: (key: String) -> Unit,
    onFoodReplace: (key: String) -> Unit,
    onFindFood: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = GTheme.colors
    val type = GTheme.typography
    GListCard(modifier.fillMaxWidth()) {
        item {
            GText("합계", Modifier.weight(1f))
            GText(
                formatKcal(foods.totalNutrition().kcal),
                style = type.body.copy(fontSize = TotalSize, fontWeight = FontWeight.Bold).gNum(),
            )
        }
        foods.forEach { food ->
            item(onClick = if (enabled) ({ onFoodClick(food.key) }) else null) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(FoodRowGap)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            FoodName(food.name, enabled, onClick = { onFoodReplace(food.key) })
                        }
                        if (food.catalogId != null) {
                            GramChip(foodAmountText(food.grams) ?: "양을 정해 주세요", enabled, onClick = { onFoodClick(food.key) })
                            GText(
                                formatKcal(food.nutrition.kcal),
                                style = type.body.copy(fontWeight = FontWeight.Bold).gNum(),
                                maxLines = 1,
                            )
                        }
                    }
                    if (food.catalogId == null) {
                        GText("영양 정보 없음", style = type.small, color = colors.muted)
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            MacroBar(food.nutrition, Modifier.fillMaxWidth())
                            MealMacroNumbers(food.nutrition)
                        }
                    }
                }
            }
        }
        link("다른 음식 찾기", onClick = { if (enabled) onFindFood() }, icon = "plus")
    }
}

/** 이름이 길면 이름만 줄이고 연필은 늘 보인다. 터치 영역은 높이 [FoodNameMinHeight] 이상이다. */
@Composable
private fun FoodName(
    name: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .heightIn(min = FoodNameMinHeight)
            .clickable(enabled = enabled, onClickLabel = "음식 바꾸기", role = Role.Button, onClick = onClick),
        horizontalArrangement = Arrangement.spacedBy(GramChipGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GText(
            name,
            Modifier.weight(1f, fill = false),
            style = GTheme.typography.option.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        GIcon("edit", null, tint = GTheme.colors.muted, size = GramIconSize)
    }
}

@Composable
private fun GramChip(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .height(GramChipHeight)
            .clip(RoundedCornerShape(GramChipRadius))
            .background(GTheme.colors.neutral)
            .clickable(enabled = enabled, onClickLabel = "양 고치기", role = Role.Button, onClick = onClick)
            .padding(horizontal = GramChipPadding),
        horizontalArrangement = Arrangement.spacedBy(GramChipGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GText(
            text,
            style =
                GTheme.typography.body
                    .copy(fontSize = GramSize, fontWeight = FontWeight.SemiBold)
                    .gNum(),
        )
        GIcon("edit", null, tint = GTheme.colors.muted, size = GramIconSize)
    }
}

/** 조각의 너비는 칼로리 비율이다. 0g은 생략하고, 숫자는 막대 아래에서 읽는다. */
@Composable
internal fun MacroBar(
    nutrition: MealNutrition,
    modifier: Modifier = Modifier,
) {
    val grams = listOf(nutrition.carbohydrateG, nutrition.proteinG, nutrition.fatG)
    val kcal = grams.mapIndexed { index, g -> g.toFloat() * if (index == 2) KCAL_PER_GRAM_FAT else KCAL_PER_GRAM_CARB_PROTEIN }
    val sum = kcal.sum()
    val parts = macroParts()
    val description = parts.indices.joinToString(", ") { "${parts[it].first} ${grams[it].setScale(0, RoundingMode.HALF_UP)}g" }
    Row(
        modifier
            .height(MacroBarHeight)
            .clip(RoundedCornerShape(MacroBarRadius))
            .background(if (sum > 0f) GTheme.colors.transparent else GTheme.colors.line)
            .testTag(MEAL_MACRO_BAR_TAG)
            .semantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(MacroBarGap),
    ) {
        if (sum > 0f) {
            parts.indices.filter { kcal[it] > 0f }.forEach { index ->
                Box(Modifier.weight(kcal[index] / sum).fillMaxHeight().background(parts[index].second))
            }
        }
    }
}

/** 목록은 정수와 짧은 이름을, 입력 시트는 소수 한 자리와 전체 이름을 쓴다. */
@Composable
internal fun MealMacroNumbers(
    nutrition: MealNutrition,
    detailed: Boolean = false,
) {
    val grams = listOf(nutrition.carbohydrateG, nutrition.proteinG, nutrition.fatG)
    val parts = macroParts()
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        parts.forEachIndexed { index, (name, color) ->
            val value = grams[index].setScale(if (detailed) 1 else 0, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(if (detailed) 6.dp else 5.dp).background(color, CircleShape))
                val style = GTheme.typography.small.copy(fontSize = 11.sp)
                GText(if (detailed) name else listOf("탄", "단", "지")[index], style = style, color = GTheme.colors.muted)
                GText("${value}g", style = style.copy(fontWeight = FontWeight.SemiBold).gNum(), color = GTheme.colors.subtleText)
            }
        }
    }
}

/** 숫자 줄과 막대가 같은 순서·색을 쓰도록 한 곳에 둔다 */
@Composable
private fun macroParts(): List<Pair<String, Color>> =
    listOf("탄수화물" to GTheme.colors.carb, "단백질" to GTheme.colors.protein, "지방" to GTheme.colors.fat)

/**
 * M3 `.foot`의 `저장하기`. 저장 중이거나 담은 음식이 없으면 `.cta.off`이고 문구는 그대로다.
 * 저장 실패는 `.foot` 바로 위 `.banner` 한 줄로 보인다. 사용: `MealConfirmFoot(saving, canSave, saveError, onSave)`.
 */
@Composable
internal fun MealConfirmFoot(
    saving: Boolean,
    canSave: Boolean,
    saveError: String?,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
    text: String = "저장하기",
) {
    Column(modifier.fillMaxWidth()) {
        if (saveError != null) GBanner(saveError, Modifier.padding(horizontal = GTheme.spacing.gutter))
        GFootBar {
            GButton(text, onSave, enabled = !saving && canSave)
        }
    }
}

/**
 * 끼니·시각 시트. HTML에는 없지만 끼니와 시각을 고르는 것은 요구사항이라 G 시트로 만든다.
 * 제목 `언제 먹었나요?`(17/700), 끼니 칩 4개(한 줄), 시각 입력(`.field`, `HH:mm`), `적용`.
 * 사용: `MealTimeSheet(mealType, timeInput, isTimeValid, onApply = { type, time -> }, onDismiss)`.
 */
@Composable
internal fun MealTimeSheet(
    mealType: MealType,
    timeInput: String,
    isTimeValid: (String) -> Boolean,
    onApply: (MealType, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var type by rememberSaveable { mutableStateOf(mealType) }
    var time by rememberSaveable { mutableStateOf(timeInput) }
    val valid = isTimeValid(time)
    GSheet(onDismiss = onDismiss) {
        GText("언제 먹었나요?", style = GTheme.typography.body.copy(fontSize = SheetNameSize, fontWeight = FontWeight.Bold))
        Row(horizontalArrangement = Arrangement.spacedBy(ChipGap)) {
            MealType.entries.forEach { entry ->
                GChip(entry.label, selected = entry == type, onClick = { type = entry }, modifier = Modifier.weight(1f))
            }
        }
        GTextField(
            value = time,
            // 숫자 키보드에는 `:`가 없다. 숫자만 모아 둘째 자리 뒤에 `:`를 넣는다(1930 → 19:30)
            onValueChange = { time = formatTimeInput(it) },
            label = "먹은 시각",
            labelVisible = false,
            isError = time.isNotEmpty() && !valid,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        GButton(
            "적용",
            onClick = {
                onApply(type, time)
                dismiss()
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = valid,
        )
    }
}

private const val TIME_DIGITS = 4

/** 시각 입력칸 값: 숫자만 4자리까지 모으고, 3자리 이상이면 둘째 자리 뒤에 `:`를 넣는다. 예: `1930` → `19:30`, `19:3` → `19:3` */
internal fun formatTimeInput(input: String): String {
    val digits = input.filter(Char::isDigit).take(TIME_DIGITS)
    return if (digits.length > 2) digits.take(2) + ":" + digits.drop(2) else digits
}
