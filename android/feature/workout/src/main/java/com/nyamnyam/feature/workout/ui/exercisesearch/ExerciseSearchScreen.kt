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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import com.nyamnyam.designsystem.component.KkugiAppBar
import com.nyamnyam.designsystem.component.KkugiAppBarTextAction
import com.nyamnyam.designsystem.component.KkugiCallout
import com.nyamnyam.designsystem.component.KkugiChip
import com.nyamnyam.designsystem.component.KkugiListItem
import com.nyamnyam.designsystem.component.KkugiSkeleton
import com.nyamnyam.designsystem.component.KkugiTextField
import com.nyamnyam.designsystem.icon.KkugiIcon
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.Equipment
import com.nyamnyam.feature.workout.data.model.Exercise
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.WeightType

@Composable
fun ExerciseSearchScreen(
    uiState: ExerciseSearchUiState,
    onBack: () -> Unit,
    onKeywordChanged: (String) -> Unit,
    onBodyPartSelected: (BodyPart?) -> Unit,
    onRefresh: () -> Unit,
    onExerciseSelected: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = KkugiTheme.spacing
    Column(modifier = modifier.fillMaxSize().imePadding()) {
        KkugiAppBar(
            title = stringResource(R.string.exercise_search_title),
            onBack = onBack,
            actions = {
                if (!uiState.isRefreshing && !uiState.isLoading) {
                    KkugiAppBarTextAction(text = stringResource(R.string.exercise_refresh), onClick = onRefresh)
                }
            },
        )
        KkugiTextField(
            value = uiState.keyword,
            onValueChange = onKeywordChanged,
            label = stringResource(R.string.exercise_search_label),
            placeholder = stringResource(R.string.exercise_search_placeholder),
            modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.globalGutter),
        )
        Row(
            modifier =
                Modifier
                    .horizontalScroll(rememberScrollState())
                    .selectableGroup()
                    .padding(horizontal = spacing.globalGutter, vertical = spacing.x2),
            horizontalArrangement = Arrangement.spacedBy(spacing.betweenChips),
        ) {
            (listOf<BodyPart?>(null) + BodyPart.entries).forEach { bodyPart ->
                KkugiChip(
                    text = bodyPartLabel(bodyPart),
                    selected = uiState.bodyPart == bodyPart,
                    onClick = { onBodyPartSelected(bodyPart) },
                    role = Role.RadioButton,
                )
            }
        }
        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (uiState.isRefreshing) {
                item {
                    Text(
                        text = stringResource(R.string.exercise_refreshing),
                        style = KkugiTheme.typography.t5,
                        modifier = Modifier.padding(horizontal = spacing.globalGutter, vertical = spacing.x2),
                    )
                }
            }
            uiState.notice?.let { notice ->
                item {
                    KkugiCallout(
                        text =
                            stringResource(
                                when (notice) {
                                    CatalogNotice.FIRST_CONNECTION -> R.string.exercise_first_connection
                                    CatalogNotice.CONNECTION -> R.string.exercise_connection_failed
                                    CatalogNotice.REFRESH_FAILED -> R.string.exercise_refresh_failed
                                },
                            ),
                        modifier = Modifier.padding(horizontal = spacing.globalGutter, vertical = spacing.x2),
                    )
                    if (!uiState.isRefreshing) {
                        KkugiListItem(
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
                            style = KkugiTheme.typography.t5,
                            modifier = Modifier.padding(spacing.globalGutter),
                        )
                        Column(
                            modifier = Modifier.padding(horizontal = spacing.globalGutter),
                            verticalArrangement = Arrangement.spacedBy(spacing.x3),
                        ) {
                            repeat(3) { KkugiSkeleton(modifier = Modifier.fillMaxWidth().height(spacing.x12)) }
                        }
                    }
                }
                uiState.hasCatalog && uiState.exercises.isEmpty() -> {
                    item {
                        Text(
                            text = stringResource(R.string.exercise_no_results),
                            style = KkugiTheme.typography.t4,
                            modifier = Modifier.padding(spacing.globalGutter),
                        )
                    }
                }
                uiState.hasCatalog -> {
                    item {
                        Text(
                            text = stringResource(R.string.exercise_sort_order),
                            style = KkugiTheme.typography.t5,
                            color = KkugiTheme.colors.fgNeutralMuted,
                            modifier = Modifier.padding(horizontal = spacing.globalGutter, vertical = spacing.x2),
                        )
                    }
                    items(uiState.exercises, key = { it.id }) { exercise ->
                        KkugiListItem(
                            title = exercise.nameKo,
                            detail =
                                stringResource(
                                    R.string.exercise_detail,
                                    exercise.nameEn,
                                    bodyPartLabel(exercise.bodyPart),
                                    equipmentLabel(exercise.equipment),
                                ),
                            prefix = { ExerciseThumbnail(exercise.startImageUrl) },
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
                    style = KkugiTheme.typography.t5,
                    color = KkugiTheme.colors.fgNeutralMuted,
                    modifier = Modifier.padding(spacing.globalGutter),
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
private fun ExerciseThumbnail(imageUrl: String?) {
    var loaded by remember { mutableStateOf(false) }
    Box(
        modifier =
            Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(KkugiTheme.radius.r2))
                .background(KkugiTheme.colors.bgNeutralWeak)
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
        if (!loaded) KkugiIcon(icon = KkugiIcons.dumbbell, contentDescription = null, size = 22.dp)
    }
}

internal const val EXERCISE_THUMBNAIL_TAG = "exerciseThumbnail"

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

@Preview(showBackground = true)
@Composable
private fun ExerciseSearchContentPreview() =
    ExerciseSearchPreview(ExerciseSearchUiState(hasCatalog = true, isLoading = false, exercises = previewExercises))

@Preview(showBackground = true)
@Composable
private fun ExerciseSearchLoadingPreview() = ExerciseSearchPreview(ExerciseSearchUiState())

@Preview(showBackground = true)
@Composable
private fun ExerciseSearchFirstConnectionPreview() =
    ExerciseSearchPreview(ExerciseSearchUiState(isLoading = false, notice = CatalogNotice.FIRST_CONNECTION))

@Preview(showBackground = true)
@Composable
private fun ExerciseSearchEmptyPreview() =
    ExerciseSearchPreview(ExerciseSearchUiState(hasCatalog = true, isLoading = false, keyword = "없는 종목"))

@Preview(showBackground = true)
@Composable
private fun ExerciseSearchConnectionPreview() =
    ExerciseSearchPreview(
        ExerciseSearchUiState(hasCatalog = true, isLoading = false, exercises = previewExercises, notice = CatalogNotice.CONNECTION),
    )

@Composable
private fun ExerciseSearchPreview(state: ExerciseSearchUiState) {
    KkugiTheme {
        ExerciseSearchScreen(state, onBack = {}, onKeywordChanged = {}, onBodyPartSelected = {}, onRefresh = {}, onExerciseSelected = {})
    }
}

private val previewExercises =
    listOf(
        Exercise(42, "바벨 벤치프레스", "Barbell Bench Press", BodyPart.CHEST, Equipment.BARBELL, RecordType.WEIGHT_REPS, WeightType.EXTERNAL),
        Exercise(
            3,
            "머신 숄더 프레스",
            "Seated Shoulder Press Machine",
            BodyPart.SHOULDER,
            Equipment.MACHINE,
            RecordType.WEIGHT_REPS,
            WeightType.EXTERNAL,
        ),
    )
