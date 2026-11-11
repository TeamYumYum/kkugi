package com.nyamnyam.core.di

import android.content.Context
import android.util.Log
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import com.nyamnyam.core.auth.AuthSession
import com.nyamnyam.core.auth.CurrentMemberProvider
import com.nyamnyam.core.auth.MemberLocalDataCleaner
import com.nyamnyam.core.auth.MemberSessionStore
import com.nyamnyam.core.network.service.MemberService
import com.nyamnyam.core.push.DataStoreNotificationPromptStore
import com.nyamnyam.core.push.NotificationPromptStore
import com.nyamnyam.core.push.PushDeviceRegistrar
import com.nyamnyam.core.push.PushDeviceSync
import com.nyamnyam.core.push.PushMessagePresenter
import com.nyamnyam.core.push.PushNotificationPoster
import com.nyamnyam.core.push.PushTokenCleaner
import com.nyamnyam.core.push.PushTokenSource
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Singleton

/**
 * 알림 기기 등록과 받은 알림 표시(REQ-MEMBER-12, 플랜 S15P31E101-363). [PushTokenSource]와 [PushNotificationPoster]는 Firebase와 앱
 * 리소스를 아는 :app이 바인딩한다.
 */
@Module
@InstallIn(SingletonComponent::class)
object PushModule {
    @Provides
    @Singleton
    fun providePushDeviceSync(
        memberService: MemberService,
        authSession: AuthSession,
        sessionStore: MemberSessionStore,
        tokenSource: PushTokenSource,
    ): PushDeviceSync =
        PushDeviceSync(
            memberService = memberService,
            authState = authSession.state,
            // FCM 서비스로만 깨어나 로그인 상태가 확인 전이면 저장된 토큰을 먼저 읽는다(리뷰 W1)
            loadAuthState = authSession::load,
            sessionStore = sessionStore,
            tokenSource = tokenSource,
            // 앱 프로세스 동안 산다. 등록 하나가 실패해도 다른 등록을 취소하지 않는다
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
            // 실패 원인 종류만 남긴다. 토큰과 설치 ID는 남기지 않는다(Secret 규칙 2장)
            onFailure = { message, error -> Log.w(LOG_TAG, "$message: ${error?.javaClass?.simpleName}") },
        )

    @Provides
    fun providePushDeviceRegistrar(sync: PushDeviceSync): PushDeviceRegistrar = sync

    /** 로그아웃·만료·탈퇴 때 이 폰의 FCM 토큰을 지운다(S15P31E101-632). 삭제는 등록과 같은 잠금 안에서 시작만 하고 기다리지 않는다 */
    @Provides
    @IntoSet
    fun providePushTokenCleaner(sync: PushDeviceSync): MemberLocalDataCleaner = PushTokenCleaner(sync::deleteTokenInBackground)

    @Provides
    fun providePushMessagePresenter(
        currentMember: CurrentMemberProvider,
        poster: PushNotificationPoster,
    ): PushMessagePresenter = PushMessagePresenter(currentMember, poster)

    @Provides
    @Singleton
    fun provideNotificationPromptStore(
        @ApplicationContext context: Context,
    ): NotificationPromptStore =
        DataStoreNotificationPromptStore(
            PreferenceDataStoreFactory.create(corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }) {
                context.preferencesDataStoreFile(DataStoreNotificationPromptStore.FILE_NAME)
            },
        )

    private const val LOG_TAG = "KkugiPush"
}
