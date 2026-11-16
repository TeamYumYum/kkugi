package com.nyamnyam.feature.meal.ui.mealentry

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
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
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.gNum
import com.nyamnyam.feature.meal.ui.mealdetail.formatGrams
import com.nyamnyam.core.designsystem.KkugiGDimenTokens as D

/** M3 사진 높이와 모서리. 모눈 테두리(`.hero`) 없이 사진만 폭을 채운다 */
private val PhotoHeight = 160.dp
private val PhotoRadius = 16.dp

/** 사진 전체를 보여 줄 때의 최대 높이. 360 폭 화면에서 4:3 가로 사진이 줄지 않는 값이다(S15P31E101-689, 시안의 고정 120에서 이탈) */
internal val PhotoMaxHeight = 240.dp

/** M3 제목 `.h` 20px, M4 음식 이름 17px */
private val ConfirmTitleSize = 20.sp
private val SheetNameSize = 17.sp

/** 끼니·시각 칩 테두리. 회색 바탕 위에서 흰 칩이 묻히지 않게 한다 */
private val MealTimeChipBorder = 1.dp

private val TotalSize = 15.sp
private val ChipGap = 6.dp
private val FoodRowGap = 6.dp
private val GramSize = 13.sp
private val ChevronSize = 16.dp

private const val FOOD_CLICK_LABEL = "음식 고치기"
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
 * @property onFoodConfirmed 음식 시트의 `확인`. 시트에서 고른 후보와 그램을 이때 목록에 반영한다
 * @property onFoodReplace 음식 시트의 `다른 음식 검색`. 바꾸기 모드의 M5를 연다. 시트는 열린 채로 두므로, 경로가 확인 화면을
 *   [MealConfirmStateKeeper]로 감싸면 M5에서 뒤로 돌아올 때 같은 시트가 다시 열린다
 * @property onFindFood `다른 음식 찾기`. 담기 모드의 M5를 연다
 */
internal class MealConfirmActions(
    val onBack: () -> Unit,
    val onMealTimeApplied: (MealType, String) -> Unit,
    val isTimeValid: (String) -> Boolean,
    val onFoodConfirmed: (key: String, choice: MealFoodChoice) -> Unit,
    val onFoodRemoved: (key: String) -> Unit,
    val onFoodReplace: (key: String) -> Unit,
    val onFindFood: () -> Unit,
    val onSave: () -> Unit,
)

