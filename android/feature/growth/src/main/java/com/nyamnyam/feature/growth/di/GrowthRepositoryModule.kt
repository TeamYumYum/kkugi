package com.nyamnyam.feature.growth.di

import com.nyamnyam.core.network.service.GrowthService
import com.nyamnyam.feature.growth.data.DefaultGrowthRepository
import com.nyamnyam.feature.growth.data.GrowthRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import retrofit2.Retrofit
import retrofit2.create
import javax.inject.Singleton

/**
 * feature가 자기 Repository 바인딩을 제공한다(ADR-06). 테스트에서 바꿔치기하려면 @TestInstallIn으로 이 모듈을 대체한다.
 * Growth 서버 API도 여기서 만든다. Retrofit은 :core의 NetworkModule이 제공한다. 다른 feature도 GrowthService를 쓰게 되면
 * 중복 바인딩을 피하려고 이 제공을 NetworkModule로 올린다(android/README.md "서버 호출").
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class GrowthRepositoryModule {
    @Binds
    abstract fun bindGrowthRepository(repository: DefaultGrowthRepository): GrowthRepository

    companion object {
        @Provides
        @Singleton
        fun provideGrowthService(retrofit: Retrofit): GrowthService = retrofit.create()
    }
}
