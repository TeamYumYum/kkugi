package com.nyamnyam.feature.meal.ui.mealdetail

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.component.KkugiAppBar
import com.nyamnyam.designsystem.component.KkugiBadge
import com.nyamnyam.designsystem.component.KkugiBadgeTone
import com.nyamnyam.designsystem.component.KkugiBottomCta
import com.nyamnyam.designsystem.component.KkugiButton
import com.nyamnyam.designsystem.component.KkugiButtonSize
import com.nyamnyam.designsystem.component.KkugiButtonVariant
import com.nyamnyam.designsystem.component.KkugiCallout
import com.nyamnyam.designsystem.component.KkugiCalloutTone
import com.nyamnyam.designsystem.component.KkugiDivider
import com.nyamnyam.designsystem.component.KkugiSectionHeader
import com.nyamnyam.designsystem.component.KkugiSkeleton
import com.nyamnyam.designsystem.component.KkugiSnackbarHost
import com.nyamnyam.designsystem.theme.KkugiRadius
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.designsystem.theme.tabularNumbers
import com.nyamnyam.feature.meal.R
import com.nyamnyam.feature.meal.data.model.MealDetail
import com.nyamnyam.feature.meal.data.model.MealDetailItem
import com.nyamnyam.feature.meal.data.model.MealPhoto
import com.nyamnyam.feature.meal.data.model.Nutrition
import com.nyamnyam.feature.meal.data.model.RecognitionCandidate
import com.nyamnyam.feature.meal.data.model.RecognitionStatus
import com.nyamnyam.feature.meal.ui.mealentry.MealType
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

// 아래 크기는 와이어프레임(meal-detail)의 값이다. 규격 토큰에 없는 구성 요소 크기만 이름을 붙여 둔다.

/** 탄수화물·단백질·지방 앞의 색 점 */
private val NUTRIENT_DOT_SIZE = 8.dp

/** 하단 "삭제" 버튼 너비(`flex:0 0 96px`) */
private val DELETE_BUTTON_WIDTH = 96.dp

/** 사진 칸의 가로세로 비율. 와이어프레임의 360×300을 따른다 */
private const val PHOTO_ASPECT_RATIO = 1.2f

/** 불러오는 중에 보이는 음식 줄 수 */
private const val SKELETON_ROWS = 3

private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

/**
 * 식사 상세가 받는 콜백 묶음.
 *
 * @property onEdit "수정하기". null이면 버튼을 그리지 않는다
 * @property onDelete "삭제". null이면 버튼을 그리지 않는다
 */
data class MealDetailActions(
    val onBack: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onRetryPhoto: () -> Unit = {},
    val onEdit: (() -> Unit)? = null,
    val onDelete: (() -> Unit)? = null,
)

/**
 * 상태와 콜백만 받는 무상태 식사 상세 화면. ViewModel은 받지 않는다(규칙 screen-no-viewmodel-param). 상태 수집은 [MealDetailRoute]가 맡는다.
 * 위에서부터 앱바, 사진(또는 사진 없음 안내), 식사 구분·시각·칼로리·탄단지, 음식 항목, 인식 결과다(와이어프레임 meal-detail).
 * 수정·삭제는 콜백이 있을 때만 아래에 붙고, 오늘 식사일 때만 누를 수 있다(D7).
 */
@Composable
fun MealDetailScreen(
    uiState: MealDetailUiState,
    actions: MealDetailActions,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    Column(modifier = modifier.fillMaxSize().background(KkugiTheme.colors.bgLayerDefault)) {
        KkugiAppBar(title = stringResource(R.string.meal_detail_title), onBack = actions.onBack)
        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
            val detail = uiState.detail
            when {
                detail != null ->
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = KkugiTheme.spacing.screenBottom),
                    ) {
                        detailContent(detail = detail, photoState = uiState.photo, onRetryPhoto = actions.onRetryPhoto)
                    }
                uiState.gone -> GoneBlock(onBack = actions.onBack)
                uiState.failure != null -> FailureBlock(failure = uiState.failure, onRetry = actions.onRetry)
                else -> LoadingBlock()
            }
            KkugiSnackbarHost(hostState = snackbarHostState, modifier = Modifier.align(Alignment.BottomCenter))
        }
        if (uiState.detail != null) ChangeBar(uiState = uiState, actions = actions)
    }
}

