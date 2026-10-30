package com.nyamnyam.feature.meal.ui.mealdetail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.meal.data.MealDetailRepository
import com.nyamnyam.feature.meal.data.model.MealDetail
import com.nyamnyam.feature.meal.data.model.MealPhoto
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId

/**
 * 식사 상세 상태를 [StateFlow]로 노출한다(ADR-04 ui 계층). 의존성은 Repository 인터페이스만 받는다(규칙 viewmodel-repository-only).
 *
 * 만들어질 때 상세를 한 번 불러오고, 화면이 다시 보일 때([onResumed]) 다시 불러온다. 수정 화면에서 돌아오면 바뀐 값이 보인다(D6).
 * 사진은 상세를 받은 뒤 상세의 주소(presigned URL)로 따로 받는다. 같은 사진을 이미 받았으면 다시 받지 않는다(D4).
 * 주소가 만료됐으면 상세를 한 번만 다시 읽어 새 주소로 한 번만 다시 받는다. 주소가 없는 옛 사진은 받지 않는다(S15P31E101-388 D3·D4).
 * 식사와 사진은 메모리에만 둔다(ADR-0023).
 * 보려는 식사 ID는 :app이 넘긴 경로 인자이고, [Factory]로 받는다.
 *
 * @param clock 현재 시각. 오늘은 기기 시계를 한국 시간 날짜로 바꿔 정한다(REQ-NF-06). 테스트가 고정한다
 */
