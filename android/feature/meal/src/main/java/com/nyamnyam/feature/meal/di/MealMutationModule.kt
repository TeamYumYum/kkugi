package com.nyamnyam.feature.meal.di

import com.nyamnyam.core.network.service.MealMutationService
import com.nyamnyam.feature.meal.data.DefaultMealMutationRepository
import com.nyamnyam.feature.meal.data.MealMutationRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import retrofit2.Retrofit
import retrofit2.create
import javax.inject.Singleton

/**
 * 저장한 식사의 수정·삭제 바인딩(ADR-06, S15P31E101-256). [MealRepositoryModule]과 나눠 두어 두 작업의 변경이 겹치지 않게 한다.
 * Retrofit은 :core의 NetworkModule이 제공하며, 인증 헤더와 토큰 재발급도 그 Retrofit이 처리한다.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class MealMutationModule {
    @Binds
    abstract fun bindMealMutationRepository(repository: DefaultMealMutationRepository): MealMutationRepository

    companion object {
        @Provides
        @Singleton
        fun provideMealMutationService(retrofit: Retrofit): MealMutationService = retrofit.create()
    }
}