private fun LazyListScope.detailContent(
    detail: MealDetail,
    photoState: MealPhotoState,
    onRetryPhoto: () -> Unit,
) {
    val photo = detail.photo
    if (photo != null) {
        item(key = "photo") { PhotoBlock(state = photoState, onRetry = onRetryPhoto) }
    } else {
        item(key = "no-photo") { NoticeCallout(text = stringResource(R.string.meal_detail_no_photo)) }
    }
    item(key = "summary") { SummaryBlock(detail = detail) }
    item(key = "items-divider") { KkugiDivider(modifier = Modifier.padding(top = KkugiTheme.spacing.x5)) }
    item(key = "items-header") { KkugiSectionHeader(title = stringResource(R.string.meal_detail_items_header)) }
    itemsIndexed(detail.items, key = { index, _ -> "item-$index" }) { _, item -> ItemRow(item = item) }
    if (photo != null) recognitionContent(photo = photo, items = detail.items)
}

/** 사진 칸. 바이트를 받는 중이면 스켈레톤, 받지 못했으면 안내와 다시 시도, 주소가 없는 옛 사진이면 준비 중 안내를 보인다 */
@Composable
private fun PhotoBlock(
    state: MealPhotoState,
    onRetry: () -> Unit,
) {
    val frame = Modifier.fillMaxWidth().aspectRatio(PHOTO_ASPECT_RATIO)
    val loadingDescription = stringResource(R.string.meal_detail_photo_loading)
    when (state) {
        is MealPhotoState.Loaded ->
            MealPhotoImage(
                bytes = state.bytes,
                contentDescription = stringResource(R.string.meal_detail_photo_description),
                modifier = frame.background(KkugiTheme.colors.bgNeutralWeak),
            )
        MealPhotoState.Failed ->
            Column(
                modifier = frame.background(KkugiTheme.colors.bgNeutralWeak),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x3, Alignment.CenterVertically),
            ) {
                Text(
                    text = stringResource(R.string.meal_detail_photo_failed),
                    style = KkugiTheme.typography.t4,
                    color = KkugiTheme.colors.fgNeutralMuted,
                )
                KkugiButton(
                    text = stringResource(R.string.meal_detail_retry),
                    onClick = onRetry,
                    size = KkugiButtonSize.Small,
                    variant = KkugiButtonVariant.NeutralWeak,
                )
            }
        MealPhotoState.Preparing ->
            Box(modifier = frame.background(KkugiTheme.colors.bgNeutralWeak), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.meal_detail_photo_preparing),
                    style = KkugiTheme.typography.t4,
                    color = KkugiTheme.colors.fgNeutralMuted,
                )
            }
        // 사진 없는 식사는 이 칸을 그리지 않으므로 None은 받는 중과 같게 둔다
        MealPhotoState.Loading, MealPhotoState.None ->
            KkugiSkeleton(
                modifier = frame.clearAndSetSemantics { contentDescription = loadingDescription },
                shape = RoundedCornerShape(0.dp),
            )
    }
}

/** 식사 구분 배지와 한국 시각, 음식 이름, 칼로리, 탄수화물·단백질·지방(와이어프레임 상단 요약) */
@Composable
private fun SummaryBlock(detail: MealDetail) {
    val spacing = KkugiTheme.spacing
    val colors = KkugiTheme.colors
    Column(modifier = Modifier.fillMaxWidth().padding(start = spacing.globalGutter, end = spacing.globalGutter, top = spacing.x5)) {
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.x2), verticalAlignment = Alignment.CenterVertically) {
            KkugiBadge(text = mealTypeLabel(detail.mealType))
            Text(text = eatenAtText(detail.eatenAt), style = KkugiTheme.typography.t3.tabularNumbers(), color = colors.fgNeutralSubtle)
        }
        Text(
            text = detail.items.joinToString(", ") { it.name },
            modifier = Modifier.padding(top = spacing.x2).semantics { heading() },
            style = KkugiTheme.typography.t7.copy(fontWeight = FontWeight.Bold),
            color = colors.fgNeutral,
        )
        Text(
            text = stringResource(R.string.meal_detail_kcal, detail.total.kcal.kcalText()),
            modifier = Modifier.padding(top = spacing.x1),
            style =
                KkugiTheme.typography.t9
                    .copy(fontWeight = FontWeight.Bold)
                    .tabularNumbers(),
            color = colors.fgNeutral,
        )
        Row(modifier = Modifier.padding(top = spacing.x3), horizontalArrangement = Arrangement.spacedBy(spacing.x4)) {
            NutrientText(stringResource(R.string.meal_detail_carbohydrate, detail.total.carbohydrateG.gramText()), colors.nutrientCarb)
            NutrientText(stringResource(R.string.meal_detail_protein, detail.total.proteinG.gramText()), colors.nutrientProtein)
            NutrientText(stringResource(R.string.meal_detail_fat, detail.total.fatG.gramText()), colors.nutrientFat)
        }
    }
}

