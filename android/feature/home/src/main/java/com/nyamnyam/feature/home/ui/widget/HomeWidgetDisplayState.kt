package com.nyamnyam.feature.home.ui.widget

import com.nyamnyam.feature.home.data.HomeWidgetCache
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 살아 있는 Glance 세션에도 새 표시 상태를 전달한다.
 *
 * [clear]는 진행 중인 [refresh]를 기다리지 않는다(S15P31E101-465). 새로고침의 서버 호출 안에서 401 재발급 실패가 만료 로그아웃을 부르고,
 * 그 로그아웃이 정리기로 [clear]를 불러 끝나기를 기다리기 때문이다. [clear]가 새로고침의 잠금을 기다리면 둘 다 멈춘다.
 * 대신 정리할 때마다 세션 번호를 올리고, 새로고침은 시작할 때의 번호가 그대로일 때만 받은 결과를 보인다.
 */
@Singleton
class HomeWidgetDisplayState
    @Inject
    constructor(
        private val loader: HomeWidgetStateLoader,
        private val cache: HomeWidgetCache,
    ) {
        /** 새로고침끼리만 순서를 맞춘다. [clear]와 [resumeAfterSignIn]은 이 잠금을 쓰지 않는다 */
        private val refreshMutex = Mutex()

        /** [cleared], [session], 상태 발행을 함께 바꾸는 짧은 잠금. 안에서 기다리지 않는다 */
        private val lock = Any()
        private val mutableState = MutableStateFlow<HomeWidgetState?>(null)
        val state: StateFlow<HomeWidgetState?> = mutableState
        private var cleared = false

        /** [clear]마다 오른다. 새로고침 도중 바뀌었으면 그 결과는 이전 세션의 것이다 */
        private var session = 0L

        suspend fun refresh(): HomeWidgetState =
            refreshMutex.withLock {
                val started = synchronized(lock) { if (cleared) null else session } ?: return@withLock HomeWidgetState.SignedOut
                val loaded = loader.load()
                val published =
                    synchronized(lock) {
                        val current = !cleared && session == started
                        if (current) mutableState.value = loaded
                        current
                    }
                if (published) {
                    loaded
                } else {
                    // 로더가 정리 뒤에 이전 회원의 값을 저장했을 수 있다
                    cache.clear()
                    HomeWidgetState.SignedOut
                }
            }

        /** 정리기가 토큰을 지우기 전에 불리므로, 다음 로그인 전까지 이전 세션을 읽지 않는다. 진행 중인 새로고침을 기다리지 않는다 */
        suspend fun clear() {
            synchronized(lock) {
                cleared = true
                session++
                mutableState.value = HomeWidgetState.SignedOut
            }
            cache.clear()
        }

        suspend fun resumeAfterSignIn() {
            synchronized(lock) { cleared = false }
        }
    }
