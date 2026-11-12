package com.nyamnyam.feature.workout.ui.exercisesearch

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.workout.data.ExerciseCatalogRepository
import com.nyamnyam.feature.workout.data.model.BodyPart
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ExerciseSearchViewModel
    @Inject
    constructor(
        private val catalogRepository: ExerciseCatalogRepository,
        private val savedStateHandle: SavedStateHandle = SavedStateHandle(),
    ) : ViewModel() {
        private val _uiState =
            MutableStateFlow(
                ExerciseSearchUiState(
                    bodyPart =
                        savedStateHandle
                            .get<String>(ExerciseSearchNavigation.ARG_BODY_PART)
                            ?.let { name -> BodyPart.entries.find { it.name == name } },
                    bodyPartLocked = savedStateHandle.get<Boolean>(ExerciseSearchNavigation.ARG_LOCK_BODY_PART) == true,
                    multiSelect = savedStateHandle.get<Boolean>(ExerciseSearchNavigation.ARG_MULTI_SELECT) == true,
                    selectedIds = savedStateHandle.get<LongArray>(KEY_SELECTED)?.toList().orEmpty(),
                    currentExerciseId =
                        savedStateHandle
                            .get<Long>(ExerciseSearchNavigation.ARG_CURRENT_EXERCISE_ID)
                            ?.takeIf { it != ExerciseSearchNavigation.NO_EXERCISE_ID },
                    currentExerciseName = savedStateHandle.get<String>(ExerciseSearchNavigation.ARG_CURRENT_EXERCISE_NAME),
                    routineName = savedStateHandle.get<String>(ExerciseSearchNavigation.ARG_ROUTINE_NAME),
                    swapSelectedId = savedStateHandle.get<Long>(KEY_SWAP_SELECTED),
                ),
            )
        val uiState = _uiState.asStateFlow()
        private var searchJob: Job? = null
        private var searchVersion = 0
        private var initialized = false

        init {
            viewModelScope.launch {
                try {
                    val hasCatalog = catalogRepository.hasCatalog()
                    _uiState.update { it.copy(hasCatalog = hasCatalog) }
                    initialized = true
                    if (hasCatalog) search() else onRefresh()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    initialized = true
                    _uiState.update { it.copy(isLoading = false, notice = CatalogNotice.REFRESH_FAILED) }
                }
            }
        }

        fun onKeywordChanged(keyword: String) {
            _uiState.update { it.copy(keyword = keyword) }
            search()
        }

        fun onBodyPartSelected(bodyPart: BodyPart?) {
            if (_uiState.value.bodyPartLocked) return
            _uiState.update { it.copy(bodyPart = bodyPart) }
            search()
        }

        fun onRefresh() {
            if (!initialized || _uiState.value.isRefreshing) return
            _uiState.update { it.copy(isRefreshing = true, isLoading = it.isLoading || !it.hasCatalog) }
            viewModelScope.launch {
                try {
                    catalogRepository.refreshCatalog()
                    val hasCatalog = catalogRepository.hasCatalog()
                    _uiState.update {
                        it.copy(hasCatalog = hasCatalog, notice = if (hasCatalog) null else CatalogNotice.FIRST_CONNECTION)
                    }
                    search()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _uiState.update {
                        it.copy(
                            isLoading = it.hasCatalog && it.isLoading,
                            notice =
                                when {
                                    !it.hasCatalog -> CatalogNotice.FIRST_CONNECTION
                                    e is ApiException && e.code == ApiException.NETWORK -> CatalogNotice.CONNECTION
                                    else -> CatalogNotice.REFRESH_FAILED
                                },
                        )
                    }
                } finally {
                    _uiState.update { it.copy(isRefreshing = false) }
                }
            }
        }

        fun onExerciseSelected(id: Long) {
            _uiState.update {
                if (it.pendingSelectedExerciseId == null && !it.isLoading && it.exercises.any { exercise -> exercise.id == id }) {
                    it.copy(pendingSelectedExerciseId = id)
                } else {
                    it
                }
            }
        }

        /** 바꾸기 모드(W45)에서 줄을 고른다. 지금 종목과 목록에 없는 종목은 고를 수 없다 */
        fun onSwapPicked(id: Long) {
            _uiState.update {
                if (it.swapMode &&
                    id != it.currentExerciseId &&
                    it.pendingSelectedExerciseId == null &&
                    it.exercises.any { exercise -> exercise.id == id }
                ) {
                    it.copy(swapSelectedId = id)
                } else {
                    it
                }
            }
            savedStateHandle[KEY_SWAP_SELECTED] = _uiState.value.swapSelectedId
        }

        /** "{이름}으로 바꾸기". 고른 종목을 단일 선택 결과로 돌려준다 */
        fun onSwapConfirmed() {
            _uiState.update {
                val id = it.swapSelectedId
                if (it.swapMode && id != null && it.pendingSelectedExerciseId == null) it.copy(pendingSelectedExerciseId = id) else it
            }
        }

        fun onSelectionConsumed() {
            _uiState.update { it.copy(pendingSelectedExerciseId = null) }
        }

        /**
         * 복수 선택에서 줄을 누름. 고르지 않은 운동은 지금 목록에 있을 때만 더하고, 고른 운동은 언제든 뺀다.
         * 고른 순서를 SavedStateHandle에 둬 회전과 프로세스 종료 뒤에도 남긴다(S15P31E101-645 결정 9)
         */
        fun onExerciseToggled(id: Long) {
            _uiState.update {
                when {
                    !it.multiSelect || it.pendingSelectedExerciseIds != null -> it
                    id in it.selectedIds -> it.copy(selectedIds = it.selectedIds - id)
                    it.exercises.any { exercise -> exercise.id == id } -> it.copy(selectedIds = it.selectedIds + id)
                    else -> it
                }
            }
            savedStateHandle[KEY_SELECTED] = _uiState.value.selectedIds.toLongArray()
        }

        /** "N개 추가". 고른 것이 없으면 아무것도 돌려주지 않는다 */
        fun onAddSelected() {
            _uiState.update {
                if (it.multiSelect && it.selectedIds.isNotEmpty() && it.pendingSelectedExerciseIds == null) {
                    it.copy(pendingSelectedExerciseIds = it.selectedIds)
                } else {
                    it
                }
            }
        }

        fun onSelectedExercisesConsumed() {
            _uiState.update { it.copy(pendingSelectedExerciseIds = null) }
        }

        private fun search() {
            if (!initialized || !_uiState.value.hasCatalog) return
            val version = ++searchVersion
            searchJob?.cancel()
            val request = _uiState.value
            _uiState.update { it.copy(isLoading = true) }
            searchJob =
                viewModelScope.launch {
                    try {
                        val exercises = catalogRepository.searchExercises(request.keyword, request.bodyPart)
                        if (version == searchVersion) _uiState.update { it.copy(exercises = exercises, isLoading = false) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        if (version == searchVersion) {
                            _uiState.update { it.copy(isLoading = false, notice = CatalogNotice.REFRESH_FAILED) }
                        }
                    }
                }
        }

        private companion object {
            const val KEY_SELECTED = "selectedExerciseIds"
            const val KEY_SWAP_SELECTED = "swapSelectedExerciseId"
        }
    }
