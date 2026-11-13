package com.nyamnyam.feature.meal.ui.mealentry

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GBanner
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GChip
import com.nyamnyam.designsystem.g.GFootBar
import com.nyamnyam.designsystem.g.GHero
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GListCard
import com.nyamnyam.designsystem.g.GSheet
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTextField
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.gNum
import java.math.BigDecimal

/** M3 사진 높이(`food(120,true)`)와 사진 모서리(`.food` 12), `.hero` 안쪽 여백 10 */
private val PhotoHeight = 120.dp
private val PhotoRadius = 12.dp
private val PhotoHeroPadding = 10.dp

/** 사진 전체를 보여 줄 때의 최대 높이. 360 폭 화면에서 4:3 가로 사진이 줄지 않는 값이다(S15P31E101-689, 시안의 고정 120에서 이탈) */
internal val PhotoMaxHeight = 240.dp

/** `.bd`의 위 여백 6. 좌우 18은 [GTheme.spacing.gutter]다 */
private val BodyTopPadding = 6.dp

/** M3 제목 `.h` 20px, M4 음식 이름 17px, 카드 밖 문장의 좌우 4 */
private val ConfirmTitleSize = 20.sp
private val SheetNameSize = 17.sp
private val SentencePadding = 4.dp

/** M4 회색 카드 안쪽 `12px 14px`, 행 사이 `margin-top:8px`, 무게 버튼 34, 아이콘 16, 간격 12 */
private val AmountCardPaddingV = 12.dp
private val AmountCardPaddingH = 14.dp
private val AmountRowGap = 8.dp
private val StepButtonSize = 34.dp
private val StepIconSize = 16.dp
private val StepGap = 12.dp
private val WeightSize = 18.sp
private val TotalSize = 15.sp

/** M4 칩 사이 6, 버튼 사이 8, `다른 음식으로` 아이콘 15와 간격 4, 행 오른쪽 `chev` 13 */
private val ChipGap = 6.dp
private val ButtonGap = 8.dp
private val LinkIconSize = 15.dp
private val LinkGap = 4.dp
private val ChevronSize = 13.dp

/** `.row` 간격 10 */
private val RowGap = 10.dp

/**
 * M3 화면이 부르는 동작. 식사 수정(에이전트 E)도 같은 묶음으로 [MealConfirmScreen]을 쓴다.
 *
 * @property onMealTimeApplied 끼니·시각 시트의 `적용`. 시각은 `HH:mm`이다
 * @property isTimeValid 시트의 시각 입력이 오늘 00:00부터 지금까지인지. 아니면 `적용`이 꺼진다
 * @property onGramsApplied M4 `적용`. 목록에 있는 음식만 부른다
 * @property onFoodReplace M4 `다른 음식으로`. 바꾸기 모드의 M5를 연다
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
 * M3 배치 전체: 상단 바와 끼니·시각 칩, 라벨과 제목, 사진, 음식 카드, 영양·목표 문장, 저장 실패 배너, `저장하기`.
 * 음식 행을 누르면 M4 시트를, 칩을 누르면 끼니·시각 시트를 이 안에서 연다.
 * 사용: `MealConfirmScreen(label = "사진에서 찾은 음식", foods, mealType, timeInput, todayKcal, targetKcal, isSaving, saveError, actions,
 * photo = { MealConfirmPhoto(bitmap) })`. 사진이 없는 화면은 [photo]를 주지 않는다.
 * [canSave]는 `저장하기`를 켤 조건이다. 기본은 담은 음식이 있을 때이며, 식사 수정은 바뀐 것이 있을 때만 켠다.
 */