/**
 * M3 배치 전체: 상단 바와 끼니·시각 칩, 라벨과 제목, 사진, 음식 카드, 저장 실패 배너, `저장하기`.
 * 음식 행을 누르면 음식 시트를, 칩을 누르면 끼니·시각 시트를 이 안에서 연다.
 * 사용: `MealConfirmScreen(label = "사진에서 찾은 음식", foods, mealType, timeInput, isSaving, saveError, actions,
 * photo = { _, _ -> MealConfirmPhoto(bitmap) })`. 사진이 없는 화면은 [photo]를 주지 않는다.
 * [detections]는 사진의 탐지 상자다. 상자와 이어진 행에 같은 번호를 달고, [photo]에 시트를 연 행의 상자를 고른 상태로 넘긴다.
 * [photo]가 받은 상자 누름 동작은 그 행을 누른 것과 같이 음식 시트를 연다.
 * [canSave]는 `저장하기`를 켤 조건이다. 기본은 담은 음식이 있을 때이며, 식사 수정은 바뀐 것이 있을 때만 켠다.
 * [candidatesOf]는 음식 시트에 보일 사진 인식 후보다. 사진 후보가 없는 화면은 주지 않는다.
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
    photo: (@Composable (detections: List<MealPhotoDetection>, onBoxClick: (key: String) -> Unit) -> Unit)? = null,
    canSave: Boolean = foods.isNotEmpty(),
    candidatesOf: (MealEntryFood) -> List<MealCandidateOption> = { emptyList() },
    detections: List<MealPhotoDetection> = emptyList(),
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
                .padding(start = GTheme.spacing.gutter, end = GTheme.spacing.gutter, bottom = footHeightDp),
            verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
        ) {
            MealConfirmTopBar(mealType, timeInput, actions.onBack, onMealTimeClick = { timeSheetOpen = true }, enabled = !isSaving)
            MealConfirmHeading(label, mealConfirmTitle(foods.map { it.name }))
            photo?.invoke(
                detections.map { it.copy(active = it.key == sheetFoodKey) },
                { key -> if (!isSaving) sheetFoodKey = key },
            )
            MealFoodCard(
                foods,
                onFoodClick = { sheetFoodKey = it },
                onFindFood = actions.onFindFood,
                enabled = !isSaving,
                numbers = detections.associate { it.key to it.number },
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
            onConfirm = { choice -> actions.onFoodConfirmed(sheetFood.key, choice) },
            onDelete = { actions.onFoodRemoved(sheetFood.key) },
            onDismiss = close,
            onSearch = { actions.onFoodReplace(sheetFood.key) },
            candidates = candidatesOf(sheetFood),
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
        padHorizontal = false,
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
 * 사용: M3 사진 없음 `MealPhotoHero()`, M6 `MealPhotoHero(height = 170.dp, alpha = .9f) { 사진 }`. M3 사진은 [MealConfirmPhoto]가 비율대로 그린다.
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
 * M3 사진 영역. 사진을 자르지 않고 전체를 보여 준다(S15P31E101-689). 사진 틀은 사진과 같은 비율이며, 모눈 테두리 없이 폭을 채우고
 * 높이가 [PhotoMaxHeight]를 넘으면 높이를 맞추고 가운데에 둔다. 틀과 사진의 비율이 같으므로 틀 안의 점은
 * `정규화 좌표 × 틀 크기`로 사진 좌표에 대응한다. [detections]가 있으면 같은 틀 위에 탐지 상자 층을 겹치고, 상자를 누르면 [onBoxClick]을 부른다.
 * 사진이 없으면 [MealPhotoHero]의 빈 틀을 둔다. 사용: `MealConfirmPhoto(bitmap)`.
 */
@Composable
internal fun MealConfirmPhoto(
    preview: Bitmap?,
    modifier: Modifier = Modifier,
    detections: List<MealPhotoDetection>? = null,
    onBoxClick: (key: String) -> Unit = {},
) {
    if (preview == null || preview.width <= 0 || preview.height <= 0) {
        MealPhotoHero(modifier)
        return
    }
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .heightIn(max = PhotoMaxHeight)
                .aspectRatio(preview.width.toFloat() / preview.height)
                .clip(RoundedCornerShape(PhotoRadius)),
        ) {
            Image(
                preview.asImageBitmap(),
                contentDescription = "식사 사진",
                modifier = Modifier.fillMaxSize(),
                // 틀의 비율이 사진과 같으므로 FillBounds는 자르지도 늘이지도 않고 틀과 사진 좌표를 일치시킨다
                contentScale = ContentScale.FillBounds,
            )
            if (!detections.isNullOrEmpty()) MealPhotoBoxLayer(detections, onBoxClick, Modifier.fillMaxSize())
        }
    }
}

@Composable
internal fun BitmapPhoto(
    bitmap: Bitmap,
    modifier: Modifier,
) {
    Image(bitmap.asImageBitmap(), contentDescription = "식사 사진", modifier = modifier, contentScale = ContentScale.Crop)
}

/**
 * 순서는 합계, 음식 행들, `다른 음식 찾기`다. 음식 행 첫 줄은 이름(한 줄 말줄임), 오른쪽에 그램·kcal·꺾쇠다.
 * 둘째 줄은 얇은 탄단지 막대와 숫자 줄이고, 영양 정보가 없으면 `영양 정보 없음`이다. 행 어디를 눌러도 [onFoodClick]으로 같은 음식 시트가 열린다.
 * [numbers]에 있는 행은 이름 앞에 사진 상자와 같은 번호 배지를 단다.
 */
