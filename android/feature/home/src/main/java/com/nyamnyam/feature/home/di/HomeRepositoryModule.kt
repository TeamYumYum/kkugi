package com.nyamnyam.feature.home.di

import com.nyamnyam.feature.home.data.DefaultHomeRepository
import com.nyamnyam.feature.home.data.DefaultNotificationRepository
import com.nyamnyam.feature.home.data.HomeRepository
import com.nyamnyam.feature.home.data.NotificationRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * feature가 자기 Repository 바인딩을 제공한다(ADR-06). 테스트에서 바꿔치기하려면 @TestInstallIn으로 이 모듈을 대체한다.
 * 홈이 읽는 서버 API(GrowthService)는 성장 탭과 함께 쓰므로 :core의 NetworkModule이 만든다(android/README.md "서버 호출").
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class HomeRepositoryModule {
    @Binds
    abstract fun bindHomeRepository(repository: DefaultHomeRepository): HomeRepository

    /** 알림함 화면(H4)의 저장소(S15P31E101-615) */
    @Binds
    abstract fun bindNotificationRepository(repository: DefaultNotificationRepository): NotificationRepository
}
