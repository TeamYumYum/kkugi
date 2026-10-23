package com.nyamnyam.feature.coaching.di

import com.nyamnyam.feature.coaching.data.CoachingRepository
import com.nyamnyam.feature.coaching.data.DefaultCoachingRepository
import com.nyamnyam.feature.coaching.data.DefaultWeightRecordRepository
import com.nyamnyam.feature.coaching.data.WeightRecordRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * feature가 자기 Repository 바인딩을 제공한다(ADR-06). 테스트에서 바꿔치기하려면 @TestInstallIn으로 이 모듈을 대체한다.
 * CoachingService는 홈도 쓰므로 :core의 NetworkModule이 만든다(S15P31E101-208).
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class CoachingRepositoryModule {
    @Binds
    abstract fun bindCoachingRepository(repository: DefaultCoachingRepository): CoachingRepository

    @Binds
    abstract fun bindWeightRecordRepository(repository: DefaultWeightRecordRepository): WeightRecordRepository
}