@HiltViewModel(assistedFactory = MealDetailViewModel.Factory::class)
class MealDetailViewModel internal constructor(
    private val mealId: Long,
    private val repository: MealDetailRepository,
    private val clock: Clock,
) : ViewModel() {
    @AssistedInject
    constructor(
        @Assisted mealId: Long,
        repository: MealDetailRepository,
    ) : this(mealId, repository, Clock.systemUTC())

    @AssistedFactory
    interface Factory {
        fun create(mealId: Long): MealDetailViewModel
    }

    private val _uiState = MutableStateFlow(MealDetailUiState(today = today()))
    val uiState: StateFlow<MealDetailUiState> = _uiState.asStateFlow()

    private val _events = Channel<MealDetailEvent>(Channel.BUFFERED)

    /** 화면이 한 번만 처리할 일(스낵바). 화면이 없을 때 생긴 일은 다음 수집 때 받는다 */
    val events: Flow<MealDetailEvent> = _events.receiveAsFlow()

    private var loadJob: Job? = null
    private var photoJob: Job? = null

    /** 지금 받는 중인 사진 인식 ID */
    private var loadingPhotoId: Long? = null

    /** 만들어진 직후의 첫 RESUME은 [init]의 첫 불러오기와 겹치므로 건너뛴다 */
    private var resumedOnce = false

    init {
        load()
    }

    /** 화면이 다시 보인다(RESUMED). 자정이 지났을 수 있어 오늘을 다시 정하고 상세를 다시 불러온다 */
    fun onResumed() {
        if (!resumedOnce) {
            resumedOnce = true
            return
        }
        _uiState.update { it.copy(today = today()) }
        load()
    }

    /** 처음 불러오기 실패의 "다시 시도"와 스낵바의 "다시 시도" */
    fun onRetry() {
        load()
    }

    /** 사진만 받지 못했을 때의 "다시 시도" */
    fun onRetryPhoto() {
        _uiState.value.detail
            ?.photo
            ?.takeIf { it.photoUrl != null }
            ?.let { loadPhoto(it) }
    }

    /**
     * 상세를 불러온다. 보이는 상세가 있으면 그대로 둔 채 뒤에서 불러온다(D5).
     * 실패하면 보이는 값이 없을 때만 실패 상태로 바꾸고, 값이 있으면 두고 [MealDetailEvent.RefreshFailed]를 보낸다.
     * 서버가 없는 식사라고 답하면 값이 있었더라도 없어진 기록으로 바꾼다.
     */
    private fun load() {
        if (_uiState.value.gone) return
        loadJob?.cancel()
        _uiState.update { state ->
            if (state.detail != null) state.copy(isLoading = true) else state.copy(isLoading = true, failure = null)
        }
        loadJob =
            viewModelScope.launch {
                when (val result = fetch()) {
                    is Fetch.Loaded -> {
                        _uiState.update { it.copy(detail = result.detail, isLoading = false, failure = null, offline = false) }
                        syncPhoto(result.detail)
                    }
                    Fetch.Gone -> {
                        photoJob?.cancel()
                        _uiState.update {
                            it.copy(
                                detail = null,
                                isLoading = false,
                                failure = null,
                                gone = true,
                                offline = false,
                                photo = MealPhotoState.None,
                            )
                        }
                    }
                    is Fetch.Failed -> {
                        val offline = result.reason == MealDetailFailure.NETWORK
                        if (_uiState.value.detail == null) {
                            _uiState.update { it.copy(isLoading = false, failure = result.reason, offline = offline) }
                        } else {
                            _uiState.update { it.copy(isLoading = false, offline = offline) }
                            _events.trySend(MealDetailEvent.RefreshFailed(result.reason))
                        }
                    }
                }
            }
    }

    /**
     * 상세의 사진이 지금 보이는 사진과 다르거나 아직 받지 못했으면 받는다. 사진이 없어졌으면 지우고,
     * 주소가 없는 옛 사진이면 받지 않고 준비 중으로 둔다(D4)
     */
    private fun syncPhoto(detail: MealDetail) {
        val photo = detail.photo
        if (photo == null || photo.photoUrl == null) {
            photoJob?.cancel()
            _uiState.update { it.copy(photo = if (photo == null) MealPhotoState.None else MealPhotoState.Preparing) }
            return
        }
        val current = _uiState.value.photo
        val sameLoaded = current is MealPhotoState.Loaded && current.recognitionId == photo.recognitionId
        val sameLoading = current == MealPhotoState.Loading && loadingPhotoId == photo.recognitionId && photoJob?.isActive == true
        if (sameLoaded || sameLoading) return
        loadPhoto(photo)
    }

    private fun loadPhoto(photo: MealPhoto) {
        val recognitionId = photo.recognitionId
        val photoUrl = photo.photoUrl ?: return
        photoJob?.cancel()
        loadingPhotoId = recognitionId
        _uiState.update { it.copy(photo = MealPhotoState.Loading) }
        photoJob =
            viewModelScope.launch {
                val next =
                    try {
                        MealPhotoState.Loaded(recognitionId, downloadPhoto(recognitionId, photoUrl))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        MealPhotoState.Failed
                    }
                // 그사이 상세의 사진이 바뀌었으면 늦게 온 이전 사진을 버린다
                if (_uiState.value.detail
                        ?.photo
                        ?.recognitionId == recognitionId
                ) {
                    _uiState.update { it.copy(photo = next) }
                }
            }
    }

    /**
     * [photoUrl]에서 사진을 받는다. 주소가 만료됐으면(`PHOTO_URL_EXPIRED`) 상세를 한 번 다시 읽어 같은 사진의 새 주소로
     * 한 번만 다시 받는다. 다시 받다 실패하면 그 예외를 그대로 던지고 더 반복하지 않는다(D3).
     * 다시 읽은 상세는 사진 주소를 얻는 데만 쓰고 화면의 상세는 바꾸지 않는다. 상세는 [load]만 바꾼다
     */
    private suspend fun downloadPhoto(
        recognitionId: Long,
        photoUrl: String,
    ): ByteArray =
        try {
            repository.loadPhoto(photoUrl)
        } catch (e: ApiException) {
            if (e.code != ApiException.PHOTO_URL_EXPIRED) throw e
            val freshUrl =
                repository
                    .loadMeal(mealId)
                    .photo
                    ?.takeIf { it.recognitionId == recognitionId }
                    ?.photoUrl ?: throw e
            repository.loadPhoto(freshUrl)
        }

    private suspend fun fetch(): Fetch =
        try {
            Fetch.Loaded(repository.loadMeal(mealId))
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            when (e.code) {
                NOT_FOUND -> Fetch.Gone
                ApiException.NETWORK -> Fetch.Failed(MealDetailFailure.NETWORK)
                else -> Fetch.Failed(MealDetailFailure.OTHER)
            }
        } catch (e: Exception) {
            Fetch.Failed(MealDetailFailure.OTHER)
        }

    private fun today(): LocalDate = clock.instant().atZone(KOREA).toLocalDate()

    /** 상세 불러오기의 결과 */
    private sealed interface Fetch {
        data class Loaded(
            val detail: MealDetail,
        ) : Fetch

        data object Gone : Fetch

        data class Failed(
            val reason: MealDetailFailure,
        ) : Fetch
    }

    private companion object {
        val KOREA: ZoneId = ZoneId.of("Asia/Seoul")

        /** 없는 식사, 지운 식사, 다른 회원의 식사(API 계약 `getMeal`) */
        const val NOT_FOUND = "NOT_FOUND"
    }
}
