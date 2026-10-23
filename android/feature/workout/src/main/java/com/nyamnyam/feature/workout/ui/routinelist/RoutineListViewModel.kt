package com.nyamnyam.feature.workout.ui.routinelist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.workout.data.RoutineRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 루틴 목록. 진입과 복귀 때 사본을 읽어 보여 주고 자동 갱신은 하지 않는다. 수동 새로고침만 서버에서 전체를 받아 교체한다(D32).
 * 의존성은 Repository 인터페이스만 받는다(규칙 viewmodel-repository-only).
 */
@HiltViewModel
class RoutineListViewModel
    @Inject
    constructor(
        private val routineRepository: RoutineRepository,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(RoutineListUiState())
        val uiState: StateFlow<RoutineListUiState> = _uiState.asStateFlow()

        init {
            loadCopy()
        }

        /** 편집 화면에서 돌아오면 바뀐 사본을 다시 읽는다 */
        fun onResume() = loadCopy()

        fun onRefresh() {
            if (_uiState.value.isRefreshing) return
            _uiState.update { it.copy(isRefreshing = true, notice = null) }
            viewModelScope.launch {
                try {
                    routineRepository.refreshRoutines()
                    _uiState.update { it.copy(routines = routineRepository.getRoutines()) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val notice =
                        if (e is ApiException &&
                            e.code == ApiException.NETWORK
                        ) {
                            RoutineListNotice.CONNECTION
                        } else {
                            RoutineListNotice.REFRESH_FAILED
                        }
                    _uiState.update { it.copy(notice = notice) }
                } finally {
                    _uiState.update { it.copy(isRefreshing = false) }
                }
            }
        }

        /** 편집 화면이 계약 404(`WORKOUT_ROUTINE_NOT_FOUND`)로 돌아왔다. 사본은 이미 지워졌으므로 다시 읽고 안내한다(D50, 리뷰 E) */
        fun onRoutineGone() {
            _uiState.update { it.copy(notice = RoutineListNotice.GONE) }
            loadCopy()
        }

        fun onNoticeDismissed() = _uiState.update { it.copy(notice = null) }

        private fun loadCopy() {
            viewModelScope.launch {
                try {
                    _uiState.update { it.copy(routines = routineRepository.getRoutines(), isLoading = false) }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    _uiState.update { it.copy(isLoading = false, notice = RoutineListNotice.REFRESH_FAILED) }
                }
            }
        }
    }
