package com.nyamnyam.feature.workout.ui.exercisesearch

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import com.nyamnyam.designsystem.component.KkugiSkeleton
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GCallout
import com.nyamnyam.designsystem.g.GChip
import com.nyamnyam.designsystem.g.GFootBar
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTextField
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.Equipment
import com.nyamnyam.feature.workout.data.model.Exercise
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.ui.g.GWorkoutListItem

/**
 * W4 운동 찾기(시안 G, S15P31E101-645). 검색창, 부위 칩, 한 카드 안의 운동 줄(시작 자세 그림, 한국어 이름, 영어 이름 · 기록 방식)로 구성한다.
 * 복수 선택이면 줄 오른쪽에 둥근 체크를 두고 아래 "N개 추가"로 한 번에 돌려준다. 단일 선택이면 줄을 누르는 즉시 돌려준다.
 * 그림은 서버가 주는 시작 자세 그림이다(S15P31E101-265). 그림 출처 표기 때문에 목록 끝에 출처 문구를 둔다.
 * 시안대로 부위·장비 글자와 오른쪽 위 새로고침은 두지 않는다. 목록을 아래로 당기면 카탈로그를 새로 받는다(D32).
 *
 * 바꾸기 모드(W45, [ExerciseSearchUiState.swapMode])는 제목이 "종목 바꾸기"이고 맥락 줄("전신 A · 러닝머신 대신")을 둔다.
 * 줄에는 부위·장비·기록 방식을 적고(REQ-WORKOUT-04), 지금 종목은 "지금"으로 표시해 고를 수 없다. 하나를 고른 뒤 아래 단추로 돌려준다.
 * 부위가 고정이면 칩 줄은 그대로 두고 고정 부위에 자물쇠를 달며 나머지는 흐리게 막는다.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExerciseSearchScreen(
    uiState: ExerciseSearchUiState,
    onBack: () -> Unit,
    onKeywordChanged: (String) -> Unit,
    onBodyPartSelected: (BodyPart?) -> Unit,
    onRefresh: () -> Unit,
    onExerciseSelected: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onExerciseToggled: (Long) -> Unit = {},
    onAddSelected: () -> Unit = {},
    onSwapPicked: (Long) -> Unit = {},
    onSwapConfirmed: () -> Unit = {},
) {
    val spacing = GTheme.spacing
    val returning = uiState.pendingSelectedExerciseId != null || uiState.pendingSelectedExerciseIds != null
    Column(modifier = modifier.fillMaxSize().background(GTheme.colors.background).imePadding()) {
        GAppBar(
            title =
                stringResource(
                    when {
                        uiState.swapMode -> R.string.w_routine_swap_title
                        uiState.multiSelect -> R.string.exercise_search_add_title
                        else -> R.string.exercise_search_title
                    },
                ),
            onBack = onBack,
            modifier = Modifier.padding(start = spacing.gutter, end = spacing.gutter, top = 6.dp),
        )
        if (uiState.swapMode ||
            uiState.bodyPartLocked
        ) {
            SwapContext(uiState, Modifier.padding(start = spacing.gutter, end = spacing.gutter, top = 10.dp))
        }
        GTextField(
            value = uiState.keyword,
            onValueChange = onKeywordChanged,
            label = stringResource(R.string.exercise_search_label),
            placeholder = stringResource(R.string.exercise_search_hint),
            labelVisible = false,
            leadingIcon = "search",
            onClear = { onKeywordChanged("") },
            modifier = Modifier.fillMaxWidth().padding(start = spacing.gutter, end = spacing.gutter, top = spacing.gap),
        )
        if (uiState.bodyPartLocked) {
            LockedChips(uiState.bodyPart, Modifier.padding(start = spacing.gutter, end = spacing.gutter, top = 10.dp))
        } else {
            FlowRow(
                modifier =
                    Modifier.fillMaxWidth().selectableGroup().padding(
                        start = spacing.gutter,
                        end = spacing.gutter,
                        top = spacing.gap,
                    ),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                CHIP_ORDER.forEach { bodyPart ->
                    GChip(
                        text = bodyPartLabel(bodyPart),
                        selected = uiState.bodyPart == bodyPart,
                        onClick = { onBodyPartSelected(bodyPart) },
                    )
                }
            }
        }
        PullToRefreshBox(
            isRefreshing = uiState.isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = spacing.gap, bottom = spacing.large),
            ) {
                uiState.notice?.let { notice ->
                    item(key = "notice") {
                        GCallout(
                            text =
                                stringResource(
                                    when (notice) {
                                        CatalogNotice.FIRST_CONNECTION -> R.string.exercise_first_connection
                                        CatalogNotice.CONNECTION -> R.string.exercise_connection_failed
                                        CatalogNotice.REFRESH_FAILED -> R.string.exercise_refresh_failed
                                    },
                                ),
                            modifier = Modifier.padding(horizontal = spacing.gutter, vertical = spacing.small),
                        )
                        if (!uiState.isRefreshing) {
                            GWorkoutListItem(
                                title = stringResource(R.string.exercise_retry),
                                onClick = onRefresh,
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                }
                when {
                    uiState.isLoading && uiState.exercises.isEmpty() -> {
                        item(key = "loading") {
                            Hint(stringResource(R.string.exercise_loading))
                            Column(
                                modifier = Modifier.padding(horizontal = spacing.gutter),
                                verticalArrangement = Arrangement.spacedBy(spacing.gap),
                            ) {
                                repeat(3) { KkugiSkeleton(modifier = Modifier.fillMaxWidth().height(spacing.touchTarget)) }
                            }
                        }
                    }
                    uiState.hasCatalog && uiState.exercises.isEmpty() -> {
                        item(key = "empty") { Hint(stringResource(R.string.exercise_no_results)) }
                    }
                    uiState.hasCatalog -> {
                        itemsIndexed(uiState.exercises, key = { _, exercise -> exercise.id }) { index, exercise ->
                            ExerciseRow(
                                exercise = exercise,
                                first = index == 0,
                                last = index == uiState.exercises.lastIndex,
                                mode =
                                    when {
                                        uiState.swapMode -> RowMode.SWAP
                                        uiState.multiSelect -> RowMode.MULTI
                                        else -> RowMode.SINGLE
                                    },
                                selected =
                                    if (uiState.swapMode) {
                                        exercise.id == uiState.swapSelectedId
                                    } else {
                                        exercise.id in
                                            uiState.selectedIds
                                    },
                                current = exercise.id == uiState.currentExerciseId,
                                enabled = !uiState.isLoading && !returning && exercise.id != uiState.currentExerciseId,
                                onClick = {
                                    when {
                                        uiState.swapMode -> onSwapPicked(exercise.id)
                                        uiState.multiSelect -> onExerciseToggled(exercise.id)
                                        else -> onExerciseSelected(exercise.id)
                                    }
                                },
                            )
                        }
                    }
                }
                item(key = "attribution") { Hint(stringResource(R.string.exercise_attribution)) }
            }
        }
        if (uiState.swapMode) {
            val picked = uiState.exercises.find { it.id == uiState.swapSelectedId }
            GFootBar {
                GButton(
                    text =
                        if (picked != null) {
                            stringResource(R.string.w_routine_swap_confirm, picked.nameKo.withDirectionParticle())
                        } else {
                            stringResource(R.string.w_routine_swap_none)
                        },
                    onClick = onSwapConfirmed,
                    enabled = picked != null && !returning,
                )
            }
        } else if (uiState.multiSelect) {
            val count = uiState.selectedIds.size
            GFootBar {
                GButton(
                    text =
                        if (count > 0) {
                            stringResource(R.string.exercise_add_selected, count)
                        } else {
                            stringResource(R.string.exercise_add_none)
                        },
                    onClick = onAddSelected,
                    enabled = count > 0 && !returning,
                )
            }
        }
    }
}

private enum class RowMode { SINGLE, MULTI, SWAP }

/**
 * `.gl .it`: 줄 앞의 시작 자세 그림(44), 이름(14px 700), 영어 이름 · 기록 방식(11.5px 흐림), 복수 선택이면 26 크기 둥근 체크.
 * 시안대로 부위·장비는 줄에 적지 않는다. 부위는 위 칩으로 고른다(시안이 확정 요구사항 REQ-WORKOUT-04의 "부위·장비"와 다르다. 시안을 따랐다).
 * 바꾸기 모드(W45)는 그림(40), 이름 600과 "지금", 부위 · 장비 · 기록 방식, 하나만 고르는 둥근 표시다
 */
