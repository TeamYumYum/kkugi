package com.nyamnyam.feature.workout.ui.exercisesearch

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import com.nyamnyam.designsystem.component.KkugiSkeleton
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GCallout
import com.nyamnyam.designsystem.g.GChip
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.icon.KkugiIcon
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.Equipment
import com.nyamnyam.feature.workout.ui.g.GWorkoutListItem
import com.nyamnyam.feature.workout.ui.g.GWorkoutTextField

@Composable
fun GExerciseSearchScreen(
    uiState: ExerciseSearchUiState,
    onBack: () -> Unit,
    onKeywordChanged: (String) -> Unit,
    onBodyPartSelected: (BodyPart?) -> Unit,
    onRefresh: () -> Unit,
    onExerciseSelected: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = GTheme.spacing
    Column(modifier = modifier.fillMaxSize().background(GTheme.colors.background).imePadding()) {
        GAppBar(
            title = stringResource(R.string.exercise_search_title),
            onBack = onBack,
            action = {
                if (!uiState.isRefreshing && !uiState.isLoading) {
                    GButton(
                        text = stringResource(R.string.exercise_refresh),
                        onClick = onRefresh,
                    )
                }
            },
        )
        GWorkoutTextField(
            value = uiState.keyword,
            onValueChange = onKeywordChanged,
            label = stringResource(R.string.exercise_search_label),
            placeholder = stringResource(R.string.exercise_search_placeholder),
            modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.gutter),
        )
        if (uiState.bodyPartLocked) {
            Text(
                text = stringResource(R.string.exercise_search_locked_cardio),
                style = GTheme.typography.body,
                color = GTheme.colors.muted,
                modifier = Modifier.padding(horizontal = spacing.gutter, vertical = spacing.small),
            )
        } else {
            Row(
                modifier =
                    Modifier
                        .horizontalScroll(rememberScrollState())
                        .selectableGroup()
                        .padding(horizontal = spacing.gutter, vertical = spacing.small),
                horizontalArrangement = Arrangement.spacedBy(spacing.small),
            ) {
                (listOf<BodyPart?>(null) + BodyPart.entries).forEach { bodyPart ->
                    GChip(
                        text = gBodyPartLabel(bodyPart),
                        selected = uiState.bodyPart == bodyPart,
                        onClick = { onBodyPartSelected(bodyPart) },
                    )
                }
            }
        }
        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (uiState.isRefreshing) {
                item {
                    Text(
                        text = stringResource(R.string.exercise_refreshing),
                        style = GTheme.typography.body,
                        modifier = Modifier.padding(horizontal = spacing.gutter, vertical = spacing.small),
                    )
                }
            }
            uiState.notice?.let { notice ->
                item {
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
                    item {
                        Text(
                            text = stringResource(R.string.exercise_loading),
                            style = GTheme.typography.body,
                            modifier = Modifier.padding(spacing.gutter),
                        )
                        Column(
                            modifier = Modifier.padding(horizontal = spacing.gutter),
                            verticalArrangement = Arrangement.spacedBy(spacing.gap),
                        ) {
                            repeat(3) { KkugiSkeleton(modifier = Modifier.fillMaxWidth().height(spacing.touchTarget)) }
                        }
                    }
                }
                uiState.hasCatalog && uiState.exercises.isEmpty() -> {
                    item {
                        Text(
                            text = stringResource(R.string.exercise_no_results),
                            style = GTheme.typography.body,
                            modifier = Modifier.padding(spacing.gutter),
                        )
                    }
                }
                uiState.hasCatalog -> {
                    item {
                        Text(
                            text = stringResource(R.string.exercise_sort_order),
                            style = GTheme.typography.body,
                            color = GTheme.colors.muted,
                            modifier = Modifier.padding(horizontal = spacing.gutter, vertical = spacing.small),
                        )
                    }
                    items(uiState.exercises, key = { it.id }) { exercise ->
                        GWorkoutListItem(
                            title = exercise.nameKo,
                            detail =
                                stringResource(
                                    R.string.exercise_detail,
                                    exercise.nameEn,
                                    gBodyPartLabel(exercise.bodyPart),
                                    gEquipmentLabel(exercise.equipment),
                                ),
                            prefix = { gExerciseThumbnail(exercise.startImageUrl) },
                            enabled = !uiState.isLoading && uiState.pendingSelectedExerciseId == null,
                            onClick = { onExerciseSelected(exercise.id) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }
            }
            item {
                Text(
                    text = stringResource(R.string.exercise_attribution),
                    style = GTheme.typography.body,
                    color = GTheme.colors.muted,
                    modifier = Modifier.padding(spacing.gutter),
                )
            }
        }
    }
}

/**
 * 시작 자세 그림. S3 공개 URL에서 받고, 그림이 없거나 받는 중이거나 받지 못하면 덤벨 아이콘을 보인다(S15P31E101-265).
 * 아이콘은 [KkugiIcon]이라 행의 글자색(비활성 포함)을 따른다. 운동 이름이 바로 옆에 있어 장식으로 보고 설명을 붙이지 않는다
 */
@Composable
private fun gExerciseThumbnail(imageUrl: String?) {
    var loaded by remember { mutableStateOf(false) }
    Box(
        modifier =
            Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(GTheme.radius.field))
                .background(GTheme.colors.neutral)
                .testTag(G_EXERCISE_THUMBNAIL_TAG),
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = imageUrl,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            onState = { loaded = it is AsyncImagePainter.State.Success },
            modifier = Modifier.fillMaxSize(),
        )
        if (!loaded) KkugiIcon(icon = KkugiIcons.dumbbell, contentDescription = null, size = 22.dp)
    }
}

internal const val G_EXERCISE_THUMBNAIL_TAG = "exerciseThumbnail"

@Composable
private fun gBodyPartLabel(bodyPart: BodyPart?): String =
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
private fun gEquipmentLabel(equipment: Equipment): String =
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
