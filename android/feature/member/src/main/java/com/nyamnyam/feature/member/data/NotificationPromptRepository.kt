package com.nyamnyam.feature.member.data

import com.nyamnyam.core.push.NotificationPromptStore
import javax.inject.Inject

/**
 * 알림 권한 안내를 이미 보였는지(Q-MEMBER-16, 플랜 S15P31E101-363 D8·U3·U4). 기록은 :core의 기기 단위 저장소에 있고 로그아웃해도 남는다.
 * ViewModel은 Repository만 받으므로(규칙 viewmodel-repository-only) 저장소를 이 인터페이스로 감싼다.
 */
interface NotificationPromptRepository {
    suspend fun asked(): Boolean

    suspend fun markAsked()
}

class DefaultNotificationPromptRepository
    @Inject
    constructor(
        private val store: NotificationPromptStore,
    ) : NotificationPromptRepository {
        override suspend fun asked(): Boolean = store.asked()

        override suspend fun markAsked() {
            store.markAsked()
        }
    }
