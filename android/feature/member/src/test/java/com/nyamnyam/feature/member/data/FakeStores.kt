package com.nyamnyam.feature.member.data

import com.nyamnyam.core.auth.AuthTokenStore
import com.nyamnyam.core.auth.AuthTokens
import com.nyamnyam.core.auth.MemberLocalDataCleaner
import com.nyamnyam.core.auth.MemberSession
import com.nyamnyam.core.auth.MemberSessionStore
import com.nyamnyam.core.push.PushDeviceRegistrar
import kotlinx.coroutines.delay
import kotlin.time.Duration

/**
 * Repository 테스트용 토큰 저장소 대역. 메모리에만 둔다. [unreadable]이면 복호화에 실패한 것처럼 null을 돌려준다.
 * 401 인증기를 단 클라이언트로 테스트하면 OkHttp 스레드에서도 불리므로 [tokens]를 바로 보이게 둔다
 */
class FakeAuthTokenStore(
    @Volatile var tokens: AuthTokens? = null,
    var unreadable: Boolean = false,
    var failSave: Boolean = false,
) : AuthTokenStore {
    override suspend fun read(): AuthTokens? = if (unreadable) null else tokens

    override suspend fun save(tokens: AuthTokens) {
        check(!failSave) { "Keystore 오류" }
        this.tokens = tokens
    }

    override suspend fun clear() {
        tokens = null
    }

    override suspend fun replaceIfRefreshMatches(
        expectedRefreshToken: String,
        tokens: AuthTokens,
    ): Boolean =
        synchronized(this) {
            if (this.tokens?.refreshToken != expectedRefreshToken) return false
            this.tokens = tokens
            true
        }

    override fun accessTokenForRequest(): String? = tokens?.accessToken
}

/** 탈퇴 정리기 대역. 지우라고 받은 회원 ID를 차례로 쌓는다 */
class RecordingCleaner : MemberLocalDataCleaner {
    val cleared = mutableListOf<Long>()

    override suspend fun clear(memberId: Long) {
        cleared += memberId
    }
}

/** Repository 테스트용 세션 저장소 대역. [failUpdate]면 파일 오류처럼 저장에 실패한다 */
class FakeMemberSessionStore(
    var session: MemberSession = MemberSession(),
    var failUpdate: Boolean = false,
) : MemberSessionStore {
    override suspend fun read(): MemberSession = session

    override suspend fun update(transform: (MemberSession) -> MemberSession) {
        check(!failUpdate) { "파일 오류" }
        session = transform(session)
    }
}

/**
 * 카카오 SDK 로그아웃·연결 끊기 대역. 부른 횟수를 세고, [failure]·[unlinkFailure]가 있으면 SDK 오류처럼 던진다.
 * 결과를 알리지 않으므로 응답 없는 SDK와 같다. [onUnlink]는 연결 끊기 중에 할 일(호출 취소 등)이다
 */
class FakeKakaoSignOut(
    var failure: Exception? = null,
    var unlinkFailure: Exception? = null,
    var onUnlink: () -> Unit = {},
) : KakaoSignOut {
    var calls = 0
    var unlinkCalls = 0

    override fun signOut() {
        calls++
        failure?.let { throw it }
    }

    override fun unlink() {
        unlinkCalls++
        onUnlink()
        unlinkFailure?.let { throw it }
    }
}

/**
 * 알림 기기 등록·해제 대역(S15P31E101-363). 부른 순서를 [events]에 쌓는다. [syncFailure]면 등록 요청이, [unregisterFailure]면 해제가
 * 던지고, [unregisterDelay]만큼 해제가 늦는다. [onUnregister]로 해제 시점의 상태를 기록한다
 */
class FakePushDeviceRegistrar(
    var syncFailure: Exception? = null,
    var unregisterFailure: Exception? = null,
    var unregisterDelay: Duration = Duration.ZERO,
    var onUnregister: () -> Unit = {},
) : PushDeviceRegistrar {
    val events = mutableListOf<String>()

    override fun requestSync() {
        events += "sync"
        syncFailure?.let { throw it }
    }

    override suspend fun unregister() {
        events += "unregister"
        onUnregister()
        if (unregisterDelay > Duration.ZERO) delay(unregisterDelay)
        unregisterFailure?.let { throw it }
    }
}