@Composable
private fun ExerciseRow(
    exercise: Exercise,
    first: Boolean,
    last: Boolean,
    mode: RowMode,
    selected: Boolean,
    current: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = GTheme.colors
    val radius = GTheme.radius.card
    val shape: Shape =
        RoundedCornerShape(
            topStart = if (first) radius else 0.dp,
            topEnd = if (first) radius else 0.dp,
            bottomStart = if (last) radius else 0.dp,
            bottomEnd = if (last) radius else 0.dp,
        )
    val line = colors.line
    val interaction =
        when (mode) {
            RowMode.MULTI -> Modifier.toggleable(value = selected, enabled = enabled, role = Role.Checkbox, onValueChange = { onClick() })
            RowMode.SWAP -> Modifier.selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            RowMode.SINGLE -> Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        }
    val swap = mode == RowMode.SWAP
    Row(
        Modifier
            .padding(horizontal = GTheme.spacing.gutter)
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surface)
            .drawBehind {
                if (!first) drawRect(line, Offset(14.dp.toPx(), 0f), Size(size.width - 28.dp.toPx(), 1.dp.toPx()))
            }.then(interaction)
            .heightIn(min = if (swap) 50.dp else GTheme.spacing.touchTarget)
            .padding(horizontal = if (swap) 12.dp else 14.dp, vertical = if (swap) 7.dp else 11.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ExerciseThumbnail(exercise.startImageUrl, size = if (swap) 40.dp else 44.dp)
        Column(Modifier.weight(1f)) {
            if (swap) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    GText(exercise.nameKo, style = GTheme.typography.body.copy(fontWeight = FontWeight.SemiBold))
                    if (current) {
                        GText(
                            stringResource(R.string.w_routine_swap_current),
                            style = GTheme.typography.caption.copy(fontSize = 11.5.sp),
                            color = colors.muted,
                        )
                    }
                }
                GText(
                    stringResource(
                        R.string.w_routine_swap_row,
                        bodyPartLabel(exercise.bodyPart),
                        equipmentLabel(exercise.equipment),
                        recordTypeLabel(exercise.recordType),
                    ),
                    style = GTheme.typography.caption.copy(fontSize = 11.5.sp),
                    color = colors.muted,
                )
            } else {
                GText(
                    exercise.nameKo,
                    style = GTheme.typography.option.copy(fontWeight = FontWeight.Bold),
                    color = if (enabled) colors.text else colors.muted,
                )
                GText(
                    stringResource(R.string.w_routine_exercise_row, exercise.nameEn, recordTypeLabel(exercise.recordType)),
                    style = GTheme.typography.caption.copy(fontSize = 11.5.sp),
                    color = colors.muted,
                )
            }
        }
        when (mode) {
            RowMode.MULTI -> CheckMark(selected)
            RowMode.SWAP ->
                CheckMark(
                    selected,
                    selectedColor = colors.primaryInk,
                    size = 30.dp,
                    modifier = if (current) Modifier.alpha(0.35f) else Modifier,
                )
            RowMode.SINGLE -> Unit
        }
    }
}

