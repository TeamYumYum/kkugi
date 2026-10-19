package com.nyamnyam.feature.growth.ui.growthhome

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.feature.growth.data.GrowthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 화면 상태를 [StateFlow]로 노출한다(ADR-04 ui 계층).
 * 의존성은 Repository 인터페이스만 생성자로 받는다(규칙 viewmodel-repository-only). Retrofit·Room DAO·DataSource를
 * 직접 import하지 않는다. 여러 ViewModel이 같은 로직을 쓸 때만 domain/의 UseCase를 받는다.
 * 안드로이드 UI 타입은 참조하지 않는다(규칙 viewmodel-no-android-context).
 *
 * 만들어질 때 한 번 불러오고, [onRefresh]로 다시 불러온다. 다시 불러오다 실패하면 이전 값은 그대로 두고 [GrowthHomeUiState.hasError]만 켠다.
 */
@HiltViewModel
class GrowthHomeViewModel
    @Inject
    constructor(
        private val repository: GrowthRepository,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(GrowthHomeUiState(isLoading = true))
        val uiState: StateFlow<GrowthHomeUiState> = _uiState.asStateFlow()

        private var loadJob: Job? = null

        init {
            load()
        }

        fun onRefresh() {
            load()
        }

        private fun load() {
            loadJob?.cancel()
            loadJob =
                viewModelScope.launch {
                    _uiState.update { it.copy(isLoading = true, hasError = false) }
                    try {
                        val content = repository.loadSummary().toContent()
                        _uiState.update { it.copy(isLoading = false, content = content) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        _uiState.update { it.copy(isLoading = false, hasError = true) }
                    }
                }
        }
    }
