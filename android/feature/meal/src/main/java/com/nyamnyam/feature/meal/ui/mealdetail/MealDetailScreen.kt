package com.nyamnyam.feature.meal.ui.mealdetail

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GErrorState
import com.nyamnyam.designsystem.g.GGridBackground
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GListCard
import com.nyamnyam.designsystem.g.GLoadingState
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.gNum
import com.nyamnyam.feature.meal.data.model.MealDetail
import com.nyamnyam.feature.meal.data.model.MealDetailItem
import com.nyamnyam.feature.meal.data.model.RecognitionStatus
import com.nyamnyam.feature.meal.ui.rememberDecodedMealPhoto
import java.math.BigDecimal

/**
 * [MealDetailScreen]의 사용자 동작.
 *
 * @property onEdit null이면 "고치기"를 끈다
 * @property onDelete null이면 휴지통을 그리지 않는다
 */
@Immutable
data class MealDetailActions(
    val onBack: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onRetryPhoto: () -> Unit = {},
    val onEdit: (() -> Unit)? = null,
    val onDelete: (() -> Unit)? = null,
)

/** 식사 상세(HTML M8). 위에 사진, 그 위에 뒤로·휴지통, 사진 아래쪽부터 겹쳐 올라온 시트 */
@Composable
fun MealDetailScreen(
    uiState: MealDetailUiState,
    actions: MealDetailActions,
    modifier: Modifier = Modifier,
) {
    val detail = uiState.detail
    Box(modifier.fillMaxSize().background(GTheme.colors.background)) {
        when {
            // 없어진 기록(NOT_FOUND). E2 모양에 주 버튼만 `목록으로`다
            uiState.gone ->
                GErrorState(
                    onRetry = actions.onBack,
                    modifier = Modifier.fillMaxSize(),
                    message = "지웠거나 찾을 수 없는 기록이에요.",
                    retryLabel = "목록으로",
                )
            detail == null && uiState.failure != null ->
                GErrorState(
                    onRetry = actions.onRetry,
                    modifier = Modifier.align(Alignment.Center),
                    message = "기록은 그대로 있어요.\n잠시 뒤에 다시 시도해 주세요.",
                )
            detail == null -> GLoadingState(Modifier.align(Alignment.Center), message = null)
            else -> DetailContent(uiState, detail, actions)
        }
    }
}

@Composable
private fun DetailContent(
    state: MealDetailUiState,
    detail: MealDetail,
    actions: MealDetailActions,
) {
    Box(Modifier.fillMaxSize()) {
        PhotoArea(state.photo, actions.onRetryPhoto, Modifier.fillMaxWidth().height(PHOTO_HEIGHT))
        // 위 행: 높이 32, 지름 36 원이 위아래로 2씩 넘친다(HTML 그대로)
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = GTheme.spacing.gutter, end = GTheme.spacing.gutter, top = BODY_TOP)
                .height(GTheme.spacing.appBarHeight),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircleIconButton("back", "뒤로", GTheme.spacing.icon, actions.onBack)
            Spacer(Modifier.weight(1f))
            val onDelete = actions.onDelete
            if (state.isEditable && onDelete != null) {
                CircleIconButton("trash", "삭제", 18.dp, onClick = { if (state.canChange) onDelete() })
            }
        }
        Sheet(state, detail, actions)
    }
}

/**
 * 사진 자리. 받은 사진은 [ContentScale.Crop]으로 채우고, 사진이 없거나 받는 중이면 하늘색 모눈 바탕이다.
 * 받지 못했으면 이 자리를 눌러 다시 받는다(보이는 문구는 없다).
 */
@Composable
private fun PhotoArea(
    photo: MealPhotoState,
    onRetryPhoto: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val decoded = rememberDecodedMealPhoto((photo as? MealPhotoState.Loaded)?.bytes)
    val bitmap = remember(decoded) { decoded?.asImageBitmap() }
    if (bitmap != null) {
        Image(bitmap, contentDescription = "식사 사진", modifier = modifier, contentScale = ContentScale.Crop)
    } else {
        GGridBackground(
            modifier =
                if (photo == MealPhotoState.Failed) {
                    modifier.clickable(role = Role.Button, onClickLabel = "사진 다시 받기", onClick = onRetryPhoto)
                } else {
                    modifier
                },
            color = GTheme.colors.sky,
            gridColor = GTheme.colors.heroGrid,
        ) {}
    }
}