/**
 * 시작 자세 그림(S15P31E101-265). 받기 전이나 그림이 없는 운동은 회색 바탕에 아령 아이콘을 둔다.
 * 그림은 흰 바탕 선화라 받은 뒤에는 흰 바탕과 옅은 테두리로 바꾸고, 잘리지 않게 칸 안에 맞춘다.
 * 이름이 바로 옆에 있으므로 그림은 읽지 않는다(contentDescription 없음).
 */
@Composable
private fun ExerciseThumbnail(
    imageUrl: String?,
    size: Dp,
) {
    val colors = GTheme.colors
    var loaded by remember(imageUrl) { mutableStateOf(false) }
    val shape = RoundedCornerShape(THUMBNAIL_RADIUS)
    Box(
        modifier =
            Modifier
                .size(size)
                .clip(shape)
                .background(if (loaded) colors.surface else colors.neutral)
                .then(if (loaded) Modifier.border(1.dp, colors.line, shape) else Modifier)
                .testTag(EXERCISE_THUMBNAIL_TAG),
        contentAlignment = Alignment.Center,
    ) {
        if (imageUrl != null) {
            AsyncImage(
                model = imageUrl,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                onState = { loaded = it is AsyncImagePainter.State.Success },
                modifier = Modifier.fillMaxSize().padding(2.dp),
            )
        }
        if (!loaded) GIcon("dumb", null, tint = colors.muted, size = size * THUMBNAIL_ICON_RATIO)
    }
}

