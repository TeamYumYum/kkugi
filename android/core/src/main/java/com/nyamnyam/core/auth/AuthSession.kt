package com.nyamnyam.core.auth

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicInteger

/** 로그인 상태(S15P31E101-134 설계 결정 6). :app이 이 값으로 보호 화면을 막는다(REQ-NF-02). */
sealed interface AuthState {
    /** 아직 저장된 토큰을 읽지 않았다. 이때는 화면을 옮기지 않는다 */
    data object Unknown : AuthState

    data object SignedIn : AuthState

    data class SignedOut(
        val reason: SignOutReason,
    ) : AuthState
}

/** 로그아웃 상태가 된 이유. 로그인 화면이 안내를 고를 때 쓴다(Q-MEMBER-03). */
enum class SignOutReason {
    /** 처음부터 토큰이 없었거나, 만료 안내를 이미 보였다 */
    NONE,

    /** 회원이 직접 로그아웃했다. 안내하지 않는다 */
    LOGGED_OUT,

    /** 재발급이 거절됐다. 14일 넘게 쓰지 않았거나 다른 곳에서 로그아웃됐다. 로그인 화면이 만료 안내를 한 번 보인다 */
    EXPIRED,
}

/**
 * 로그인 상태를 한곳에서 바꾸고 [state]로 낸다. 일회성 이벤트가 아니라 상태라서, 앱이 백그라운드일 때 생긴 만료도 화면이 다시 보일 때 읽힌다.
 * 로컬 로그아웃(토큰 삭제, 세션 정리)은 모두 [signOut]과 [expire]가 여기서 한다. UI 타입을 쓰지 않으며, 워치(:wear)는 이 바인딩을 쓰지 않는다.
 *
 * 401 재발급 인증기([com.nyamnyam.core.network.TokenAuthenticator])가 OkHttp 스레드에서 부르므로 메서드는 어느 스레드에서 불러도 된다.
 * 로그인한 회원의 ID도 여기서 낸다([CurrentMemberProvider], S15P31E101-250).
 */