@Composable
private fun NutrientText(
    text: String,
    dotColor: Color,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.size(NUTRIENT_DOT_SIZE).background(dotColor, CircleShape))
        Spacer(modifier = Modifier.width(KkugiTheme.spacing.x1))
        Text(text = text, style = KkugiTheme.typography.t3.tabularNumbers(), color = KkugiTheme.colors.fgNeutralMuted)
    }
}

/** 음식 항목 한 줄. 목록에 없는 음식은 양과 영양 대신 "영양 정보 없음"이다(D3) */
@Composable
private fun ItemRow(item: MealDetailItem) {
    val spacing = KkugiTheme.spacing
    val colors = KkugiTheme.colors
    val nutrition = item.nutrition
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.globalGutter, vertical = spacing.x2),
        horizontalArrangement = Arrangement.spacedBy(spacing.x3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = item.name, style = KkugiTheme.typography.t5.copy(fontWeight = FontWeight.Bold), color = colors.fgNeutral)
            Text(
                text =
                    if (nutrition == null) {
                        stringResource(R.string.meal_detail_no_nutrition)
                    } else {
                        stringResource(
                            R.string.meal_detail_item_macros,
                            nutrition.carbohydrateG.gramText(),
                            nutrition.proteinG.gramText(),
                            nutrition.fatG.gramText(),
                        )
                    },
                style = KkugiTheme.typography.t3.tabularNumbers(),
                color = colors.fgNeutralSubtle,
            )
        }
        if (nutrition != null && item.grams != null) {
            Text(
                text = stringResource(R.string.meal_detail_item_nutrition, item.grams.toString(), nutrition.kcal.kcalText()),
                style = KkugiTheme.typography.t4.tabularNumbers(),
                color = colors.fgNeutral,
                textAlign = TextAlign.End,
            )
        }
    }
}

/**
 * 인식 결과(REQ-MEAL-04·08). 성공이면 고치기 전 원본 후보와 그 후보가 지금 어느 항목으로 남았는지 보이고,
 * 실패면 사진과 항목만 있다는 안내를 둔다(D8).
 */
private fun LazyListScope.recognitionContent(
    photo: MealPhoto,
    items: List<MealDetailItem>,
) {
    item(key = "recognition-divider") { KkugiDivider(modifier = Modifier.padding(top = KkugiTheme.spacing.x5)) }
    item(key = "recognition-header") {
        KkugiSectionHeader(
            title = stringResource(R.string.meal_detail_recognition_header),
            trailing =
                photo.corrected?.let { corrected ->
                    {
                        KkugiBadge(
                            text =
                                stringResource(
                                    if (corrected) R.string.meal_detail_recognition_corrected else R.string.meal_detail_recognition_kept,
                                ),
                            tone = if (corrected) KkugiBadgeTone.Brand else KkugiBadgeTone.Neutral,
                        )
                    }
                },
        )
    }
    if (photo.status == RecognitionStatus.FAILED) {
        item(key = "recognition-failed") { NoticeCallout(text = stringResource(R.string.meal_detail_recognition_failed)) }
        return
    }
    itemsIndexed(photo.candidates, key = { _, candidate -> "candidate-${candidate.rank}" }) { _, candidate ->
        CandidateRow(candidate = candidate, kept = items.firstOrNull { it.candidateRank == candidate.rank })
    }
    item(key = "recognition-note") {
        Text(
            text = stringResource(R.string.meal_detail_recognition_note),
            modifier = Modifier.padding(horizontal = KkugiTheme.spacing.globalGutter, vertical = KkugiTheme.spacing.x2),
            style = KkugiTheme.typography.t3,
            color = KkugiTheme.colors.fgNeutralSubtle,
        )
    }
}

