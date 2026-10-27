package com.nyamnyam.feature.meal.di

import com.nyamnyam.core.auth.MemberLocalDataCleaner
import com.nyamnyam.core.network.service.MealPhotoService
import com.nyamnyam.feature.meal.data.DefaultMealPhotoRepository
import com.nyamnyam.feature.meal.data.MealCaptureCleaner
import com.nyamnyam.feature.meal.data.MealPhotoRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.create
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

/**
 * 사진 업로드(S15P31E101-252)의 Repository와 서비스. 날짜별 목록 작업(S15P31E101-249)과 [MealRepositoryModule]을 함께 고치지 않으려고 나눴다.
 * 서버는 AI 응답을 최대 10초 기다린 뒤 FAILED로 답하므로, 기본 읽기 대기(10초)로는 그 답을 받기 전에 끊길 수 있다.
 * 이 서비스만 공용 클라이언트를 복제해 대기를 늘린다. 인증 헤더, 토큰 재발급, 연결 풀은 공용 클라이언트와 같다.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class MealPhotoModule {
    @Binds
    abstract fun bindMealPhotoRepository(repository: DefaultMealPhotoRepository): MealPhotoRepository

    /** 탈퇴 때 남은 촬영 임시 파일을 지운다(S15P31E101-286 설계 결정 5) */
    @Binds
    @IntoSet
    abstract fun bindMealCaptureCleaner(cleaner: MealCaptureCleaner): MemberLocalDataCleaner

    companion object {
        private const val UPLOAD_TIMEOUT_SECONDS = 30L

        @Provides
        @Singleton
        fun provideMealPhotoService(
            retrofit: Retrofit,
            client: OkHttpClient,
        ): MealPhotoService =
            retrofit
                .newBuilder()
                .client(
                    client
                        .newBuilder()
                        .readTimeout(UPLOAD_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                        .writeTimeout(UPLOAD_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                        .build(),
                ).build()
                .create()
    }
}