@Composable
internal fun MealFoodCard(
    foods: List<MealEntryFood>,
    onFoodClick: (key: String) -> Unit,
    onFindFood: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    numbers: Map<String, Int> = emptyMap(),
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
                // 행의 누름 동작은 목록 카드가 단다. 누름 설명은 병합될 때 자식의 것을 쓰므로 여기서 붙인다.
                // 눌리지 않을 때(저장 중) 붙이면 누를 수 있는 행으로 읽히므로 붙이지 않는다
                Column(
                    Modifier
                        .weight(1f)
                        .then(if (enabled) Modifier.semantics { onClick(label = FOOD_CLICK_LABEL, action = null) } else Modifier),
                    verticalArrangement = Arrangement.spacedBy(FoodRowGap),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        numbers[food.key]?.let { MealBoxBadge(it, active = false) }
                        GText(
                            food.name,
                            Modifier.weight(1f),
                            style = type.option.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (food.catalogId != null) {
                            GText(
                                foodAmountText(food.grams) ?: "양을 정해 주세요",
                                style = type.body.copy(fontSize = GramSize, fontWeight = FontWeight.Medium).gNum(),
                                color = colors.subtleText,
                                maxLines = 1,
                            )
                            GText(
                                formatKcal(food.nutrition.kcal),
                                style = type.body.copy(fontWeight = FontWeight.Bold).gNum(),
                                maxLines = 1,
                            )
                        }
                        GIcon("chev", null, tint = colors.controlBorder, size = ChevronSize)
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
    val description = parts.indices.joinToString(", ") { "${parts[it].first} ${formatGrams(grams[it])}g" }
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

/** 목록은 짧은 이름을, 입력 시트는 전체 이름을 쓴다. 숫자는 어느 쪽이나 [formatGrams]로 소수 한 자리까지 쓴다. */
@Composable
internal fun MealMacroNumbers(
    nutrition: MealNutrition,
    detailed: Boolean = false,
) {
    val grams = listOf(nutrition.carbohydrateG, nutrition.proteinG, nutrition.fatG)
    val parts = macroParts()
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        parts.forEachIndexed { index, (name, color) ->
            val value = formatGrams(grams[index])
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
    var time by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(timeInput, TextRange(timeInput.length)))
    }
    val valid = isTimeValid(time.text)
    val error =
        when {
            time.text.isEmpty() -> null
            time.text.length < 5 -> "시각을 네 자리로 끝까지 입력해 주세요"
            parseMealTime(time.text) == null -> "00:00~23:59 사이의 시각을 입력해 주세요"
            !valid -> "오늘 00:00부터 지금까지의 시각을 입력해 주세요"
            else -> null
        }
    GSheet(onDismiss = onDismiss) {
        GText("언제 먹었나요?", style = GTheme.typography.body.copy(fontSize = SheetNameSize, fontWeight = FontWeight.Bold))
        Row(horizontalArrangement = Arrangement.spacedBy(ChipGap)) {
            MealType.entries.forEach { entry ->
                GChip(entry.label, selected = entry == type, onClick = { type = entry }, modifier = Modifier.weight(1f))
            }
        }
        val interactionSource = remember { MutableInteractionSource() }
        val focused by interactionSource.collectIsFocusedAsState()
        val colors = GTheme.colors
        val shape = RoundedCornerShape(GTheme.radius.field)
        val ring =
            when {
                error != null -> colors.danger
                focused -> colors.primary
                else -> colors.line
            }
        BasicTextField(
            value = time,
            // 숫자 키보드에는 `:`가 없다. 숫자만 모아 둘째 자리 뒤에 `:`를 넣는다(1930 → 19:30)
            onValueChange = { next ->
                val formatted = formatTimeInput(next.text)
                time = if (formatted == next.text) next else TextFieldValue(formatted, TextRange(formatted.length))
            },
            modifier =
                Modifier.fillMaxWidth().semantics {
                    contentDescription = "먹은 시각"
                    if (error != null) error(error)
                },
            textStyle = GTheme.typography.input.copy(color = colors.text),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            interactionSource = interactionSource,
            cursorBrush = SolidColor(colors.primaryInk),
            decorationBox = { innerTextField ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = GTheme.spacing.inputHeight)
                        .clip(shape)
                        .background(colors.surface)
                        .border(D.FIELD_RING.dp, ring, shape)
                        .padding(horizontal = D.FIELD_PADDING_H.dp, vertical = D.FIELD_PADDING_V.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    innerTextField()
                }
            },
        )
        if (error != null) GText(error, style = GTheme.typography.caption, color = colors.danger)
        GButton(
            "적용",
            onClick = {
                onApply(type, time.text)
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