/** 원본 후보 한 줄. 오른쪽에 그 후보가 남은 항목 이름이나 "기록에서 뺌"을 보인다 */
@Composable
private fun CandidateRow(
    candidate: RecognitionCandidate,
    kept: MealDetailItem?,
) {
    val spacing = KkugiTheme.spacing
    val colors = KkugiTheme.colors
    val nutrition = candidate.nutrition
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.globalGutter, vertical = spacing.x2),
        horizontalArrangement = Arrangement.spacedBy(spacing.x3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = candidate.name, style = KkugiTheme.typography.t5, color = colors.fgNeutral)
            Text(
                text =
                    if (nutrition == null || candidate.grams == null) {
                        stringResource(R.string.meal_detail_no_nutrition)
                    } else {
                        stringResource(R.string.meal_detail_item_nutrition, candidate.grams.toString(), nutrition.kcal.kcalText())
                    },
                style = KkugiTheme.typography.t3.tabularNumbers(),
                color = colors.fgNeutralSubtle,
            )
        }
        Text(
            text =
                if (kept != null) {
                    stringResource(R.string.meal_detail_candidate_kept, kept.name)
                } else {
                    stringResource(R.string.meal_detail_candidate_removed)
                },
            style = KkugiTheme.typography.t4,
            color = if (kept != null) colors.fgNeutral else colors.fgNeutralSubtle,
            textAlign = TextAlign.End,
        )
    }
}

@Composable
private fun NoticeCallout(text: String) {
    KkugiCallout(
        text = text,
        modifier =
            Modifier.fillMaxWidth().padding(
                start = KkugiTheme.spacing.globalGutter,
                end = KkugiTheme.spacing.globalGutter,
                top = KkugiTheme.spacing.x3,
            ),
        tone = KkugiCalloutTone.Neutral,
    )
}

/**
 * 수정·삭제 버튼(와이어프레임 하단 CTA). 콜백이 없으면 그리지 않는다. 지난 날짜 식사는 버튼 대신 볼 수만 있다는 안내를 둔다(REQ-MEAL-09).
 * 다시 불러오는 중이거나 연결이 끊겼으면 누를 수 없다(D7).
 */
@Composable
private fun ChangeBar(
    uiState: MealDetailUiState,
    actions: MealDetailActions,
) {
    val onEdit = actions.onEdit
    val onDelete = actions.onDelete
    if (onEdit == null && onDelete == null) return
    if (!uiState.isTodayMeal) {
        Text(
            text = stringResource(R.string.meal_detail_past_readonly),
            modifier = Modifier.fillMaxWidth().padding(KkugiTheme.spacing.globalGutter),
            style = KkugiTheme.typography.t4,
            color = KkugiTheme.colors.fgNeutralSubtle,
            textAlign = TextAlign.Center,
        )
        return
    }
    KkugiBottomCta {
        if (onDelete != null) {
            KkugiButton(
                text = stringResource(R.string.meal_detail_delete),
                onClick = onDelete,
                modifier = if (onEdit != null) Modifier.width(DELETE_BUTTON_WIDTH) else Modifier.weight(1f),
                variant = KkugiButtonVariant.NeutralWeak,
                enabled = uiState.canChange,
            )
        }
        if (onEdit != null) {
            KkugiButton(
                text = stringResource(R.string.meal_detail_edit),
                onClick = onEdit,
                modifier = Modifier.weight(1f),
                variant = KkugiButtonVariant.NeutralSolid,
                enabled = uiState.canChange,
            )
        }
    }
}

/** 서버가 없는 식사라고 답했다. 다시 시도는 의미가 없어 목록으로 돌아가기만 둔다(D5) */
@Composable
private fun GoneBlock(onBack: () -> Unit) {
    CenteredMessage(
        title = stringResource(R.string.meal_detail_gone_title),
        body = stringResource(R.string.meal_detail_gone_body),
        buttonText = stringResource(R.string.meal_detail_back_to_list),
        onClick = onBack,
    )
}

/** 보일 값 없이 실패했다. 이유와 다시 시도 버튼을 보인다 */
@Composable
private fun FailureBlock(
    failure: MealDetailFailure,
    onRetry: () -> Unit,
) {
    CenteredMessage(
        title =
            stringResource(
                if (failure == MealDetailFailure.NETWORK) R.string.meal_detail_network_failed else R.string.meal_detail_failed,
            ),
        body = null,
        buttonText = stringResource(R.string.meal_detail_retry),
        onClick = onRetry,
    )
}

