package com.nyamnyam.feature.coaching.ui.weightrecord

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import com.nyamnyam.designsystem.component.KkugiAppBar
import com.nyamnyam.designsystem.component.KkugiBottomCta
import com.nyamnyam.designsystem.component.KkugiBottomCtaStyle
import com.nyamnyam.designsystem.component.KkugiButton
import com.nyamnyam.designsystem.component.KkugiButtonSize
import com.nyamnyam.designsystem.component.KkugiButtonVariant
import com.nyamnyam.designsystem.component.KkugiListHeader
import com.nyamnyam.designsystem.component.KkugiListItem
import com.nyamnyam.designsystem.component.KkugiQuantityPicker
import com.nyamnyam.designsystem.component.KkugiQuantityPickerSize
import com.nyamnyam.designsystem.component.KkugiSnackbarHost
import com.nyamnyam.designsystem.component.KkugiTextField
import com.nyamnyam.designsystem.component.KkugiTextFieldSize
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.coaching.data.model.WeightRecord
import java.math.BigDecimal
import java.time.LocalDate

/** 체중 화면이 받는 사용자 동작. */
class WeightRecordActions(
    val onBack: () -> Unit = {},
    val onRetryLoad: () -> Unit = {},
    val onDecrease: () -> Unit = {},
    val onIncrease: () -> Unit = {},
    val onStartEditing: () -> Unit = {},
    val onEditingChange: (String) -> Unit = {},
    val onCommitEditing: () -> Unit = {},
    val onSave: () -> Unit = {},
    val onSelectPeriod: (WeightPeriod) -> Unit = {},
)

/**
 * 상태와 콜백만 받는 무상태 화면. ViewModel은 받지 않는다(규칙 screen-no-viewmodel-param). 상태 수집은 [WeightRecordRoute]가 맡는다.
 *
 * 화면 설계 `coach-weight`의 MVP1 부분이다. 앱바 "체중", 최근 기록 목록, 하단 고정 줄("오늘 체중" 조절기와 "기록" 버튼)이다.
 * 7일 평균·그래프·기간 선택·안내문은 추세(MVP2)라 두지 않는다. 조절기 가운데 숫자를 누르면 입력칸으로 바뀌어 직접 쓸 수 있다(플랜 D5).
 * 오늘 기록이 있으면 하단 줄 위에 "바꿔요" 안내를 보인다(Q-COACH-15). 탭 화면이 아니라 하단 탭 바는 없다.
 */
@Composable
fun WeightRecordScreen(
    uiState: WeightRecordUiState,
    actions: WeightRecordActions,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    val colors = KkugiTheme.colors
    Column(modifier = modifier.fillMaxSize().background(colors.bgLayerDefault)) {
        KkugiAppBar(title = WeightRecordTexts.TITLE, onBack = actions.onBack)
        // 스낵바는 본문 위에 띄워 아래 입력 줄을 가리지 않게 한다
        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
            val bodyModifier = Modifier.fillMaxSize()
            when (uiState.status) {
                WeightRecordStatus.LOADING -> Loading(modifier = bodyModifier)
                WeightRecordStatus.LOAD_FAILED -> LoadFailed(onRetry = actions.onRetryLoad, modifier = bodyModifier)
                WeightRecordStatus.LOADED -> RecordList(records = uiState.records, modifier = bodyModifier)
            }
            KkugiSnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.align(Alignment.BottomCenter).padding(KkugiTheme.spacing.globalGutter),
            )
        }
        if (uiState.status == WeightRecordStatus.LOADED) {
            TodayInput(uiState = uiState, actions = actions)
        }
    }
}

/** 최근 기록 목록. 날짜 내림차순이고, 줄 하나는 "10월 7일 (수)"와 "67.6kg"이다. 스크린 리더는 날짜와 무게를 한 번에 읽는다. */
@Composable
private fun RecordList(
    records: List<WeightRecord>,
    modifier: Modifier = Modifier,
) {
    val spacing = KkugiTheme.spacing
    LazyColumn(modifier = modifier) {
        item { KkugiListHeader(text = WeightRecordTexts.RECENT) }
        if (records.isEmpty()) {
            item {
                Text(
                    text = WeightRecordTexts.EMPTY,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.globalGutter, vertical = spacing.x4),
                    color = KkugiTheme.colors.fgNeutralSubtle,
                    style = KkugiTheme.typography.t4,
                )
            }
        }
        items(records, key = { it.date.toEpochDay() }) { record ->
            val spoken = "${WeightRecordTexts.dateSpoken(record.date)}, ${WeightRecordTexts.weightSpoken(record.weightKg)}"
            KkugiListItem(
                title = WeightRecordTexts.dateLabel(record.date),
                modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = spoken },
                suffix = { Text(text = WeightRecordTexts.weightKg(record.weightKg)) },
            )
        }
        item { Spacer(modifier = Modifier.height(spacing.x4)) }
    }
}

/**
 * 하단 고정 줄. "오늘 체중" 라벨, 조절기(또는 직접 입력칸), "기록" 버튼. 오늘 기록이 있으면 위에 바꾼다는 안내를, 서버가 거절했으면 그 이유를 보인다.
 * 조절기 값이 없으면(기록도 프로필도 못 읽음) 기록할 수 없다.
 */