@Composable
internal fun MealConfirmScreen(
    label: String,
    foods: List<MealEntryFood>,
    mealType: MealType,
    timeInput: String,
    todayKcal: BigDecimal?,
    targetKcal: BigDecimal?,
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
                .padding(start = GTheme.spacing.gutter, end = GTheme.spacing.gutter, top = BodyTopPadding, bottom = footHeightDp),
            verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
        ) {
            MealConfirmTopBar(mealType, timeInput, actions.onBack, onMealTimeClick = { timeSheetOpen = true }, enabled = !isSaving)
            MealConfirmHeading(label, mealConfirmTitle(foods.map { it.name }))
            photo?.invoke()
            MealFoodCard(foods, onFoodClick = { sheetFoodKey = it }, onFindFood = actions.onFindFood, enabled = !isSaving)
            MealNutritionSentence(foods.totalNutrition(), todayKcal, targetKcal)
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

/** M3 `nav(BACK, '', 칩)`: 왼쪽 뒤로, 오른쪽 `.chip` `저녁 · 오후 6:42` + `down` 14. 사용: `MealConfirmTopBar(mealType, timeInput, onBack, onChipClick)` */
@Composable
internal fun MealConfirmTopBar(
    mealType: MealType,
    timeInput: String,
    onBack: () -> Unit,
    onMealTimeClick: () -> Unit,
    enabled: Boolean = true,
) {
    GAppBar(
        title = "",
        onBack = onBack,
        action = {
            GChip(
                text = mealTimeChipText(mealType, timeInput),
                selected = false,
                onClick = onMealTimeClick,
                enabled = enabled,
                trailingIcon = "down",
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
 * `.hero` 안쪽 10에 사진(높이 [height], 모서리 12)을 둔다. 사진이 없으면 같은 크기로 모눈 바탕만 보인다.
 * 사용: M3 사진 없음 `MealPhotoHero()`, M6 `MealPhotoHero(height = 170.dp, alpha = .9f) { 사진 }`. M3 사진은 [MealConfirmPhoto]가 비율대로 그린다.
 */
@Composable
internal fun MealPhotoHero(
    modifier: Modifier = Modifier,
    height: Dp = PhotoHeight,
    alpha: Float = 1f,
    photo: (@Composable (Modifier) -> Unit)? = null,
) {
    GHero(modifier.fillMaxWidth().alpha(alpha), contentPadding = PaddingValues(PhotoHeroPadding)) {
        val frame = Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(PhotoRadius))
        if (photo != null) photo(frame) else Spacer(frame)
    }
}

/**
 * M3 사진 영역. 사진을 자르지 않고 전체를 보여 준다(S15P31E101-689). 사진 틀은 사진과 같은 비율이며, hero 안쪽 폭을 채우고
 * 높이가 [PhotoMaxHeight]를 넘으면 높이를 맞추고 가운데에 둔다. 틀과 사진의 비율이 같으므로 틀 안의 점은
 * `정규화 좌표 × 틀 크기`로 사진 좌표에 대응한다. [detections](인식 이름표·탐지 상자)는 데이터가 생기면 넘기며 지금은 그리지 않는다.
 * 사진이 없으면 기존 120 높이의 빈 틀을 둔다. 사용: `MealConfirmPhoto(bitmap)`.
 */
@Composable
internal fun MealConfirmPhoto(
    preview: Bitmap?,
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") detections: List<MealPhotoDetection>? = null,
) {
    if (preview == null || preview.width <= 0 || preview.height <= 0) {
        MealPhotoHero(modifier)
        return
    }
    GHero(modifier.fillMaxWidth(), contentPadding = PaddingValues(PhotoHeroPadding)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Image(
                preview.asImageBitmap(),
                contentDescription = "식사 사진",
                modifier =
                    Modifier
                        .heightIn(max = PhotoMaxHeight)
                        .aspectRatio(preview.width.toFloat() / preview.height)
                        .clip(RoundedCornerShape(PhotoRadius)),
                // 틀의 비율이 사진과 같으므로 FillBounds는 자르지도 늘이지도 않고 틀과 사진 좌표를 일치시킨다
                contentScale = ContentScale.FillBounds,
            )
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
 * M3 `.card.gl`: 음식 행(이름 14/700, 아래 줄 인분·g, 오른쪽 kcal과 `chev`), `+ 다른 음식 찾기`, `합계`.
 * 영양 정보가 없는 음식은 kcal 자리에 `영양 정보 없음`을 쓴다. [matchPercents](`· 일치 92%`)는 데이터가 없어 그리지 않는다.
 * 사용: `MealFoodCard(foods, onFoodClick = { key -> M4 열기 }, onFindFood = { M5 담기 })`.
 */
@Composable
internal fun MealFoodCard(
    foods: List<MealEntryFood>,
    onFoodClick: (key: String) -> Unit,
    onFindFood: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    @Suppress("UNUSED_PARAMETER") matchPercents: Map<String, Int>? = null,
) {
    val colors = GTheme.colors
    val type = GTheme.typography
    val total = foods.totalNutrition()
    GListCard(modifier.fillMaxWidth()) {
        foods.forEach { food ->
            item(onClick = if (enabled) ({ onFoodClick(food.key) }) else null) {
                Column(Modifier.weight(1f)) {
                    GText(food.name, style = type.option.copy(fontWeight = FontWeight.Bold))
                    foodAmountText(food.grams, food.baseGrams)?.let { GText(it, style = type.small, color = colors.muted) }
                }
                if (food.catalogId == null) {
                    GText("영양 정보 없음", color = colors.muted)
                } else {
                    GText(formatKcal(food.nutrition.kcal), style = type.body.copy(fontWeight = FontWeight.Bold))
                }
                GIcon("chev", null, tint = colors.muted, size = ChevronSize)
            }
        }
        link("다른 음식 찾기", onClick = { if (enabled) onFindFood() }, icon = "plus")
        item {
            GText("합계", Modifier.weight(1f))
            GText(formatKcal(total.kcal), style = type.body.copy(fontSize = TotalSize, fontWeight = FontWeight.Bold).gNum())
        }
    }
}

/** M3 카드 밖 `.mut` 12px 문장: 탄수화물·단백질·지방과 목표 문장. 사용: `MealNutritionSentence(total, todayKcal, targetKcal)` */
@Composable
internal fun MealNutritionSentence(
    total: MealNutrition,
    todayKcal: BigDecimal?,
    targetKcal: BigDecimal?,
) {
    GText(
        mealNutritionSentence(total, todayKcal, targetKcal),
        Modifier.padding(horizontal = SentencePadding),
        style = GTheme.typography.small,
        color = GTheme.colors.muted,
    )
}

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
 * M4 양 고치기 시트. 이름과 `다른 음식으로`, `얼마나 먹었나요?`, 인분 칩 4개, 무게(10g씩 1~5000g)와 칼로리, `삭제`·`적용`.
 * 기준 중량이 없는 음식은 칩을 보이되 고르지 않고 눌러도 바뀌지 않는다. 목록에 없는 음식은 양을 받지 않아 회색 카드를 두지 않는다.
 * 시트를 닫으면(덮개·뒤로) 바꾼 값은 버린다. 버튼으로 닫을 때도 시트가 내려가는 전환을 보인다. `적용`은 값을 먼저 반영하고 닫는다.
 * `삭제`와 `다른 음식으로`는 시트가 다 내려간 뒤에 [onDelete]·[onReplace]를 부른다. 먼저 부르면 음식이 목록에서 빠지거나
 * 검색 화면으로 바뀌면서 시트가 전환 없이 사라진다. 사용: `MealPortionSheet(food, onReplace, onApply = { g -> }, onDelete, onDismiss)`.
 */
@Composable
internal fun MealPortionSheet(
    food: MealEntryFood,
    onReplace: () -> Unit,
    onApply: (grams: Int) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = GTheme.colors
    val type = GTheme.typography
    val startGrams = food.grams
    var grams by rememberSaveable(food.key) { mutableIntStateOf(startGrams ?: 0) }
    var afterClose by remember { mutableStateOf<(() -> Unit)?>(null) }
    GSheet(
        onDismiss = {
            afterClose?.invoke()
            onDismiss()
        },
    ) {
        // 아래 Row 안에서는 시트 범위의 dismiss를 바로 부를 수 없어 여기서 잡아 둔다
        val sheet = this
        Row(horizontalArrangement = Arrangement.spacedBy(RowGap), verticalAlignment = Alignment.CenterVertically) {
            GText(food.name, Modifier.weight(1f), style = type.body.copy(fontSize = SheetNameSize, fontWeight = FontWeight.Bold))
            Row(
                Modifier.clickable(role = Role.Button) {
                    afterClose = onReplace
                    sheet.dismiss()
                },
                horizontalArrangement = Arrangement.spacedBy(LinkGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GIcon("search", null, tint = colors.primaryInk, size = LinkIconSize)
                GText("다른 음식으로", style = type.body.copy(fontWeight = FontWeight.SemiBold), color = colors.primaryInk)
            }
        }
        GText("얼마나 먹었나요?", style = type.lbl, color = colors.muted)
        Row(horizontalArrangement = Arrangement.spacedBy(ChipGap)) {
            val base = food.baseGrams
            val selected = portionOf(startGrams?.let { grams }, base)
            MealPortion.entries.forEach { portion ->
                GChip(
                    text = portion.label,
                    selected = portion == selected,
                    onClick = { if (base != null && startGrams != null) grams = portion.grams(base) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        if (startGrams != null) {
            AmountCard(
                grams = grams,
                kcal = food.nutritionPer100g.forGrams(grams).kcal,
                startKcal = food.nutrition.kcal,
                onGramsChange = { grams = it },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(ButtonGap)) {
            GButton(
                "삭제",
                onClick = {
                    afterClose = onDelete
                    sheet.dismiss()
                },
                modifier = Modifier.weight(1f),
                tone = GButtonTone.Neutral,
            )
            GButton(
                "적용",
                onClick = {
                    if (startGrams != null) onApply(grams)
                    sheet.dismiss()
                },
                modifier = Modifier.weight(2f),
            )
        }
    }
}

/** M4 회색 카드(`background:#F5F7FA; box-shadow:none; padding 12 14`). 무게 행과 칼로리 행 */
@Composable
private fun AmountCard(
    grams: Int,
    kcal: BigDecimal,
    startKcal: BigDecimal,
    onGramsChange: (Int) -> Unit,
) {
    val colors = GTheme.colors
    val type = GTheme.typography
    GCard(
        Modifier.fillMaxWidth(),
        color = colors.background,
        contentPadding = PaddingValues(horizontal = AmountCardPaddingH, vertical = AmountCardPaddingV),
        verticalSpacing = AmountRowGap,
        shadow = false,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(RowGap), verticalAlignment = Alignment.CenterVertically) {
            GText("무게", Modifier.weight(1f), color = colors.muted)
            Row(horizontalArrangement = Arrangement.spacedBy(StepGap), verticalAlignment = Alignment.CenterVertically) {
                StepButton("minus", "10g 줄이기") { onGramsChange(stepGrams(grams, -GRAMS_STEP)) }
                GText("${grams}g", style = type.body.copy(fontSize = WeightSize, fontWeight = FontWeight.Bold).gNum())
                StepButton("plus", "10g 늘리기") { onGramsChange(stepGrams(grams, GRAMS_STEP)) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(RowGap), verticalAlignment = Alignment.CenterVertically) {
            GText("칼로리", Modifier.weight(1f), color = colors.muted)
            GText(formatKcal(kcal), style = type.body.copy(fontWeight = FontWeight.Bold))
            if (kcal.compareTo(startKcal) != 0) {
                GText(formatNumber(startKcal), style = type.small.copy(textDecoration = TextDecoration.LineThrough), color = colors.muted)
            }
        }
    }
}

/** M4 무게 `-`·`+`: 지름 34 흰 원, 아이콘 16 */
@Composable
private fun StepButton(
    icon: String,
    description: String,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(StepButtonSize)
            .clip(CircleShape)
            .background(GTheme.colors.surface)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        GIcon(icon, description, size = StepIconSize)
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

private const val GRAMS_STEP = 10
private const val MIN_GRAMS = 1
private const val MAX_GRAMS = 5000
private const val TIME_DIGITS = 4

/** M4 `-`·`+`: [grams]에 [delta]를 더하되 저장할 수 있는 1~5000g(`validGrams`) 안에 둔다 */
internal fun stepGrams(
    grams: Int,
    delta: Int,
): Int = (grams + delta).coerceIn(MIN_GRAMS, MAX_GRAMS)

/** 시각 입력칸 값: 숫자만 4자리까지 모으고, 3자리 이상이면 둘째 자리 뒤에 `:`를 넣는다. 예: `1930` → `19:30`, `19:3` → `19:3` */
internal fun formatTimeInput(input: String): String {
    val digits = input.filter(Char::isDigit).take(TIME_DIGITS)
    return if (digits.length > 2) digits.take(2) + ":" + digits.drop(2) else digits
}
