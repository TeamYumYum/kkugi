package com.nyamnyam.feature.workout.ui.recorddetail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.workout.data.PersonalRecordRepository
import com.nyamnyam.feature.workout.data.WorkoutRecordRepository
import com.nyamnyam.feature.workout.data.model.WorkoutRecordDetail
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 운동 기록 상세(REQ-WORKOUT-28, 플랜 S15P31E101-117 결정 7-10). 조회만 한다 */
@HiltViewModel
class WorkoutRecordDetailViewModel
    @Inject
    constructor(
        private val repository: WorkoutRecordRepository,
        savedStateHandle: SavedStateHandle,
        private val personalRecordRepository: PersonalRecordRepository,
    ) : ViewModel() {
        private val clientId: String = checkNotNull(savedStateHandle[WorkoutRecordDetailNavigation.ARG_CLIENT_ID])
        private val serverId: Long? =
            savedStateHandle
                .get<Long>(WorkoutRecordDetailNavigation.ARG_SERVER_ID)
                ?.takeIf { it != WorkoutRecordDetailNavigation.NO_SERVER_ID }
        private val _uiState = MutableStateFlow(WorkoutRecordDetailUiState())
        val uiState: StateFlow<WorkoutRecordDetailUiState> = _uiState.asStateFlow()

        private var personalRecordsJob: Job? = null

        init {
            load()
        }

        fun onRetry() {
            _uiState.update { it.copy(isLoading = true, failure = null) }
            load()
        }

        fun onShowPlan(showPlan: Boolean) {
            _uiState.update { it.copy(showPlan = showPlan && it.canShowPlan) }
        }

        fun onExerciseClick(
            exerciseId: Long,
            exerciseName: String,
        ) {
            personalRecordsJob?.cancel()
            _uiState.update { it.copy(personalRecords = PersonalRecordsSheet(exerciseId, exerciseName)) }
            personalRecordsJob =
                viewModelScope.launch {
                    try {
                        val result = personalRecordRepository.getRecords(exerciseId)
                        _uiState.update {
                            it.copy(
                                personalRecords =
                                    PersonalRecordsSheet(
                                        exerciseId,
                                        result.exerciseName,
                                        isLoading = false,
                                        records =
                                            result.records.sortedBy { record ->
                                                record.reps
                                            },
                                    ),
                            )
                        }
                    } catch (e: ApiException) {
                        _uiState.update {
                            it.copy(
                                personalRecords = PersonalRecordsSheet(exerciseId, exerciseName, isLoading = false, failed = true),
                            )
                        }
                    }
                }
        }

        fun onPersonalRecordsRetry() {
            val sheet = _uiState.value.personalRecords ?: return
            onExerciseClick(sheet.exerciseId, sheet.exerciseName)
        }

        fun onPersonalRecordsDismiss() {
            personalRecordsJob?.cancel()
            _uiState.update { it.copy(personalRecords = null) }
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
                                newRecordExerciseIds = result.newRecordExerciseIds,
                            )
                        WorkoutRecordDetail.NotFound -> it.copy(isLoading = false, failure = RecordDetailFailure.NOT_FOUND)
                        WorkoutRecordDetail.Offline -> it.copy(isLoading = false, failure = RecordDetailFailure.OFFLINE)
                        WorkoutRecordDetail.Failed -> it.copy(isLoading = false, failure = RecordDetailFailure.FAILED)
                    }
                }
            }
        }
    }
