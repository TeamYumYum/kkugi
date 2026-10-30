package com.nyamnyam.push

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.nyamnyam.core.push.PushDeviceRegistrar
import com.nyamnyam.core.push.PushMessagePresenter
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.runBlocking
import javax.inject.Inject

/**
 * FCM 수신 진입점(REQ-MEMBER-12, 플랜 S15P31E101-363 D5·D7). 판단은 :core에 넘기기만 한다. 토큰이 바뀌면 다시 등록하고, 받은 데이터 메시지는
 * 대상 회원을 확인해 표시한다.
 */
@AndroidEntryPoint
class KkugiMessagingService : FirebaseMessagingService() {
    @Inject lateinit var registrar: PushDeviceRegistrar

    @Inject lateinit var presenter: PushMessagePresenter

    override fun onNewToken(token: String) {
        registrar.requestSync()
    }

    override fun onMessageReceived(message: RemoteMessage) {
        // FCM이 백그라운드 스레드에서 부르고, 이 호출이 끝날 때까지 프로세스를 살려 둔다. 회원 확인은 로컬 저장소만 읽어 짧다
        runBlocking { presenter.present(message.data) }
    }
}