/** 사진 위 원형 버튼: 지름 36, rgba(0,0,0,.35) 바탕, 흰 아이콘 */
@Composable
private fun CircleIconButton(
    icon: String,
    label: String,
    iconSize: Dp,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .requiredSize(CIRCLE_SIZE)
            .clip(CircleShape)
            .background(CIRCLE_SCRIM)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        GIcon(icon, label, tint = GTheme.colors.surface, size = iconSize)
    }
}

/** 시트: 사진 아래쪽(top 270)부터, 바탕 #F5F7FA, 위 모서리 26, 안쪽 10·18·26, 간격 12. 손잡이는 없다 */
@Composable
private fun Sheet(
    state: MealDetailUiState,
    detail: MealDetail,
    actions: MealDetailActions,
) {
    val colors = GTheme.colors
    val gap = GTheme.spacing.gap
    Column(
        Modifier
            .fillMaxSize()
            .padding(top = SHEET_TOP)
            .clip(RoundedCornerShape(topStart = GTheme.radius.sheet, topEnd = GTheme.radius.sheet))
            .background(colors.background)
            .padding(start = GTheme.spacing.gutter, end = GTheme.spacing.gutter, top = 10.dp, bottom = 26.dp),
        verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(gap)) {
            TitleBlock(state, detail)
            MacroCard(detail)
            ItemsCard(detail)
        }
        val onEdit = actions.onEdit
        GButton(
            text = "고치기",
            onClick = { if (state.canChange) onEdit?.invoke() },
            modifier = Modifier.fillMaxWidth(),
            enabled = state.isEditable && onEdit != null,
            tone = GButtonTone.Neutral,
            leadingIcon = { GIcon("edit", null, tint = LocalContentColor.current, size = 18.dp) },
        )
        GText(
            "오늘 기록만 고치거나 지울 수 있어요",
            Modifier.fillMaxWidth(),
            style = GTheme.typography.lbl,
            color = colors.muted,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * `.lbl` 끼니·날짜·시각, 그 아래 `.h` 이름 … 칼로리 + `kcal`.
 * 시안은 22 : 20 : 13px이지만, 실제 기록 이름("돼지고기 제육덮밥 외 1개")이 길어 제목이 폭을 다 차지했다.
 * 사용자 결정으로 같은 비율을 유지한 채 18 : 16 : 11로 줄인다.
 */
@Composable
private fun TitleBlock(
    state: MealDetailUiState,
    detail: MealDetail,
) {
    Column {
        GText(
            "${mealTypeLabel(
                detail.mealType,
            )} · ${formatDay(detail.eatenAt.toLocalDate(), state.today)} ${formatClock(detail.eatenAt.toLocalTime())}",
            style = GTheme.typography.lbl,
            color = GTheme.colors.muted,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            GText(
                mealName(detail.items.map { it.name }),
                Modifier.weight(1f),
                style = GTheme.typography.heading.copy(fontSize = 18.sp),
            )
            Text(
                buildAnnotatedString {
                    append(formatKcal(detail.total.kcal))
                    withStyle(SpanStyle(fontSize = 11.sp)) { append("kcal") }
                },
                style =
                    GTheme.typography.body
                        .copy(fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        .gNum(),
                color = GTheme.colors.text,
            )
        }
    }
}

/** 영양소 카드: 안쪽 12·14, 3칸 가운데 정렬, 11.5px `.mut` 라벨과 16px 굵은 값 */
@Composable
private fun MacroCard(detail: MealDetail) {
    GCard(contentPadding = PaddingValues(horizontal = GTheme.spacing.cardPadding, vertical = GTheme.spacing.gap), verticalSpacing = 0.dp) {
        Row {
            MacroCell("탄수화물", detail.total.carbohydrateG, Modifier.weight(1f))
            MacroCell("단백질", detail.total.proteinG, Modifier.weight(1f))
            MacroCell("지방", detail.total.fatG, Modifier.weight(1f))
        }
    }
}

@Composable
private fun MacroCell(
    label: String,
    grams: BigDecimal,
    modifier: Modifier = Modifier,
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        GText(label, style = GTheme.typography.body.copy(fontSize = 11.5.sp), color = GTheme.colors.muted)
        GText("${formatGrams(grams)}g", style = GTheme.typography.body.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold))
    }
}

