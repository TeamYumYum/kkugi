package com.nyamnyam.push

import com.google.android.gms.tasks.Task
import com.google.firebase.installations.FirebaseInstallations
import com.google.firebase.messaging.FirebaseMessaging
import com.nyamnyam.core.push.PushTokenSource
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Firebase에서 설치 ID와 FCM 토큰을 읽는다(ADR-0030 결정 2, 플랜 S15P31E101-363 D1). Firebase는 :app에만 둔다.
 * `google-services.json`이 없어 Firebase가 초기화되지 않았으면 예외를 던지고, 등록은 건너뛴다(PushDeviceSync가 실패로 기록한다).
 */
class FirebasePushTokenSource
    @Inject
    constructor() : PushTokenSource {
        override suspend fun installId(): String = FirebaseInstallations.getInstance().id.await()

        override suspend fun token(): String = FirebaseMessaging.getInstance().token.await()

        override suspend fun deleteToken() {
            FirebaseMessaging.getInstance().deleteToken().await()
        }

        private suspend fun <T> Task<T>.await(): T =
            suspendCancellableCoroutine { continuation ->
                addOnCompleteListener { task ->
                    val error = task.exception
                    when {
                        error != null -> continuation.resumeWithException(error)
                        task.isCanceled -> continuation.cancel()
                        else -> continuation.resume(task.result)
                    }
                }
            }
    }
