package com.nyamnyam.core.di

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import com.nyamnyam.core.BuildConfig
import com.nyamnyam.core.auth.AuthTokenStore
import com.nyamnyam.core.auth.DataStoreAuthTokenStore
import com.nyamnyam.core.auth.DataStoreMemberSessionStore
import com.nyamnyam.core.auth.MemberSessionStore
import com.nyamnyam.core.auth.TinkTokenCipher
import com.nyamnyam.core.network.BearerInterceptor
import com.nyamnyam.core.network.NetworkConfig
import com.nyamnyam.core.network.networkConverterFactory
import com.nyamnyam.core.network.service.AuthService
import com.nyamnyam.core.network.service.MemberService
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import javax.inject.Singleton

/**
 * :core가 네트워크를 제공한다(ADR-06). feature의 Repository 구현만 Retrofit 서비스를 받고, ViewModel은 Repository만 받는다
 * (규칙 viewmodel-repository-only). 워치(:wear)는 이 바인딩을 쓰지 않는다(ADR-02, 규칙 wear-no-network).
 *
 * 응답은 생성 DTO(ADR-09)를 `NetworkJson`으로 읽고, 보호 API에는 [BearerInterceptor]가 토큰을 싣는다.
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
    fun provideOkHttpClient(tokenStore: AuthTokenStore): OkHttpClient =
        OkHttpClient
            .Builder()
            .addInterceptor(BearerInterceptor(NetworkConfig.baseUrl.toHttpUrl().host) { tokenStore.accessTokenForRequest() })
            .apply {
                if (BuildConfig.DEBUG) {
                    // 본문은 남기지 않고, 토큰은 헤더 이름만 남긴다(Secret 규칙 2장)
                    addInterceptor(
                        HttpLoggingInterceptor().apply {
                            level = HttpLoggingInterceptor.Level.HEADERS
                            redactHeader(BearerInterceptor.AUTHORIZATION)
                        },
                    )
                }
            }.build()

    @Provides
    @Singleton
    fun provideRetrofit(client: OkHttpClient): Retrofit =
        Retrofit
            .Builder()
            .baseUrl(NetworkConfig.baseUrl)
            .client(client)
            .addConverterFactory(networkConverterFactory())
            .build()

    @Provides
    @Singleton
    fun provideAuthService(retrofit: Retrofit): AuthService = retrofit.create(AuthService::class.java)

    @Provides
    @Singleton
    fun provideMemberService(retrofit: Retrofit): MemberService = retrofit.create(MemberService::class.java)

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