class AuthSession(
    private val tokenStore: AuthTokenStore,
    private val sessionStore: MemberSessionStore,
) : CurrentMemberProvider {
    private val _state = MutableStateFlow<AuthState>(AuthState.Unknown)
    val state: StateFlow<AuthState> = _state.asStateFlow()

    /** [signOut]과 [expire]를 하나씩 한다. 만료 판단(토큰 읽기·비교)과 정리 사이에 로그아웃 정리가 끼지 않게 한다 */
    private val signOutLock = Mutex()

    /** 진행 중인 직접 로그아웃([loggingOut]) 수. 0보다 크면 [expire]가 이유를 만료가 아니라 로그아웃으로 둔다 */
    private val logoutsInProgress = AtomicInteger(0)

    /**
     * 처음 한 번 저장된 토큰을 읽어 상태를 정한다. 토큰이 없으면 로그아웃(이유 없음)이다. 저장소를 읽지 못하면 예외가 호출자에게 그대로
     * 가고 상태는 확인 전으로 남는다. 그 사이 로그인·로그아웃으로 상태가 정해졌으면 덮어쓰지 않는다. 앱이 시작 화면 없이 복원돼도
     * (프로세스 재생성) 이 값으로 보호 화면을 막는다.
     * 토큰은 있는데 회원 ID가 없으면(회원 ID를 받기 전에 로그인했거나 저장이 중간에 끊겼다) 로컬에서 로그아웃한다. 다시 로그인해 회원 ID를 받는다
     */
    suspend fun load() {
        if (_state.value != AuthState.Unknown) return
        val tokens = tokenStore.read()
        if (tokens != null && sessionStore.read().memberId == null) {
            signOutLock.withLock { if (_state.value == AuthState.Unknown) clearLocally(SignOutReason.NONE) }
            return
        }
        val loaded = if (tokens == null) AuthState.SignedOut(SignOutReason.NONE) else AuthState.SignedIn
        _state.compareAndSet(AuthState.Unknown, loaded)
    }

    /**
     * 로그인으로 받은 토큰과 회원 ID를 저장하고 로그인 상태로 바꾼다. 이전의 만료 이유는 지워진다. 둘 다 저장해야 로그인 상태가 된다.
     * 저장에 실패하면 예외를 그대로 던진다. 토큰을 저장하기 전에 이전 회원 ID를 먼저 비운다. 토큰만 저장된 채 끝나도 이전 회원 ID가
     * 새 토큰과 짝지어지지 않고, 다음 [load]가 로그아웃시킨다
     */
    suspend fun signIn(
        tokens: AuthTokens,
        memberId: Long,
    ) {
        sessionStore.update { it.copy(memberId = null) }
        tokenStore.save(tokens)
        sessionStore.update { it.copy(memberId = memberId) }
        _state.value = AuthState.SignedIn
    }

    /**
     * 로그인 상태일 때만 세션의 회원 ID를 돌려준다. 정리 중 세션 저장에 실패해 이전 값이 남아도 로그아웃 상태에서는 내보내지 않는다.
     * 아직 로그인 상태를 읽지 않았으면 먼저 [load]한다
     */
    override suspend fun currentMemberId(): Long? {
        if (_state.value == AuthState.Unknown) load()
        if (_state.value != AuthState.SignedIn) return null
        return sessionStore.read().memberId
    }

    /**
     * 이 폰에서 로그아웃한다. 토큰을 지우고 세션의 온보딩 여부·표시 이름·회원 ID를 비운다. 마지막 제공자는 "최근 로그인" 표시를 위해 남긴다.
     * 저장소 오류가 나도 상태는 로그아웃으로 바꾼다. 토큰을 지우지 못했더라도 다음 시작 때 서버가 다시 판정한다
     */
    suspend fun signOut(reason: SignOutReason) {
        signOutLock.withLock { clearLocally(reason) }
    }

    /**
     * 재발급이 거절됐을 때. 저장된 리프레시 토큰이 거절된 값과 같을 때만 만료로 로그아웃한다. 그 사이 회원이 로그아웃했거나
     * 다시 로그인했으면 아무것도 하지 않는다(설계 결정 4). 회원이 직접 로그아웃하는 중([loggingOut])이면 이유를 로그아웃으로 둬
     * 만료 안내가 나오지 않게 한다(설계 결정 9)
     */
    suspend fun expire(rejectedRefreshToken: String) {
        signOutLock.withLock {
            val current = ignoringFailure { tokenStore.read() } ?: return
            if (current.refreshToken != rejectedRefreshToken) return
            clearLocally(if (logoutsInProgress.get() > 0) SignOutReason.LOGGED_OUT else SignOutReason.EXPIRED)
        }
    }

    /**
     * 회원이 직접 로그아웃하는 동안 [block](서버 로그아웃과 그 뒤의 [signOut])을 실행한다. 그 사이 로그아웃 요청의 401로 재발급이 거절돼
     * [expire]가 불려도 상태는 만료가 되지 않는다(설계 결정 9). 진행 표시는 [block]이 실패하거나 취소돼도 풀린다
     */
    suspend fun <T> loggingOut(block: suspend () -> T): T {
        logoutsInProgress.incrementAndGet()
        try {
            return block()
        } finally {
            logoutsInProgress.decrementAndGet()
        }
    }

    /** 만료 안내를 보일 차례이면 참을 돌려주고 이유를 지운다. 안내는 한 번만 나온다 */
    fun consumeExpiredNotice(): Boolean =
        _state.compareAndSet(AuthState.SignedOut(SignOutReason.EXPIRED), AuthState.SignedOut(SignOutReason.NONE))

    /** 저장소 오류가 나도 상태는 로그아웃으로 바꾼다. [signOutLock] 안에서만 부른다 */
    private suspend fun clearLocally(reason: SignOutReason) {
        ignoringFailure { tokenStore.clear() }
        ignoringFailure { sessionStore.update { it.copy(onboarded = false, socialName = null, memberId = null) } }
        _state.value = AuthState.SignedOut(reason)
    }

    private inline fun <T> ignoringFailure(block: () -> T): T? =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
}
