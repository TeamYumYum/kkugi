package com.nyamnyam.feature.coaching.ui.weightrecord

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.feature.coaching.data.WeightRecordRepository
import com.nyamnyam.feature.coaching.data.model.WeightRecord
import com.nyamnyam.feature.coaching.data.model.WeightRecordsLoad
import com.nyamnyam.feature.coaching.data.model.WeightSaveResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import javax.inject.Inject

/**
 * 화면 상태를 [StateFlow]로 노출한다(ADR-04 ui 계층). 의존성은 Repository 인터페이스만 생성자로 받는다(규칙 viewmodel-repository-only).
 * 안드로이드 UI 타입은 참조하지 않는다(규칙 viewmodel-no-android-context).
 *
 * 만들어질 때 최근 기록을 불러오고 조절기의 시작값을 정한다. 조절기 값과 직접 입력은 화면 회전에도 남도록 여기에 둔다.
 * 저장이 되면 서버가 돌려준 기록으로 목록의 오늘 줄을 바꾸거나 더한다. 다시 불러오지 않으므로 불러오기는 처음과 다시 시도 때만 있다.
 */
@HiltViewModel
class WeightRecordViewModel
    @Inject
    constructor(
        private val repository: WeightRecordRepository,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(WeightRecordUiState())
        val uiState: StateFlow<WeightRecordUiState> = _uiState.asStateFlow()

        private val _events = Channel<WeightRecordEvent>(Channel.BUFFERED)
        val events: Flow<WeightRecordEvent> = _events.receiveAsFlow()

        init {
            load()
        }

        fun onRetryLoad() {
            load()
        }

        fun onDecrease() {
            stepValue(up = false)
        }

        fun onIncrease() {
            stepValue(up = true)
        }

        /** 그래프 기간을 골랐다. 기록은 이미 1년 치를 읽었으므로 다시 읽지 않는다 */
        fun onSelectPeriod(period: WeightPeriod) {
            _uiState.update { it.copy(period = period) }
        }

        /** 조절기 가운데 숫자를 눌렀다. 지금 값을 글자로 옮겨 직접 입력을 시작한다. */
        fun onStartEditing() {
            _uiState.update { state ->
                if (state.editing != null || state.isSaving) return
                state.copy(editing = WeightEditing(text = state.value?.let(WeightInput::display).orEmpty()), saveError = null)
            }
        }

        fun onEditingChange(text: String) {
            _uiState.update { state ->
                val editing = state.editing ?: return
                val filtered = WeightInput.filter(text)
                // 걸러 낸 글자가 있으면 왜 안 들어갔는지 알린다(S15P31E101-741)
                state.copy(editing = editing.copy(text = filtered, error = if (filtered != text) WeightInput.limitError(text) else null))
            }
        }

        /**
         * 직접 입력을 확정한다. 규칙을 통과하면 조절기 값이 되고 조절기 모양으로 돌아간다. 통과하지 못하면 입력은 그대로 두고 오류만 보인다.
         *
         * @return 확정됐으면 true
         */
        fun onCommitEditing(): Boolean {
            val editing = _uiState.value.editing ?: return true
            return when (val parsed = WeightInput.parse(editing.text)) {
                is WeightParse.Valid -> {
                    _uiState.update { it.copy(value = parsed.value, editing = null, saveError = null) }
                    true
                }
                is WeightParse.Error -> {
                    _uiState.update { it.copy(editing = editing.copy(error = parsed.error)) }
                    false
                }
            }
        }

        /** "기록"을 눌렀다. 직접 입력 중이면 먼저 확정하고, 통과하지 못하면 저장하지 않는다. */
        fun onSave() {
            if (!onCommitEditing()) return
            val state = _uiState.value
            val value = state.value ?: return
            if (!state.canSave) return
            viewModelScope.launch {
                _uiState.update { it.copy(isSaving = true, saveError = null) }
                when (val result = repository.recordToday(value)) {
                    is WeightSaveResult.Saved -> {
                        _uiState.update {
                            it.copy(
                                isSaving = false,
                                records = it.records.withToday(result.record),
                                value = result.record.weightKg,
                            )
                        }
                        _events.send(WeightRecordEvent.Saved(created = result.created))
                    }
                    WeightSaveResult.OutOfRange -> _uiState.update { it.copy(isSaving = false, saveError = WeightSaveError.OUT_OF_RANGE) }
                    WeightSaveResult.Invalid -> _uiState.update { it.copy(isSaving = false, saveError = WeightSaveError.INVALID) }
                    WeightSaveResult.DateInFuture ->
                        _uiState.update {
                            it.copy(
                                isSaving = false,
                                saveError = WeightSaveError.DATE_IN_FUTURE,
                            )
                        }
                    WeightSaveResult.LoginRequired -> _uiState.update { it.copy(isSaving = false, exit = WeightRecordExit.LOGIN) }
                    WeightSaveResult.OnboardingRequired -> _uiState.update { it.copy(isSaving = false, exit = WeightRecordExit.ONBOARDING) }
                    WeightSaveResult.Network -> {
                        _uiState.update { it.copy(isSaving = false) }
                        _events.send(WeightRecordEvent.SaveNetworkFailed)
                    }
                    WeightSaveResult.Failure -> {
                        _uiState.update { it.copy(isSaving = false) }
                        _events.send(WeightRecordEvent.SaveFailed)
                    }
                }
            }
        }

        private fun stepValue(up: Boolean) {
            _uiState.update { state ->
                val value = state.value ?: return
                if (state.editing != null || state.isSaving) return
                state.copy(value = WeightInput.step(value, up = up), saveError = null)
            }
        }

        private fun load() {
            viewModelScope.launch {
                _uiState.update { it.copy(status = WeightRecordStatus.LOADING) }
                when (val result = repository.load()) {
                    is WeightRecordsLoad.Loaded ->
                        _uiState.update { state ->
                            state.copy(
                                status = WeightRecordStatus.LOADED,
                                today = result.today,
                                records = result.records,
                                // 회원이 이미 만진 값은 두고, 처음 불러올 때만 시작값을 정한다(플랜 D5)
                                value = state.value ?: startValue(result),
                            )
                        }
                    WeightRecordsLoad.LoginRequired -> _uiState.update { it.copy(exit = WeightRecordExit.LOGIN) }
                    WeightRecordsLoad.OnboardingRequired -> _uiState.update { it.copy(exit = WeightRecordExit.ONBOARDING) }
                    WeightRecordsLoad.Network, WeightRecordsLoad.Failure ->
                        _uiState.update { it.copy(status = WeightRecordStatus.LOAD_FAILED) }
                }
            }
        }

        /** 조절기 시작값. 오늘 기록 -> 가장 최근 기록 -> 온보딩 때 넣은 프로필 몸무게 */
        private fun startValue(loaded: WeightRecordsLoad.Loaded): BigDecimal? =
            loaded.records.firstOrNull { it.date == loaded.today }?.weightKg
                ?: loaded.records.firstOrNull()?.weightKg
                ?: loaded.fallbackWeightKg
    }

/** 오늘 줄이 있으면 바꾸고 없으면 맨 앞에 더한다. 목록은 날짜 내림차순이라 오늘이 맨 앞이다. */
private fun List<WeightRecord>.withToday(saved: WeightRecord): List<WeightRecord> =
    if (any { it.date == saved.date }) map { if (it.date == saved.date) saved else it } else listOf(saved) + this