/** `.card.gl`: 음식마다 `이름 … 양`, 마지막 행은 12.5px #868E96 출처 */
@Composable
private fun ItemsCard(detail: MealDetail) {
    val muted = GTheme.colors.muted
    val sourceStyle = GTheme.typography.body.copy(fontSize = 12.5.sp)
    val source = recordSource(detail)
    GListCard {
        detail.items.forEach { food ->
            item {
                GText(food.name, Modifier.weight(1f))
                itemAmount(food, detail)?.let { GText(it, color = muted) }
            }
        }
        item { GText(source, style = sourceStyle, color = muted) }
    }
}

/** 음식 행 오른쪽. 영양 정보가 없으면 `영양 정보 없음`, 아니면 인분 규칙으로 쓴 양이다 */
internal fun itemAmount(
    item: MealDetailItem,
    detail: MealDetail,
): String? {
    if (item.nutrition == null) return "영양 정보 없음"
    val grams = item.grams ?: return null
    return amountLabel(grams, baseGrams(item, detail))
}

/** 이 음식이 온 인식 후보의 양. 후보에서 오지 않았거나 후보에 양이 없으면 null이다 */
private fun baseGrams(
    item: MealDetailItem,
    detail: MealDetail,
): Int? {
    val regionNo = item.candidateRegionNo ?: return null
    val rank = item.candidateRank ?: return null
    return detail.photo
        ?.candidates
        ?.firstOrNull { it.regionNo == regionNo && it.rank == rank }
        ?.grams
}

/**
 * 출처 행. 사진이 있고 인식에 성공했으면 `사진 인식으로 기록`, 인식에 실패했으면 `사진으로 기록`, 사진이 없으면 `직접 기록`.
 * 음식을 고쳤으면(`corrected`) ` · 음식을 고침`, 아니고 후보와 양이 다른 음식이 있으면 ` · 양을 1인분으로 고침`
 * (그 음식이 하나이고 인분 규칙으로 쓸 수 있을 때) 또는 ` · 양을 고침`을 붙인다.
 */
internal fun recordSource(detail: MealDetail): String {
    val photo = detail.photo ?: return "직접 기록"
    val base = if (photo.status == RecognitionStatus.RECOGNIZED) "사진 인식으로 기록" else "사진으로 기록"
    if (photo.corrected == true) return "$base · 음식을 고침"
    val changed =
        detail.items.mapNotNull { item ->
            val grams = item.grams ?: return@mapNotNull null
            val candidateGrams = baseGrams(item, detail) ?: return@mapNotNull null
            if (grams != candidateGrams) grams to candidateGrams else null
        }
    if (changed.isEmpty()) return base
    val portion = changed.singleOrNull()?.let { (grams, baseGrams) -> portionLabel(grams, baseGrams) }
    return if (portion != null) "$base · 양을 ${portion}으로 고침" else "$base · 양을 고침"
}

/** `.bd` 위 여백 6 */
private val BODY_TOP = 6.dp

/** HTML 사진 높이 300과 시트 top 270에서 상태 표시줄 40을 뺀 값. 이 앱은 상태 표시줄 아래부터 그린다 */
private val PHOTO_HEIGHT = 260.dp
private val SHEET_TOP = 230.dp
private val CIRCLE_SIZE = 36.dp
private val CIRCLE_SCRIM = Color(0x59000000)