internal const val EXERCISE_THUMBNAIL_TAG = "exerciseThumbnail"

private val THUMBNAIL_RADIUS = 10.dp
private const val THUMBNAIL_ICON_RATIO = 0.45f

@Composable
private fun CheckMark(
    selected: Boolean,
    modifier: Modifier = Modifier,
    selectedColor: Color = GTheme.colors.primary,
    size: Dp = 26.dp,
) {
    val colors = GTheme.colors
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .then(
                if (selected) {
                    Modifier.background(selectedColor)
                } else {
                    Modifier.border(2.dp, colors.controlBorder, CircleShape)
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) GIcon("check", null, tint = colors.surface, size = if (size > 26.dp) 15.dp else 14.dp)
    }
}

/** W45 맥락 줄: 흐린 "전신 A · 러닝머신 대신"과, 부위가 고정이면 그 이유("유산소 자리라서 유산소 운동만 고를 수 있어요") */
@Composable
private fun SwapContext(
    uiState: ExerciseSearchUiState,
    modifier: Modifier = Modifier,
) {
    val colors = GTheme.colors
    val currentName = uiState.exercises.find { it.id == uiState.currentExerciseId }?.nameKo ?: uiState.currentExerciseName
    val instead = currentName?.let { stringResource(R.string.w_routine_swap_instead, it) }
    val context = listOfNotNull(uiState.routineName, instead).joinToString(" · ")
    val bodyPart = uiState.bodyPart
    Column(modifier) {
        if (context.isNotEmpty()) GText(context, style = GTheme.typography.caption.copy(fontSize = 11.5.sp), color = colors.muted)
        if (uiState.bodyPartLocked && bodyPart != null) {
            val part = bodyPartLabel(bodyPart)
            GText(
                stringResource(R.string.w_routine_swap_locked_reason, part, part),
                style = GTheme.typography.body.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Medium),
                color = colors.subtleText,
            )
        }
    }
}

