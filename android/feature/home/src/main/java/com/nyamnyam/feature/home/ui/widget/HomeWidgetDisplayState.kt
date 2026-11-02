package com.nyamnyam.feature.home.ui.widget

import com.nyamnyam.feature.home.data.HomeWidgetCache
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/** 살아 있는 Glance 세션에도 새 표시 상태를 전달한다. */
@Singleton
class HomeWidgetDisplayState
    @Inject
    constructor(
        private val loader: HomeWidgetStateLoader,
        private val cache: HomeWidgetCache,
    ) {
        private val mutex = Mutex()
        private val mutableState = MutableStateFlow<HomeWidgetState?>(null)
        val state: StateFlow<HomeWidgetState?> = mutableState
        private var cleared = false

        suspend fun refresh(): HomeWidgetState =
            mutex.withLock {
                if (cleared) return@withLock HomeWidgetState.SignedOut
                loader.load().also { mutableState.value = it }
            }

        /** 정리기가 토큰을 지우기 전에 불리므로, 다음 로그인 전까지 이전 세션을 읽지 않는다. */
        suspend fun clear() {
            mutex.withLock {
                cleared = true
                mutableState.value = HomeWidgetState.SignedOut
                cache.clear()
            }
        }

        suspend fun resumeAfterSignIn() {
            mutex.withLock { cleared = false }
        }
    }
