package com.nyamnyam.feature.member.ui.start

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.feature.member.data.MemberRepository
import com.nyamnyam.feature.member.data.model.StartDestination
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 앱을 켰을 때 첫 화면을 고른다(REQ-MEMBER-07, 모델 문서 4장 "시작 화면 분기"). 토큰이 없으면 로그인, 온보딩 전이면 온보딩, 마쳤으면 홈이다.
 * 고르기 전에는 [destination]이 null이다.
 */
@HiltViewModel
class StartViewModel
    @Inject
    constructor(
        private val repository: MemberRepository,
    ) : ViewModel() {
        private val _destination = MutableStateFlow<StartDestination?>(null)
        val destination: StateFlow<StartDestination?> = _destination.asStateFlow()

        init {
            viewModelScope.launch { _destination.value = repository.startDestination() }
        }
    }