/** 부위 고정 칩 줄(W45): 다른 부위는 흐린 칩(#EEF0F3 바탕, #C5CCD3 글자)으로 막고 고정 부위는 잉크 칩에 자물쇠 */
@Composable
private fun LockedChips(
    locked: BodyPart?,
    modifier: Modifier = Modifier,
) {
    val colors = GTheme.colors
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LOCKED_ORDER.forEach { part ->
            val on = part == locked
            val label = bodyPartLabel(part)
            val description =
                if (on) {
                    stringResource(
                        R.string.w_routine_swap_locked_chip,
                        label,
                    )
                } else {
                    stringResource(R.string.w_routine_swap_blocked_chip, label)
                }
            Row(
                Modifier
                    .height(28.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (on) colors.ink else Color(0xFFEEF0F3))
                    .clearAndSetSemantics { contentDescription = description }
                    .padding(horizontal = if (on) 8.dp else 7.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (on) GIcon("lock", null, tint = colors.surface, size = 11.dp)
                GText(
                    label,
                    style = GTheme.typography.chip.copy(fontSize = 11.sp),
                    color = if (on) colors.surface else Color(0xFFC5CCD3),
                    maxLines = 1,
                )
            }
        }
    }
}

/** 시안 W45 순서. 고정 부위가 이 목록 밖일 일은 없다 */
private val LOCKED_ORDER: List<BodyPart> =
    listOf(BodyPart.CHEST, BodyPart.BACK, BodyPart.SHOULDER, BodyPart.ARM, BodyPart.LOWER_BODY, BodyPart.CORE, BodyPart.CARDIO)

/** 받침이 있고 ㄹ이 아니면 "으로", 아니면 "로"("로잉 머신으로", "스텝밀로") */
internal fun String.withDirectionParticle(): String {
    val last = trimEnd().lastOrNull() ?: return this
    val final = if (last in '가'..'힣') (last - '가') % HANGUL_FINALS else 0
    return this + if (final != 0 && final != RIEUL_FINAL) "으로" else "로"
}

private const val HANGUL_FINALS = 28
private const val RIEUL_FINAL = 8

@Composable
private fun equipmentLabel(equipment: Equipment): String =
    stringResource(
        when (equipment) {
            Equipment.BARBELL -> R.string.exercise_equipment_barbell
            Equipment.DUMBBELL -> R.string.exercise_equipment_dumbbell
            Equipment.CABLE -> R.string.exercise_equipment_cable
            Equipment.MACHINE -> R.string.exercise_equipment_machine
            Equipment.SMITH_MACHINE -> R.string.exercise_equipment_smith
            Equipment.PLATE -> R.string.exercise_equipment_plate
            Equipment.BODYWEIGHT -> R.string.exercise_equipment_bodyweight
        },
    )

@Composable
private fun Hint(text: String) {
    GText(
        text,
        Modifier.padding(horizontal = GTheme.spacing.gutter, vertical = GTheme.spacing.small),
        style = GTheme.typography.lbl,
        color = GTheme.colors.muted,
    )
}

/** 시안 W4 순서(전체·가슴·등·어깨·하체·팔·코어). 시안에 없는 유산소는 끝에 둔다(S15P31E101-487) */
private val CHIP_ORDER: List<BodyPart?> =
    listOf(null, BodyPart.CHEST, BodyPart.BACK, BodyPart.SHOULDER, BodyPart.LOWER_BODY, BodyPart.ARM, BodyPart.CORE, BodyPart.CARDIO)

@Composable
private fun recordTypeLabel(recordType: RecordType): String =
    stringResource(
        when (recordType) {
            RecordType.WEIGHT_REPS -> R.string.exercise_record_weight_reps
            RecordType.REPS -> R.string.exercise_record_reps
            RecordType.DURATION -> R.string.exercise_record_duration
        },
    )

@Composable
private fun bodyPartLabel(bodyPart: BodyPart?): String =
    stringResource(
        when (bodyPart) {
            null -> R.string.exercise_body_all
            BodyPart.LOWER_BODY -> R.string.exercise_body_lower
            BodyPart.BACK -> R.string.exercise_body_back
            BodyPart.CHEST -> R.string.exercise_body_chest
            BodyPart.SHOULDER -> R.string.exercise_body_shoulder
            BodyPart.ARM -> R.string.exercise_body_arm
            BodyPart.CORE -> R.string.exercise_body_core
            BodyPart.CARDIO -> R.string.exercise_body_cardio
        },
    )
