package com.nyamnyam.feature.workout.ui.recorddetail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.feature.workout.data.WorkoutRecordRepository
import com.nyamnyam.feature.workout.data.model.WorkoutRecordDetail
import com.nyamnyam.feature.workout.data.withoutAssistance
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 운동 기록 상세(REQ-WORKOUT-28, 플랜 S15P31E101-117 결정 7-10). 조회만 한다.
 * 종목별 변화와 현재 PR은 종목 이름 줄에서 운동별 기록 화면(W54·W56)으로 가서 본다(화면 설계 2 W9′-1)
 */
@HiltViewModel
class WorkoutRecordDetailViewModel
    @Inject
    constructor(
        private val repository: WorkoutRecordRepository,
        savedStateHandle: SavedStateHandle,
    ) : ViewModel() {
        private val clientId: String = checkNotNull(savedStateHandle[WorkoutRecordDetailNavigation.ARG_CLIENT_ID])
        private val serverId: Long? =
            savedStateHandle
                .get<Long>(WorkoutRecordDetailNavigation.ARG_SERVER_ID)
                ?.takeIf { it != WorkoutRecordDetailNavigation.NO_SERVER_ID }
        private val _uiState = MutableStateFlow(WorkoutRecordDetailUiState())
        val uiState: StateFlow<WorkoutRecordDetailUiState> = _uiState.asStateFlow()

        init {
            load()
        }

        fun onRetry() {
            _uiState.update { it.copy(isLoading = true, failure = null) }
            load()
        }

        private fun load() {
            viewModelScope.launch {
                val result =
                    try {
                        repository.getRecord(clientId, serverId)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        WorkoutRecordDetail.Failed
                    }
                _uiState.update {
                    when (result) {
                        is WorkoutRecordDetail.Found ->
                            it.copy(
                                isLoading = false,
                                session = result.session,
                                totalVolumeKg = result.totalVolumeKg,
                                // 보조 무게 종목의 새 PR은 더 쉬운 세트라 "새 기록"으로 보이지 않는다(D26)
                                newRecordExerciseIds = result.newRecordExerciseIds.withoutAssistance(result.session.performedExercises),
                            )
                        WorkoutRecordDetail.NotFound -> it.copy(isLoading = false, failure = RecordDetailFailure.NOT_FOUND)
                        WorkoutRecordDetail.Offline -> it.copy(isLoading = false, failure = RecordDetailFailure.OFFLINE)
                        WorkoutRecordDetail.Failed -> it.copy(isLoading = false, failure = RecordDetailFailure.FAILED)
                    }
                }
            }
        }
    }
