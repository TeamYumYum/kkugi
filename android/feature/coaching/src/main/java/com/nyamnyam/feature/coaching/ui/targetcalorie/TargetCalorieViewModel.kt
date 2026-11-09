package com.nyamnyam.feature.coaching.ui.targetcalorie

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.feature.coaching.data.TargetCalorieRepository
import com.nyamnyam.feature.coaching.data.model.RecalcResult
import com.nyamnyam.feature.coaching.data.model.TargetCalorieLoad
import com.nyamnyam.feature.coaching.data.model.TargetChangeResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 목표 칼로리 화면(S15P31E101-500). 만들어질 때 계획을 읽는다. 직접 수정은 범위를 먼저 확인해 범위 밖이면 보내지 않는다.
 * 의존성은 Repository 인터페이스만 받는다(규칙 viewmodel-repository-only). 입력은 화면 회전에도 남도록 여기에 둔다.
 */
@HiltViewModel
class TargetCalorieViewModel
    @Inject
    constructor(
        private val repository: TargetCalorieRepository,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(TargetCalorieUiState())
        val uiState: StateFlow<TargetCalorieUiState> = _uiState.asStateFlow()

        private val _events = Channel<TargetCalorieEvent>(Channel.BUFFERED)
        val events: Flow<TargetCalorieEvent> = _events.receiveAsFlow()

        init {
            viewModelScope.launch { load(resetInput = true) }
        }

        fun onRetryLoad() {
            viewModelScope.launch { load(resetInput = true) }
        }

        /** 숫자만 남기고 다섯 자리까지 받는다. 고치면 안내를 지운다. */
        fun onInputChange(text: String) {
            _uiState.update { it.copy(input = text.filter(Char::isDigit).take(MAX_DIGITS), inputError = null) }
        }

        fun onSave() {
            val state = _uiState.value
            val range = state.target?.range ?: return
            if (!state.canSave) return
            val value = state.input.toIntOrNull()
            if (value == null) {
                _uiState.update { it.copy(inputError = TargetInputError.EMPTY) }
                return
            }
            if (value !in range) {
                _uiState.update { it.copy(inputError = TargetInputError.OUT_OF_RANGE) }
                return
            }
            // 코루틴을 띄우기 전에 저장 중으로 바꾼다. 두 번 눌러도 두 번째는 canSave에서 막힌다(리뷰 U9)
            _uiState.update { it.copy(isSaving = true, inputError = null) }
            viewModelScope.launch {
                when (val result = repository.changeTarget(value)) {
                    is TargetChangeResult.Saved -> {
                        _uiState.update {
                            it.copy(
                                isSaving = false,
                                target = result.target,
                                input = result.target.targetKcal.toString(),
                                appliesFromTomorrow = true,
                            )
                        }
                        _events.send(TargetCalorieEvent.Saved(result.target.targetKcal))
                    }
                    TargetChangeResult.OutOfRange -> {
                        // 그사이 추천값이 바뀌어 범위가 달라졌을 수 있다. 입력은 두고 범위를 다시 읽는다(리뷰 U7)
                        load(resetInput = false)
                        _uiState.update { it.copy(isSaving = false, inputError = TargetInputError.OUT_OF_RANGE) }
                    }
                    TargetChangeResult.LoginRequired -> _uiState.update { it.copy(isSaving = false, exit = TargetCalorieExit.LOGIN) }
                    TargetChangeResult.OnboardingRequired ->
                        _uiState.update { it.copy(isSaving = false, exit = TargetCalorieExit.ONBOARDING) }
                    TargetChangeResult.Network -> {
                        _uiState.update { it.copy(isSaving = false) }
                        _events.send(TargetCalorieEvent.NetworkFailed)
                    }
                    TargetChangeResult.Failure -> {
                        _uiState.update { it.copy(isSaving = false) }
                        _events.send(TargetCalorieEvent.Failed)
                    }
                }
            }
        }

        /** 재계산 안내에서 "그대로 두기"를 골랐다. 목표는 그대로 두고 안내를 닫는다(S15P31E101-577 D3). */
        fun onDismissRecalc() {
            if (!_uiState.value.canRecalculate) return
            _uiState.update { it.copy(isRecalculating = true) }
            viewModelScope.launch {
                val result = repository.dismissRecalc()
                when (result) {
                    // 닫았는데 다시 읽지 못했으면 안내 카드만 내린다. 목표는 그대로라 숫자는 맞다(리뷰 F1)
                    RecalcResult.Done ->
                        if (!load(resetInput = false)) {
                            _uiState.update { state -> state.copy(target = state.target?.copy(recalcPending = false)) }
                        }
                    // 그사이 계획이 바뀌었다. 바뀐 계획을 다시 읽는다(서버 안내와 같다)
                    RecalcResult.Conflict -> load(resetInput = false)
                    RecalcResult.LoginRequired -> _uiState.update { it.copy(exit = TargetCalorieExit.LOGIN) }
                    RecalcResult.OnboardingRequired -> _uiState.update { it.copy(exit = TargetCalorieExit.ONBOARDING) }
                    else -> Unit
                }
                _uiState.update { it.copy(isRecalculating = false) }
                val event =
                    when (result) {
                        RecalcResult.Done -> TargetCalorieEvent.RecalcDismissed
                        RecalcResult.Conflict -> TargetCalorieEvent.RecalcConflict
                        RecalcResult.Network -> TargetCalorieEvent.NetworkFailed
                        RecalcResult.LoginRequired, RecalcResult.OnboardingRequired -> null
                        RecalcResult.Unavailable, RecalcResult.Failure -> TargetCalorieEvent.Failed
                    }
                event?.let { _events.send(it) }
            }
        }

        fun onRecalculate() {
            if (!_uiState.value.canRecalculate) return
            _uiState.update { it.copy(isRecalculating = true) }
            viewModelScope.launch {
                val result = repository.recalculate()
                // 다시 계산이나 충돌 뒤에는 바뀐 계획을 다시 읽는다. 다시 계산은 오늘부터 적용되므로 내일부터 안내는 지운다
                val reloaded =
                    when (result) {
                        RecalcResult.Done, RecalcResult.Conflict -> load(resetInput = true)
                        RecalcResult.LoginRequired -> {
                            _uiState.update { it.copy(exit = TargetCalorieExit.LOGIN) }
                            true
                        }
                        RecalcResult.OnboardingRequired -> {
                            _uiState.update { it.copy(exit = TargetCalorieExit.ONBOARDING) }
                            true
                        }
                        else -> true
                    }
                _uiState.update {
                    it.copy(
                        isRecalculating = false,
                        appliesFromTomorrow =
                            it.appliesFromTomorrow && result != RecalcResult.Done,
                    )
                }
                val event =
                    when (result) {
                        // 계산은 됐는데 새 계획을 읽지 못했으면 옛 숫자를 새 목표처럼 두지 않는다(리뷰 U5)
                        RecalcResult.Done -> if (reloaded) TargetCalorieEvent.Recalculated else TargetCalorieEvent.RecalculatedReloadFailed
                        RecalcResult.Conflict -> TargetCalorieEvent.RecalcConflict
                        RecalcResult.Unavailable -> TargetCalorieEvent.RecalcUnavailable
                        RecalcResult.Network -> TargetCalorieEvent.NetworkFailed
                        RecalcResult.Failure -> TargetCalorieEvent.RecalcFailed
                        RecalcResult.LoginRequired, RecalcResult.OnboardingRequired -> null
                    }
                event?.let { _events.send(it) }
            }
        }

        /** @return 계획을 읽었으면 true */
        private suspend fun load(resetInput: Boolean): Boolean {
            _uiState.update { if (it.target == null) it.copy(status = TargetCalorieStatus.LOADING) else it }
            when (val result = repository.load()) {
                is TargetCalorieLoad.Loaded ->
                    _uiState.update { state ->
                        state.copy(
                            status = TargetCalorieStatus.LOADED,
                            target = result.target,
                            input = if (resetInput || state.input.isEmpty()) result.target.targetKcal.toString() else state.input,
                            inputError = null,
                        )
                    }
                TargetCalorieLoad.LoginRequired -> _uiState.update { it.copy(exit = TargetCalorieExit.LOGIN) }
                TargetCalorieLoad.OnboardingRequired -> _uiState.update { it.copy(exit = TargetCalorieExit.ONBOARDING) }
                TargetCalorieLoad.Network, TargetCalorieLoad.Failure -> {
                    _uiState.update { if (it.target == null) it.copy(status = TargetCalorieStatus.LOAD_FAILED) else it }
                    return false
                }
            }
            return true
        }

        private companion object {
            const val MAX_DIGITS = 5
        }
    }
