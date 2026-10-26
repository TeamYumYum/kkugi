package com.nyamnyam.feature.growth.di

import com.nyamnyam.feature.growth.data.DefaultGrowthRepository
import com.nyamnyam.feature.growth.data.GrowthEntranceStore
import com.nyamnyam.feature.growth.data.GrowthRepository
import com.nyamnyam.feature.growth.data.SharedPreferencesGrowthEntranceStore
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * feature가 자기 Repository 바인딩을 제공한다(ADR-06). 테스트에서 바꿔치기하려면 @TestInstallIn으로 이 모듈을 대체한다.
 * Growth 서버 API(GrowthService)는 홈(:feature:home)도 쓰므로 :core의 NetworkModule이 만든다(android/README.md "서버 호출", S15P31E101-194).
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class GrowthRepositoryModule {
    @Binds
    abstract fun bindGrowthRepository(repository: DefaultGrowthRepository): GrowthRepository

    @Binds
    abstract fun bindGrowthEntranceStore(store: SharedPreferencesGrowthEntranceStore): GrowthEntranceStore
}
