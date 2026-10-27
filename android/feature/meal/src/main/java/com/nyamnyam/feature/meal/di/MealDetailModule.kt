package com.nyamnyam.feature.meal.di

import com.nyamnyam.core.network.service.MealDetailService
import com.nyamnyam.feature.meal.data.DefaultMealDetailRepository
import com.nyamnyam.feature.meal.data.MealDetailRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import retrofit2.Retrofit
import retrofit2.create
import javax.inject.Singleton

/**
 * 식사 상세(S15P31E101-255)의 Repository와 서버 API를 제공한다(ADR-06). [MealRepositoryModule]과 나눠 두어
 * 다른 식사 작업과 같은 파일을 고치지 않는다. Retrofit은 :core의 NetworkModule이 제공하며 인증 헤더도 거기서 붙는다.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class MealDetailModule {
    @Binds
    abstract fun bindMealDetailRepository(repository: DefaultMealDetailRepository): MealDetailRepository

    companion object {
        @Provides
        @Singleton
        fun provideMealDetailService(retrofit: Retrofit): MealDetailService = retrofit.create()
    }
}
