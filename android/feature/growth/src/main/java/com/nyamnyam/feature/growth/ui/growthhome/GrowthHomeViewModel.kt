package com.nyamnyam.feature.growth.ui.growthhome

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.feature.growth.data.GrowthRepository
import com.nyamnyam.feature.growth.data.model.EntranceMemory
import com.nyamnyam.feature.growth.ui.badges.BadgeItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.temporal.TemporalAdjusters
import javax.inject.Inject

/**
 * 화면 상태를 [StateFlow]로 노출한다(ADR-04 ui 계층).
 * 의존성은 Repository 인터페이스만 생성자로 받는다(규칙 viewmodel-repository-only). Retrofit·Room DAO·DataSource를
 * 직접 import하지 않는다. 여러 ViewModel이 같은 로직을 쓸 때만 domain/의 UseCase를 받는다.
 * 안드로이드 UI 타입은 참조하지 않는다(규칙 viewmodel-no-android-context).
 *
 * 만들어질 때 한 번 불러오고, [onRefresh]로 다시 불러온다. 다시 불러오다 실패하면 이전 값은 그대로 두고 [GrowthHomeUiState.hasError]만 켠다.
 *
 * 처음 불러오기에 성공하면 들어올 때의 연출(걷기, 주간 운동 축하 컷신, 새 소식)을 한 번만 정하고, 정하자마자 본 날과 축하한 주와
 * 이번에 보여 준 식단과 운동 값을 기억한다. 다시 불러와도 연출을 다시 정하지 않는다
 * (플랜 S15P31E101-253 설계 결정 17·20, 플랜 S15P31E101-260 설계 결정 6).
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
        private var entranceDecided = false

        /** 배지 알림을 눌러 들어왔으면 true다. 이때는 주간 운동 축하를 미룬다 */
        private var fromBadgeNotice = false

        /** 이번 실행에서 본 것으로 적은 배지 종류. 시트를 닫을 때 다음 배지를 고르는 데 쓴다. 아직 정하지 않았으면 null이다 */
        private var shownBadgeCodes: Set<String>? = null

        init {
            load()
        }

        fun onRefresh() {
            load()
        }

        /**
         * 배지 알림을 눌러 성장 탭에 들어왔을 때, 들어올 때의 연출을 정하기 전에 부른다.
         * 알림이 가리키는 배지보다 다른 축하가 먼저 뜨지 않게, 주간 운동 축하를 이번 입장에서는 미룬다(S15P31E101-704).
         */
        fun onEnteredFromBadgeNotice() {
            fromBadgeNotice = true
        }

        /** 꾸기가 오늘 블럭에 도착했거나, 걷는 도중 화면을 떠났을 때 부른다. */
        fun onWalkFinished() {
            _uiState.update { it.copy(walkFrom = null) }
        }

        /** 축하 컷신을 닫았거나, 띄운 채 화면을 떠났을 때 부른다. */
        fun onCelebrationDismissed() {
            _uiState.update { it.copy(celebrating = false) }
        }

        /**
         * 새 소식을 열었을 때 부른다. 한 번 열면 사라진다(플랜 S15P31E101-260 설계 결정 6).
         * 본 값은 소식을 띄울 때 이미 기억했으므로 여기서는 화면에서 치우기만 한다.
         */
        fun onNewsDismissed() {
            _uiState.update { it.copy(news = null) }
        }

        /**
         * 배지 획득 시트를 닫았을 때 부른다. 아직 띄우지 않은 배지가 남아 있으면 바로 다음 것을 띄운다(설계 결정 4).
         * 이번에 띄운 배지는 띄울 때 이미 기억했으므로 여기서 다시 적지 않는다.
         */
        fun onEarnedBadgeDismissed() {
            viewModelScope.launch {
                val shown = shownBadgeCodes
                val badges = _uiState.value.content?.badges
                if (shown == null || badges == null) {
                    _uiState.update { it.copy(earnedBadge = null) }
                    return@launch
                }
                announceBadge(badges, shown)
            }
        }

        /** 모음으로 이동할 때는 다음 배지를 띄우거나 본 것으로 적지 않는다. */
        fun onBadgeCollectionOpened() {
            _uiState.update { it.copy(earnedBadge = null) }
        }

        private fun load() {
            loadJob?.cancel()
            loadJob =
                viewModelScope.launch {
                    _uiState.update { it.copy(isLoading = true, hasError = false) }
                    try {
                        val content = repository.loadSummary().toContent()
                        _uiState.update { it.copy(isLoading = false, content = content) }
                        if (!entranceDecided) decideEntrance(content)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        _uiState.update { it.copy(isLoading = false, hasError = true) }
                    }
                }
        }

        /** 기억해 둔 값을 읽지 못하면 처음 보는 것으로 보고 걷지 않는다. 기억하지 못해도 화면은 그대로 보여 준다. */
        private suspend fun decideEntrance(content: GrowthHomeContent) {
            entranceDecided = true
            val stored =
                try {
                    repository.entranceMemory()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
            val memory = stored ?: EntranceMemory(lastSeenOn = null, celebratedWeek = null)
            // 읽지 못했으면 배지를 띄우지도, 본 것으로 적지도 않는다. 읽지 못한 것을 "처음 실행"으로 보면
            // 아직 안 보여 준 배지를 본 것으로 적어 버린다(설계 결정 3·6)
            if (stored != null) announceBadge(content.badges, stored.shownBadgeCodes)
            val entrance = entranceOf(content, memory)
            // 배지 알림을 눌러 들어온 입장에서는 주간 운동 축하를 미룬다. 알림이 가리키는 배지를 이미 본 경우에도
            // 다른 축하가 먼저 뜨지 않게 하려는 것이다. 축하를 봤다고 적지 않으므로 다음 입장에서 한 번 뜬다(S15P31E101-704)
            val celebrate = entrance.celebrate && !fromBadgeNotice
            _uiState.update { it.copy(walkFrom = entrance.walkFrom, celebrating = celebrate, news = entrance.news) }
            val today = content.path.last().date
            val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            try {
                repository.rememberEntrance(
                    seenOn = today,
                    celebratedWeek = monday.takeIf { celebrate },
                    dietDays = content.dietStreakDays,
                    dietLongestDays = content.dietLongestDays,
                    workoutWeeks = content.workoutStreakWeeks,
                    workoutLongestWeeks = content.workoutLongestWeeks,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 다음에 들어올 때 같은 연출이 한 번 더 나올 뿐이라 화면에는 알리지 않는다
            }
        }

        /**
         * 아직 띄우지 않은 배지를 하나 띄우고 그 하나만 기억한다. 띄우는 순간 적으므로 도중에 탭을 떠나도
         * 다시 띄우지 않고, 아직 안 띄운 나머지는 그대로 남는다(설계 결정 5).
         */
        private suspend fun announceBadge(
            badges: List<BadgeItem>,
            shown: Set<String>?,
        ) {
            val announcement = announceOf(badges, shown)
            shownBadgeCodes = shown.orEmpty() + announcement.toRemember
            _uiState.update { it.copy(earnedBadge = announcement.badge) }
            if (shown != null && announcement.toRemember.isEmpty()) return
            try {
                repository.rememberShownBadges(announcement.toRemember)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 같은 배지를 다음에 한 번 더 띄울 뿐이라 화면에는 알리지 않는다
            }
        }
    }
