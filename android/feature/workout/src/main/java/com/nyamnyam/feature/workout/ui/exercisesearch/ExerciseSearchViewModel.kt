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
        savedStateHandle: SavedStateHandle = SavedStateHandle(),
    ) : ViewModel() {
        private val _uiState =
            MutableStateFlow(
                ExerciseSearchUiState(
                    bodyPart =
                        savedStateHandle
                            .get<String>(ExerciseSearchNavigation.ARG_BODY_PART)
                            ?.let { name -> BodyPart.entries.find { it.name == name } },
                    bodyPartLocked = savedStateHandle.get<Boolean>(ExerciseSearchNavigation.ARG_LOCK_BODY_PART) == true,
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

        fun onSelectionConsumed() {
            _uiState.update { it.copy(pendingSelectedExerciseId = null) }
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
    }