@Composable
private fun TodayInput(
    uiState: WeightRecordUiState,
    actions: WeightRecordActions,
) {
    val spacing = KkugiTheme.spacing
    val colors = KkugiTheme.colors
    val typography = KkugiTheme.typography
    val notice = uiState.todayRecord?.let { WeightRecordTexts.replaceNotice(it.weightKg) }
    val saveError = uiState.saveError?.let(WeightRecordTexts::saveError)
    if (notice != null || saveError != null) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.globalGutter, vertical = spacing.x2),
            verticalArrangement = Arrangement.spacedBy(spacing.x1),
        ) {
            if (saveError != null) Text(text = saveError, color = colors.fgCritical, style = typography.t3)
            if (notice != null) Text(text = notice, color = colors.fgNeutralSubtle, style = typography.t3)
        }
    }
    KkugiBottomCta(style = KkugiBottomCtaStyle.Line) {
        Text(
            text = WeightRecordTexts.TODAY_LABEL,
            modifier = Modifier.padding(end = spacing.x2),
            color = colors.fgNeutral,
            style = typography.t4,
        )
        val editing = uiState.editing
        if (editing != null) {
            val focusRequester = remember { FocusRequester() }
            var hadFocus by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { focusRequester.requestFocus() }
            KkugiTextField(
                value = editing.text,
                onValueChange = actions.onEditingChange,
                modifier =
                    Modifier
                        .weight(1f)
                        .focusRequester(focusRequester)
                        // 입력칸을 벗어나면(키보드를 닫는 등) 확정을 시도한다(플랜 D5). 처음 포커스를 받기 전의 "없음"은 넘긴다
                        .onFocusChanged { state ->
                            if (hadFocus && !state.isFocused) actions.onCommitEditing()
                            hadFocus = state.isFocused
                        },
                unit = WeightRecordTexts.UNIT,
                errorMessage = editing.error?.let(WeightRecordTexts::inputError),
                size = KkugiTextFieldSize.Medium,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { actions.onCommitEditing() }),
            )
        } else {
            val value = uiState.value
            KkugiQuantityPicker(
                value = value?.let(WeightRecordTexts::weightKg) ?: "—",
                onDecrease = actions.onDecrease,
                onIncrease = actions.onIncrease,
                modifier = Modifier.weight(1f),
                size = KkugiQuantityPickerSize.Medium,
                enabled = value != null && !uiState.isSaving,
                decreaseEnabled = uiState.canDecrease,
                increaseEnabled = uiState.canIncrease,
                isError = saveError != null,
                decreaseLabel = WeightRecordTexts.DECREASE,
                increaseLabel = WeightRecordTexts.INCREASE,
                onValueClick = actions.onStartEditing,
                valueClickLabel = WeightRecordTexts.TYPE_DIRECTLY,
                valueContentDescription = value?.let { "${WeightRecordTexts.TODAY_LABEL}, ${WeightRecordTexts.weightSpoken(it)}" },
            )
        }
        KkugiButton(
            text = if (uiState.isSaving) WeightRecordTexts.SAVING else WeightRecordTexts.RECORD,
            onClick = actions.onSave,
            size = KkugiButtonSize.Medium,
            variant = KkugiButtonVariant.BrandSolid,
            enabled = uiState.canSave,
            loading = uiState.isSaving,
        )
    }
}

@Composable
private fun Loading(modifier: Modifier = Modifier) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = KkugiTheme.colors.fgBrand)
    }
}

@Composable
private fun LoadFailed(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = KkugiTheme.spacing
    Column(
        modifier = modifier.padding(spacing.globalGutter),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.x3, Alignment.CenterVertically),
    ) {
        Text(text = WeightRecordTexts.LOAD_FAILED, color = KkugiTheme.colors.fgNeutralSubtle, style = KkugiTheme.typography.t4)
        KkugiButton(
            text = WeightRecordTexts.RETRY,
            onClick = onRetry,
            size = KkugiButtonSize.Small,
            variant = KkugiButtonVariant.NeutralWeak,
        )
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun WeightRecordScreenPreview() {
    val today = LocalDate.of(2026, 10, 22)
    KkugiTheme {
        WeightRecordScreen(
            uiState =
                WeightRecordUiState(
                    status = WeightRecordStatus.LOADED,
                    today = today,
                    records =
                        listOf(
                            WeightRecord(today, BigDecimal("67.6")),
                            WeightRecord(today.minusDays(1), BigDecimal("68.0")),
                            WeightRecord(today.minusDays(2), BigDecimal("67.9")),
                        ),
                    value = BigDecimal("67.6"),
                ),
            actions = WeightRecordActions(),
        )
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun WeightRecordScreenEmptyPreview() {
    KkugiTheme {
        WeightRecordScreen(
            uiState =
                WeightRecordUiState(
                    status = WeightRecordStatus.LOADED,
                    today = LocalDate.of(2026, 10, 22),
                    value = BigDecimal("61.4"),
                ),
            actions = WeightRecordActions(),
        )
    }
}