@Composable
private fun CenteredMessage(
    title: String,
    body: String?,
    buttonText: String,
    onClick: () -> Unit,
) {
    val spacing = KkugiTheme.spacing
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.globalGutter, vertical = spacing.x8),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.x3),
    ) {
        Text(text = title, style = KkugiTheme.typography.t5, color = KkugiTheme.colors.fgNeutral, textAlign = TextAlign.Center)
        if (body != null) {
            Text(text = body, style = KkugiTheme.typography.t4, color = KkugiTheme.colors.fgNeutralMuted, textAlign = TextAlign.Center)
        }
        KkugiButton(text = buttonText, onClick = onClick, size = KkugiButtonSize.Medium, variant = KkugiButtonVariant.NeutralWeak)
    }
}

/** 보일 값 없이 불러오는 중(규격 4장 스켈레톤). 읽어 줄 때는 한 문장으로 알린다 */
@Composable
private fun LoadingBlock() {
    val spacing = KkugiTheme.spacing
    val description = stringResource(R.string.meal_detail_loading)
    Column(
        modifier = Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(spacing.x4),
    ) {
        KkugiSkeleton(modifier = Modifier.fillMaxWidth().aspectRatio(PHOTO_ASPECT_RATIO), shape = RoundedCornerShape(0.dp))
        Column(modifier = Modifier.padding(horizontal = spacing.globalGutter), verticalArrangement = Arrangement.spacedBy(spacing.x3)) {
            KkugiSkeleton(modifier = Modifier.width(160.dp).height(20.dp))
            KkugiSkeleton(modifier = Modifier.width(120.dp).height(32.dp))
            repeat(SKELETON_ROWS) {
                KkugiSkeleton(modifier = Modifier.fillMaxWidth().height(40.dp), shape = RoundedCornerShape(KkugiRadius.r3))
            }
        }
    }
}

private fun mealTypeLabel(name: String): String = MealType.entries.firstOrNull { it.name == name }?.label ?: name

/** 예: 10월 7일 (수) 12:31. 한국 시각이다 */
@Composable
private fun eatenAtText(eatenAt: LocalDateTime): String =
    stringResource(
        R.string.meal_detail_eaten_at,
        eatenAt.monthValue,
        eatenAt.dayOfMonth,
        eatenAt.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.KOREAN),
        eatenAt.format(TIME_FORMAT),
    )

/** 칼로리는 정수로 반올림해 천 단위 쉼표를 붙인다(REQ-MEAL-08). 서버 값이 이미 정수라 표시 형식만 맞춘다 */
private fun BigDecimal.kcalText(): String = NumberFormat.getIntegerInstance(Locale.KOREA).format(setScale(0, RoundingMode.HALF_UP))

/** 그램은 소수 첫째 자리로 반올림하고 끝의 0은 지운다(REQ-MEAL-08) */
private fun BigDecimal.gramText(): String = setScale(1, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

@Preview(showBackground = true, widthDp = 360, heightDp = 900)
@Composable
private fun MealDetailScreenPreview() {
    val nutrition = Nutrition(BigDecimal(560), BigDecimal(86), BigDecimal(22), BigDecimal("14.3"))
    KkugiTheme {
        MealDetailScreen(
            uiState =
                MealDetailUiState(
                    today = LocalDate.of(2026, 10, 26),
                    detail =
                        MealDetail(
                            id = 42,
                            mealType = "LUNCH",
                            eatenAt = LocalDateTime.of(2026, 10, 26, 12, 31),
                            items =
                                listOf(
                                    MealDetailItem("비빔밥", 300, nutrition, candidateRank = 1),
                                    MealDetailItem("집 반찬", null, null, candidateRank = null),
                                ),
                            total = nutrition,
                            photo =
                                MealPhoto(
                                    recognitionId = 7,
                                    photoUrl = null,
                                    status = RecognitionStatus.RECOGNIZED,
                                    corrected = true,
                                    candidates =
                                        listOf(
                                            RecognitionCandidate(1, "돌솥비빔밥", 300, nutrition.copy(kcal = BigDecimal(620))),
                                            RecognitionCandidate(2, "된장국", 200, nutrition.copy(kcal = BigDecimal(80))),
                                        ),
                                ),
                        ),
                    photo = MealPhotoState.Failed,
                ),
            actions = MealDetailActions(onEdit = {}, onDelete = {}),
        )
    }
}
