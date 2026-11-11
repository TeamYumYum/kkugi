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
 * 뱃지 선반이 그리는 불변 상태.
 *
 * @property badges 서버가 준 뱃지 칸. 아직 읽지 못했거나 읽기에 실패하면 빈 목록이고, 선반은 제목 줄만 그린다
 */
data class BadgeShelfUiState(
    val badges: List<BadgeItem> = emptyList(),
)

/**
 * 마이 화면의 뱃지 선반(S15P31E101-624 D6). 뱃지 모음과 같은 성장 조회를 쓴다.
 * 선반은 곁들이는 미리보기라 실패를 알리지 않는다. 실패하면 마지막으로 읽은 값을 두고, 처음이면 비워 둔다.
 * 의존성은 Repository 인터페이스만 생성자로 받는다(규칙 viewmodel-repository-only).
 */
@HiltViewModel
class BadgeShelfViewModel
    @Inject
    constructor(
        private val repository: GrowthRepository,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(BadgeShelfUiState())
        val uiState = _uiState.asStateFlow()
        private var loadJob: Job? = null

        /** 화면이 다시 보일 때마다 부른다. 그사이 받은 뱃지를 보이려는 것이다. 읽는 중이면 다시 부르지 않는다 */
        fun onRefresh() {
            if (loadJob?.isActive == true) return
            loadJob =
                viewModelScope.launch {
                    try {
                        val badges = repository.loadSummary().toBadges()
                        _uiState.update { it.copy(badges = badges) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // 미리보기라 안내하지 않는다. 보이던 값을 둔다
                    }
                }
        }
    }
