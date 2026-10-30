package com.nyamnyam.push

import com.nyamnyam.core.push.PushNotificationPoster
import com.nyamnyam.core.push.PushTokenSource
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** :core의 알림 기기 등록·표시가 쓰는 Firebase 구현과 알림 게시를 바인딩한다(플랜 S15P31E101-363 D1·D7). :app은 조립과 DI만 한다(ADR-0005) */
@Module
@InstallIn(SingletonComponent::class)
interface PushBindingModule {
    @Binds
    fun bindPushTokenSource(source: FirebasePushTokenSource): PushTokenSource

    @Binds
    fun bindPushNotificationPoster(poster: AndroidPushNotificationPoster): PushNotificationPoster
}
