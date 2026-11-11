package com.nyamnyam.feature.workout.ui.exercisesearch

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
 * W4 운동 찾기(시안 G, S15P31E101-645). 검색창, 부위 칩, 운동 줄(한국어 이름, 영어 이름 · 기록 방식)로 구성한다.
 * 복수 선택이면 줄 오른쪽에 둥근 체크를 두고 아래 "N개 추가"로 한 번에 돌려준다. 단일 선택이면 줄을 누르는 즉시 돌려준다.
 */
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
) {
    val spacing = GTheme.spacing
    val returning = uiState.pendingSelectedExerciseId != null || uiState.pendingSelectedExerciseIds != null
    Column(modifier = modifier.fillMaxSize().background(GTheme.colors.background).imePadding()) {
        GAppBar(
            title = stringResource(if (uiState.multiSelect) R.string.exercise_search_add_title else R.string.exercise_search_title),
            onBack = onBack,
            action = {
                if (!uiState.isRefreshing && !uiState.isLoading) {
                    GText(
                        stringResource(R.string.exercise_refresh),
                        Modifier.clickable(role = Role.Button, onClick = onRefresh).padding(horizontal = spacing.small),
                        style = GTheme.typography.body.copy(fontWeight = FontWeight.SemiBold),
                        color = GTheme.colors.primaryInk,
                    )
                }
            },
        )
        GTextField(
            value = uiState.keyword,
            onValueChange = onKeywordChanged,
            label = stringResource(R.string.exercise_search_label),
            placeholder = stringResource(R.string.exercise_search_hint),
            labelVisible = false,
            leadingIcon = "search",
            onClear = { onKeywordChanged("") },
            modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.gutter, vertical = spacing.small),
        )
        if (uiState.bodyPartLocked) {
            GText(
                stringResource(R.string.exercise_search_locked_cardio),
                Modifier.padding(horizontal = spacing.gutter, vertical = spacing.small),
                color = GTheme.colors.muted,
            )
        } else {
            FlowRow(
                modifier = Modifier.fillMaxWidth().selectableGroup().padding(horizontal = spacing.gutter, vertical = spacing.small),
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
        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (uiState.isRefreshing) {
                item(key = "refreshing") { Hint(stringResource(R.string.exercise_refreshing)) }
            }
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
                    item(key = "sort") { Hint(stringResource(R.string.exercise_sort_order)) }
                    itemsIndexed(uiState.exercises, key = { _, exercise -> exercise.id }) { index, exercise ->
                        ExerciseRow(
                            exercise = exercise,
                            first = index == 0,
                            last = index == uiState.exercises.lastIndex,
                            multiSelect = uiState.multiSelect,
                            selected = exercise.id in uiState.selectedIds,
                            enabled = !uiState.isLoading && !returning,
                            onClick = {
                                if (uiState.multiSelect) onExerciseToggled(exercise.id) else onExerciseSelected(exercise.id)
                            },
                        )
                    }
                }
            }
            item(key = "attribution") { Hint(stringResource(R.string.exercise_attribution)) }
        }
        if (uiState.multiSelect) {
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

/**
 * `.gl .it`: 이름(14px 700), 영어 이름 · 부위 · 장비 · 기록 방식(11.5px 흐림), 복수 선택이면 26 크기 둥근 체크.
 * 시안은 영어 이름과 기록 방식만 적지만, 확정 요구사항 REQ-WORKOUT-04(이름·부위·장비)를 따라 부위와 장비를 더한다
 */
@Composable
private fun ExerciseRow(
    exercise: Exercise,
    first: Boolean,
    last: Boolean,
    multiSelect: Boolean,
    selected: Boolean,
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
        if (multiSelect) {
            Modifier.toggleable(value = selected, enabled = enabled, role = Role.Checkbox, onValueChange = { onClick() })
        } else {
            Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        }
    Row(
        Modifier
            .padding(horizontal = GTheme.spacing.gutter)
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surface)
            .drawBehind {
                if (!first) drawRect(line, Offset(14.dp.toPx(), 0f), Size(size.width - 28.dp.toPx(), 1.dp.toPx()))
            }.then(interaction)
            .heightIn(min = GTheme.spacing.touchTarget)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ExerciseThumbnail(exercise.startImageUrl)
        Column(Modifier.weight(1f)) {
            GText(
                exercise.nameKo,
                style = GTheme.typography.option.copy(fontWeight = FontWeight.Bold),
                color = if (enabled) colors.text else colors.muted,
            )
            GText(
                stringResource(
                    R.string.exercise_row_detail,
                    exercise.nameEn,
                    bodyPartLabel(exercise.bodyPart),
                    equipmentLabel(exercise.equipment),
                    recordTypeLabel(exercise.recordType),
                ),
                style = GTheme.typography.lbl,
                color = colors.muted,
            )
        }
        if (multiSelect) CheckMark(selected)
    }
}

@Composable
private fun CheckMark(selected: Boolean) {
    val colors = GTheme.colors
    Box(
        Modifier
            .size(26.dp)
            .clip(CircleShape)
            .then(
                if (selected) {
                    Modifier.background(colors.primary)
                } else {
                    Modifier.border(2.dp, colors.controlBorder, CircleShape)
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) GIcon("check", null, tint = colors.surface, size = 14.dp)
    }
}

/**
 * 시작 자세 그림. S3 공개 URL에서 받고, 그림이 없거나 받는 중이거나 받지 못하면 덤벨 아이콘을 보인다(S15P31E101-265).
 * 운동 이름이 바로 옆에 있어 장식으로 보고 설명을 붙이지 않는다
 */
@Composable
private fun ExerciseThumbnail(imageUrl: String?) {
    var loaded by remember { mutableStateOf(false) }
    Box(
        modifier =
            Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(GTheme.radius.field))
                .background(GTheme.colors.neutral)
                .testTag(EXERCISE_THUMBNAIL_TAG),
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = imageUrl,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            onState = { loaded = it is AsyncImagePainter.State.Success },
            modifier = Modifier.fillMaxSize(),
        )
        if (!loaded) GIcon("dumb", null, tint = GTheme.colors.muted, size = 20.dp)
    }
}

@Composable
private fun Hint(text: String) {
    GText(
        text,
        Modifier.padding(horizontal = GTheme.spacing.gutter, vertical = GTheme.spacing.small),
        style = GTheme.typography.lbl,
        color = GTheme.colors.muted,
    )
}

internal const val EXERCISE_THUMBNAIL_TAG = "exerciseThumbnail"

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
