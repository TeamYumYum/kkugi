package com.nyamnyam.core.push

import com.nyamnyam.core.auth.AuthState
import com.nyamnyam.core.auth.MemberSessionStore
import com.nyamnyam.core.network.apiCallUnit
import com.nyamnyam.core.network.generated.model.MemberDeviceRequest
import com.nyamnyam.core.network.service.MemberService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 이 폰을 서버의 알림 기기로 등록·해제한다(REQ-MEMBER-12, 모델 문서 2.2·4장, 플랜 S15P31E101-363 D2-D5).
 *
 * 등록은 로그인 상태이고 세션의 온보딩 여부가 참일 때만 한다. 기기 API는 온보딩 게이트 안에 있기 때문이다(S15P31E101-361 U1). 토큰은 폰에
 * 저장하지 않고 등록할 때마다 [tokenSource]에서 읽는다. 서버 등록은 같은 요청을 다시 보내도 결과가 같으므로, 앱 재실행·세션 복구·로그인·
 * 온보딩 완료·토큰 갱신마다 다시 보내 서버와 맞춘다.
 *
 * 실패(네트워크, 거절 응답, 토큰을 읽지 못함)는 던지지 않고 [onFailure]로만 알린다. 다음 트리거가 다시 시도한다. 로그인·온보딩·홈 진입을
 * 막지 않기 위해서다(Q-MEMBER-16·17).
 *
 * 등록은 동시에 하나만 돈다. 도는 중에 들어온 요청은 끝난 뒤 한 번 더 도는 것으로 합친다(D4). 해제도 같은 잠금을 써 진행 중인 등록이 끝난
 * 뒤에 나간다. 늦게 도착한 등록이 로그아웃 해제 뒤에 기기를 다시 만들지 않게 하기 위해서다(리뷰 W2).
 *
 * 앱이 화면 없이 FCM 서비스로만 깨어나면(토큰 갱신) 로그인 상태가 아직 확인 전이다. 그때는 [loadAuthState]로 저장된 토큰을 먼저 읽고 판단한다
 * (리뷰 W1). [loadAuthState]는 이미 확인된 상태를 바꾸지 않으므로 여러 번 불러도 된다.
 *
 * @param loadAuthState 로그인 상태가 확인 전일 때 부른다. 운영은 `AuthSession.load`다
 * @param scope [requestSync]가 기다리지 않고 등록할 때 쓰는 앱 범위
 * @param onFailure 실패 기록. 토큰은 넘기지 않는다
 */
class PushDeviceSync(
    private val memberService: MemberService,
    private val authState: StateFlow<AuthState>,
    private val loadAuthState: suspend () -> Unit,
    private val sessionStore: MemberSessionStore,
    private val tokenSource: PushTokenSource,
    private val scope: CoroutineScope,
    private val onFailure: (String, Throwable?) -> Unit = { _, _ -> },
) : PushDeviceRegistrar {
    private val running = Mutex()
    private val pending = AtomicBoolean(false)

    override fun requestSync() {
        scope.launch { sync() }
    }

    /** 등록한다. 도는 중이면 끝난 뒤 한 번 더 돌도록 표시만 하고 돌아온다 */
    suspend fun sync() {
        pending.set(true)
        while (pending.get()) {
            if (!running.tryLock()) return
            try {
                while (pending.getAndSet(false)) syncOnce()
            } finally {
                running.unlock()
            }
        }
    }

    /** 진행 중인 등록이 있으면 끝날 때까지 기다린 뒤 해제한다(리뷰 W2) */
    override suspend fun unregister() {
        running.withLock {
            val installId = readOrNull("설치 ID를 읽지 못해 알림 기기를 해제하지 않았다") { tokenSource.installId() } ?: return
            try {
                apiCallUnit { memberService.unregisterDevice(installId) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onFailure("알림 기기 해제에 실패했다", e)
            }
        }
    }

    /**
     * 이 폰의 FCM 토큰 삭제를 시작하고 기다리지 않는다(S15P31E101-632). 등록과 같은 잠금 안에서 지워, 삭제 중에 들어온 등록은
     * 삭제가 끝난 뒤에 돈다. Firebase는 서버 삭제를 마친 뒤에야 폰의 토큰을 지우므로, 그 사이 등록이 돌면 곧 무효가 될 옛 토큰을 새 회원
     * 이름으로 보낸다(리뷰 R2 F1). 삭제가 끝나면 한 번 더 동기화한다. 그 사이 다른 회원이 로그인했으면 새 토큰으로 등록된다.
     * 삭제 실패는 [onFailure]로만 알린다
     */
    fun deleteTokenInBackground() {
        scope.launch {
            running.withLock {
                try {
                    tokenSource.deleteToken()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    onFailure("FCM 토큰을 지우지 못했다", e)
                }
            }
            sync()
        }
    }

    /**
     * 로그인 상태를 따른다. 로그인 상태가 되면(앱 재실행 때 저장된 토큰 확인, 세션 복구 포함) 등록한다. 앱이 프로세스 동안 한 번 부르며
     * 돌아오지 않는다
     */
    suspend fun followAuthState(state: Flow<AuthState>) {
        state.collect { if (it == AuthState.SignedIn) sync() }
    }

    private suspend fun syncOnce() {
        if (authState.value == AuthState.Unknown) readOrNull("로그인 상태를 읽지 못해 알림 기기를 등록하지 않았다") { loadAuthState() } ?: return
        if (authState.value != AuthState.SignedIn) return
        val onboarded = readOrNull("세션을 읽지 못해 알림 기기를 등록하지 않았다") { sessionStore.read().onboarded } ?: return
        if (!onboarded) return
        val installId = readOrNull("설치 ID를 읽지 못해 알림 기기를 등록하지 않았다") { tokenSource.installId() } ?: return
        val token = readOrNull("FCM 토큰을 읽지 못해 알림 기기를 등록하지 않았다") { tokenSource.token() } ?: return
        try {
            apiCallUnit { memberService.registerDevice(installId, MemberDeviceRequest(fcmToken = token)) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onFailure("알림 기기 등록에 실패했다", e)
        }
    }

    private inline fun <T> readOrNull(
        message: String,
        read: () -> T,
    ): T? =
        try {
            read()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onFailure(message, e)
            null
        }
}
