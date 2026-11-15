package com.nyamnyam.feature.growth.ui.badges

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.feature.growth.data.GrowthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 기존 성장 조회를 그대로 쓴다. 배지는 서버에 따로 저장하지 않고 최고 기록으로 정한다(플랜 S15P31E101-260 설계 결정 7).
 * 다시 불러오다 실패하면 마지막으로 성공한 결과를 화면에 유지한다. 스트릭 상세와 같은 방식이다.
 * 의존성은 Repository 인터페이스만 생성자로 받는다(규칙 viewmodel-repository-only).
 */
@HiltViewModel
class BadgeCollectionViewModel
    @Inject
    constructor(
        private val repository: GrowthRepository,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(BadgeCollectionUiState())
        val uiState = _uiState.asStateFlow()
        private var loadJob: Job? = null

        init {
            onRefresh()
        }

        fun onRefresh() {
            loadJob?.cancel()
            loadJob =
                viewModelScope.launch {
                    _uiState.update { it.copy(isLoading = true, hasError = false) }
                    try {
                        val badges = repository.loadSummary().toBadges()
                        _uiState.update { it.copy(isLoading = false, badges = badges) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        _uiState.update { it.copy(isLoading = false, hasError = true) }
                    }
                }
        }
    }
