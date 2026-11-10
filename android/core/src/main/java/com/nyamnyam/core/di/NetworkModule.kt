package com.nyamnyam.core.di

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import com.nyamnyam.core.BuildConfig
import com.nyamnyam.core.auth.AuthSession
import com.nyamnyam.core.auth.AuthTokenStore
import com.nyamnyam.core.auth.CurrentMemberProvider
import com.nyamnyam.core.auth.DataStoreAuthTokenStore
import com.nyamnyam.core.auth.DataStoreMemberSessionStore
import com.nyamnyam.core.auth.MemberLocalDataCleaner
import com.nyamnyam.core.auth.MemberSessionStore
import com.nyamnyam.core.auth.TinkTokenCipher
import com.nyamnyam.core.network.BearerInterceptor
import com.nyamnyam.core.network.NetworkConfig
import com.nyamnyam.core.network.PhotoDownloader
import com.nyamnyam.core.network.TokenAuthenticator
import com.nyamnyam.core.network.networkConverterFactory
import com.nyamnyam.core.network.service.AuthService
import com.nyamnyam.core.network.service.CoachingService
import com.nyamnyam.core.network.service.GrowthService
import com.nyamnyam.core.network.service.MemberNotificationService
import com.nyamnyam.core.network.service.MemberService
import com.nyamnyam.core.network.service.WeeklyReportService
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import javax.inject.Provider
import javax.inject.Singleton

/**
 * :core가 네트워크를 제공한다(ADR-06). feature의 Repository 구현만 Retrofit 서비스를 받고, ViewModel은 Repository만 받는다
 * (규칙 viewmodel-repository-only).
 *
 * 응답은 생성 DTO(ADR-09)를 `NetworkJson`으로 읽고, 보호 API에는 [BearerInterceptor]가 토큰을 싣는다.
 * 보호 API의 401은 [TokenAuthenticator]가 한 번 재발급해 다시 보내고, 로그인 상태는 [AuthSession]이 낸다(S15P31E101-134).
 */
@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {
    @Provides
    @Singleton
    fun provideAuthTokenStore(
        @ApplicationContext context: Context,
    ): AuthTokenStore =
        DataStoreAuthTokenStore(
            // 파일이 손상되면 빈 값으로 바꾼다. 토큰이 없는 것으로 보고 회원은 다시 로그인한다
            dataStore =
                PreferenceDataStoreFactory.create(corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }) {
                    context.preferencesDataStoreFile(DataStoreAuthTokenStore.FILE_NAME)
                },
            cipher = TinkTokenCipher(context),
        )

    @Provides
    @Singleton
    fun provideAuthSession(
        tokenStore: AuthTokenStore,
        sessionStore: MemberSessionStore,
        // 정리기가 Retrofit 서비스를 거쳐 다시 이 바인딩에 닿을 수 있어 Provider로 받아 탈퇴·로그아웃할 때 꺼낸다(S15P31E101-286 설계 결정 5)
        cleaners: Provider<Set<@JvmSuppressWildcards MemberLocalDataCleaner>>,
    ): AuthSession = AuthSession(tokenStore, sessionStore) { cleaners.get() }

    /** Workout이 로컬 운동 기록의 주인을 가를 때 쓴다(S15P31E101-250) */
    @Provides
    fun provideCurrentMemberProvider(authSession: AuthSession): CurrentMemberProvider = authSession

    @Provides
    @Singleton
    fun provideOkHttpClient(
        tokenStore: AuthTokenStore,
        authSession: AuthSession,
    ): OkHttpClient {
        val apiHost = NetworkConfig.baseUrl.toHttpUrl().host
        // 재발급 전용 클라이언트. 인증기와 Bearer 헤더 없이 따로 만들어 재발급의 401이 인증기로 돌아오지 않고, 디스패처도 나눠 쓰지 않는다
        val refreshService = retrofit(OkHttpClient.Builder().addDebugLogging().build()).create(AuthService::class.java)
        return OkHttpClient
            .Builder()
            .addInterceptor(BearerInterceptor(apiHost) { tokenStore.accessTokenForRequest() })
            .addDebugLogging()
            .authenticator(TokenAuthenticator(apiHost, tokenStore, authSession, refreshService))
            .build()
    }

    /**
     * 식사 사진을 presigned URL로 받는다(S15P31E101-388 D1). 위 클라이언트와 달리 Bearer 인터셉터·인증기·debug 로깅이 없는
     * 전용 클라이언트를 쓴다. 사진 요청에 토큰이 실리지 않고, 서명된 주소가 logcat에 남지 않게 하기 위해서다
     */
    @Provides
    @Singleton
    fun providePhotoDownloader(): PhotoDownloader = PhotoDownloader()

    @Provides
    @Singleton
    fun provideRetrofit(client: OkHttpClient): Retrofit = retrofit(client)

    private fun retrofit(client: OkHttpClient): Retrofit =
        Retrofit
            .Builder()
            .baseUrl(NetworkConfig.baseUrl)
            .client(client)
            .addConverterFactory(networkConverterFactory())
            .build()

    /** debug에서만 요청 줄과 헤더를 남긴다. 본문은 남기지 않고(재발급 본문의 리프레시 토큰 포함), 토큰은 헤더 이름만 남긴다(Secret 규칙 2장) */
    private fun OkHttpClient.Builder.addDebugLogging(): OkHttpClient.Builder =
        apply {
            if (BuildConfig.DEBUG) {
                addInterceptor(
                    HttpLoggingInterceptor().apply {
                        level = HttpLoggingInterceptor.Level.HEADERS
                        redactHeader(BearerInterceptor.AUTHORIZATION)
                    },
                )
            }
        }

    @Provides
    @Singleton
    fun provideAuthService(retrofit: Retrofit): AuthService = retrofit.create(AuthService::class.java)

    @Provides
    @Singleton
    fun provideMemberService(retrofit: Retrofit): MemberService = retrofit.create(MemberService::class.java)

    /** 홈(:feature:home)의 종 아이콘과 알림함이 쓴다(S15P31E101-615) */
    @Provides
    @Singleton
    fun provideMemberNotificationService(retrofit: Retrofit): MemberNotificationService =
        retrofit.create(MemberNotificationService::class.java)

    /** 성장 탭(:feature:growth)과 홈(:feature:home)이 함께 쓴다. 두 feature가 각각 만들면 중복 바인딩이 되므로 여기서 만든다(S15P31E101-194) */
    @Provides
    @Singleton
    fun provideGrowthService(retrofit: Retrofit): GrowthService = retrofit.create(GrowthService::class.java)

    /** 홈(:feature:home)이 오늘 칼로리 요약을 읽는다. Coaching 화면도 같은 서비스를 쓰도록 여기서 만든다(S15P31E101-208) */
    @Provides
    @Singleton
    fun provideCoachingService(retrofit: Retrofit): CoachingService = retrofit.create(CoachingService::class.java)

    /** 주간 리포트 화면과 성장 탭 카드(:feature:coaching)가 쓴다(S15P31E101-461) */
    @Provides
    @Singleton
    fun provideWeeklyReportService(retrofit: Retrofit): WeeklyReportService = retrofit.create(WeeklyReportService::class.java)

    @Provides
    @Singleton
    fun provideMemberSessionStore(
        @ApplicationContext context: Context,
    ): MemberSessionStore =
        DataStoreMemberSessionStore(
            PreferenceDataStoreFactory.create(corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }) {
                context.preferencesDataStoreFile(DataStoreMemberSessionStore.FILE_NAME)
            },
        )
}
