package com.nyamnyam.feature.meal.ui.mealedit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GSheet
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.meal.ui.mealdetail.formatKcal
import com.nyamnyam.feature.meal.ui.mealdetail.mealName

/**
 * 오늘 식사 삭제 확인(REQ-MEAL-09). :app이 식사 상세 위에 띄운다. HTML에는 확인 단계가 없지만 되돌릴 수 없는 동작이라
 * G 시트(`.dim` + `.sheet` + `.grip`)로 확인을 받는다. 서버가 삭제를 받아들인 뒤에만 [onDeleted]를 부른다. 지우는 중에는 닫히지 않는다
 * (덮개·뒤로·끌기를 막는다). `취소`·`닫기`는 시트가 내려가는 전환을 마친 뒤 [onDismiss]를 부른다.
 *
 * @param onDismiss 취소하거나 바깥을 눌렀을 때. 지난 날짜라 지울 수 없을 때의 "닫기"도 이것이다
 * @param onDeleted 지웠거나 이미 지워진 기록일 때. 식단 목록으로 돌아가며 목록이 다시 읽는다
 */
@Composable
fun MealDeleteDialog(
    mealId: Long,
    onDismiss: () -> Unit,
    onDeleted: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MealDeleteViewModel = hiltViewModel(key = "meal-delete"),
) {
    LaunchedEffect(mealId) { viewModel.start(mealId) }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(uiState.deleted) { if (uiState.deleted) onDeleted() }
    // 닫는 전환을 시작한 뒤(0.35초 안)에 `삭제하기`를 눌렀으면 전환이 끝나도 지우는 중이다. 그때는 지우기가 끝나기를
    // 기다렸다가, 지웠으면 위의 onDeleted로, 실패했으면 여기서 닫는다
    var closeRequested by remember { mutableStateOf(false) }
    LaunchedEffect(closeRequested, uiState.isDeleting, uiState.status) {
        if (!closeRequested || uiState.isDeleting || uiState.deleted) return@LaunchedEffect
        // 그사이 이미 지워진 기록으로 밝혀졌으면 사라진 기록의 상세에 남지 않게 목록으로 간다
        if (uiState.status == MealDeleteStatus.GONE) {
            onDeleted()
        } else if (viewModel.onDismissed()) {
            onDismiss()
        }
    }
    // `취소`를 누르면 시트가 내려가는 동안 `삭제하기`를 받지 않는다
    var cancelling by remember { mutableStateOf(false) }
    GTheme {
        GSheet(
            onDismiss = { if (viewModel.onDismissed()) onDismiss() else closeRequested = true },
            dismissible = !uiState.isDeleting,
        ) {
            MealDeleteContent(
                uiState = uiState,
                onCancel = {
                    cancelling = true
                    dismiss()
                },
                onDelete = { if (!cancelling) viewModel.delete() },
                onRetryLoad = viewModel::onRetryLoad,
                onGone = onDeleted,
                modifier = modifier,
            )
        }
    }
}

/** 시트 안쪽. 확인 단계는 제목·한 줄 설명·버튼 행, 지울 수 없는 단계는 한 줄 문구와 버튼 하나다 */
@Composable
internal fun MealDeleteContent(
    uiState: MealDeleteUiState,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    onRetryLoad: () -> Unit,
    onGone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val muted = GTheme.colors.muted
    when (uiState.status) {
        MealDeleteStatus.LOCKED -> SingleAction("지난 날짜의 기록은 지울 수 없어요", "닫기", onCancel, modifier)
        MealDeleteStatus.GONE -> SingleAction("이미 지운 기록이에요", "목록으로", onGone, modifier)
        MealDeleteStatus.LOAD_FAILED -> SingleAction(uiState.error ?: "기록을 불러오지 못했어요.", "다시 시도", onRetryLoad, modifier)
        MealDeleteStatus.LOADING, MealDeleteStatus.READY -> {
            GText(
                "${uiState.mealType?.label ?: "식사"} 기록을 지울까요?",
                modifier.semantics { heading() },
                style = GTheme.typography.body.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold),
            )
            if (uiState.status == MealDeleteStatus.READY) {
                val kcal = uiState.totalKcal?.let { " · ${formatKcal(it)}kcal" }.orEmpty()
                GText("${mealName(uiState.foodNames)}$kcal", color = muted)
            }
            uiState.error?.let { error ->
                GText(
                    error,
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = GTheme.typography.lbl,
                    color = GTheme.colors.danger,
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(BUTTON_GAP)) {
                GButton("취소", onCancel, Modifier.weight(1f), enabled = !uiState.isDeleting, tone = GButtonTone.Neutral)
                GButton(
                    "삭제하기",
                    onDelete,
                    Modifier.weight(2f),
                    enabled = uiState.status == MealDeleteStatus.READY && !uiState.isDeleting,
                    tone = GButtonTone.Danger,
                )
            }
        }
    }
}

@Composable
private fun SingleAction(
    message: String,
    action: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GText(message, modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = GTheme.colors.muted)
    GButton(action, onClick, Modifier.fillMaxWidth())
}

private val BUTTON_GAP = 8.dp
