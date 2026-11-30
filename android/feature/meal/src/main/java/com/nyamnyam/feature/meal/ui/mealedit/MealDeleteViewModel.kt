package com.nyamnyam.feature.meal.ui.mealedit

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.feature.meal.data.MealMutationRepository
import com.nyamnyam.feature.meal.data.MealVersionConflictException
import com.nyamnyam.feature.meal.data.model.EditableMeal
import com.nyamnyam.feature.meal.ui.mealentry.MealType
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.Clock
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject

/** 삭제 확인 대화상자의 단계 */
enum class MealDeleteStatus { LOADING, LOAD_FAILED, READY, LOCKED, GONE }

/**
 * [MealDeleteDialog]가 그리는 상태.
 *
 * @property deleted 서버가 삭제를 받아들였다. 이때만 목록으로 돌아간다
 */
data class MealDeleteUiState(
    val status: MealDeleteStatus = MealDeleteStatus.LOADING,
    val mealType: MealType? = null,
    val foodNames: List<String> = emptyList(),
    val totalKcal: BigDecimal? = null,
    val isDeleting: Boolean = false,
    val error: String? = null,
    val deleted: Boolean = false,
)

/**
 * 오늘 식사 삭제(REQ-MEAL-09). 대화상자가 열리면 식사를 읽어 무엇을 지우는지 보여 주고, 확인하면 `DELETE`를 보낸다.
 * 오늘인지는 읽을 때와 보내기 직전에 한국 시간으로 다시 확인한다. 진행 중에 다시 누른 확인은 무시하고, 실패하면 스스로 다시 보내지 않는다.
 *
 * 삭제는 조건부 쓰기다(meal.md 7장). 읽은 식사의 `version`을 `If-Match`로 보내고, 삭제를 누른 의도마다 `Idempotency-Key`를 하나 만든다.
 * 응답을 받지 못해 회원이 다시 누르면 같은 키를 다시 보낸다. 그사이 다른 기기가 식사를 바꿨으면(`MEAL_VERSION_CONFLICT`) 지우지 않고
 * 바뀐 내용을 보여 준 뒤 회원이 다시 정하게 한다.
 *
 * @param newIdempotencyKey 삭제 의도 하나의 `Idempotency-Key`를 만든다. 기본은 무작위 UUID다
 */
@HiltViewModel
class MealDeleteViewModel internal constructor(
    private val repository: MealMutationRepository,
    private val clock: Clock,
    private val newIdempotencyKey: () -> String = { UUID.randomUUID().toString() },
) : ViewModel() {
    @Inject
    constructor(repository: MealMutationRepository) : this(repository, Clock.system(KOREA))

    private val _uiState = MutableStateFlow(MealDeleteUiState())
    val uiState: StateFlow<MealDeleteUiState> = _uiState.asStateFlow()
    private var mealId: Long? = null
    private var mealDate: LocalDate? = null
    private var mealVersion: Long? = null

    /** 응답을 받지 못한 마지막 삭제의 (버전, 키). 같은 버전에서 다시 누르면 이 키를 다시 쓴다 */
    private var pendingDelete: Pair<Long, String>? = null
    private var loadJob: Job? = null

    /** 대화상자가 [id]의 식사로 열릴 때. 닫지 않은 채 같은 식사로 다시 부르면(화면 회전) 이어서 쓴다 */
    fun start(id: Long) {
        if (mealId == id) return
        mealId = id
        _uiState.value = MealDeleteUiState()
        load(id)
    }

    /**
     * 대화상자를 닫을 때. 지우는 중이면 닫지 않고 false다. 닫으면 상태를 비워, 다음에 열 때(식사를 고친 뒤 등) 서버에서 다시 읽는다.
     * 화면 회전은 이것을 부르지 않으므로 진행 중인 상태가 그대로 남는다.
     */
    fun onDismissed(): Boolean {
        if (_uiState.value.isDeleting) return false
        loadJob?.cancel()
        mealId = null
        mealDate = null
        mealVersion = null
        pendingDelete = null
        _uiState.value = MealDeleteUiState()
        return true
    }

    fun onRetryLoad() {
        val id = mealId ?: return
        if (_uiState.value.status == MealDeleteStatus.LOAD_FAILED) load(id)
    }

    fun delete() {
        val id = mealId ?: return
        val version = mealVersion ?: return
        val state = _uiState.value
        if (state.status != MealDeleteStatus.READY || state.isDeleting || state.deleted) return
        if (mealDate != koreaNow(clock).toLocalDate()) {
            _uiState.update { it.copy(status = MealDeleteStatus.LOCKED, error = null) }
            return
        }
        val key = pendingDelete?.takeIf { it.first == version }?.second ?: newIdempotencyKey()
        pendingDelete = version to key
        _uiState.update { it.copy(isDeleting = true, error = null) }
        viewModelScope.launch {
            try {
                repository.delete(id, version, key)
                pendingDelete = null
                _uiState.update { it.copy(isDeleting = false, deleted = true) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val failure = e.toMealMutationFailure()
                if (!failure.keepsIdempotencyKey) pendingDelete = null
                // 지우지 않는다. 바뀐 내용을 보여 주고 회원이 다시 확인하게 한다
                (e as? MealVersionConflictException)?.latest?.let { latest -> show(latest) }
                _uiState.update {
                    when (failure) {
                        MealMutationFailure.LOCKED -> it.copy(isDeleting = false, status = MealDeleteStatus.LOCKED)
                        MealMutationFailure.GONE -> it.copy(isDeleting = false, status = MealDeleteStatus.GONE)
                        else -> it.copy(isDeleting = false, error = failure.message("삭제"))
                    }
                }
            }
        }
    }

    /** 서버에서 읽은 [meal]로 무엇을 지우는지와 보낼 버전을 바꾼다 */
    private fun show(meal: EditableMeal) {
        mealDate = meal.eatenAt.toLocalDate()
        mealVersion = meal.version
        val today = koreaNow(clock).toLocalDate()
        _uiState.update {
            it.copy(
                status = if (mealDate == today) MealDeleteStatus.READY else MealDeleteStatus.LOCKED,
                mealType = MealType.entries.firstOrNull { type -> type.name == meal.mealType },
                foodNames = meal.items.map { item -> item.foodName },
                totalKcal = meal.totalKcal,
            )
        }
    }

    private fun load(id: Long) {
        loadJob?.cancel()
        _uiState.update { it.copy(status = MealDeleteStatus.LOADING, error = null) }
        loadJob =
            viewModelScope.launch {
                try {
                    show(repository.load(id))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val failure = e.toMealMutationFailure()
                    _uiState.update {
                        if (failure == MealMutationFailure.GONE) {
                            it.copy(status = MealDeleteStatus.GONE)
                        } else {
                            val message =
                                if (failure == MealMutationFailure.NETWORK) "인터넷 연결을 확인해 주세요." else "기록을 불러오지 못했어요."
                            it.copy(status = MealDeleteStatus.LOAD_FAILED, error = message)
                        }
                    }
                }
            }
    }
}
