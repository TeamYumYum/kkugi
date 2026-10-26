package com.nyamnyam.feature.meal.di

import com.nyamnyam.core.network.service.MealService
import com.nyamnyam.feature.meal.data.DefaultFoodSearchRepository
import com.nyamnyam.feature.meal.data.DefaultMealRepository
import com.nyamnyam.feature.meal.data.DefaultMealSaveRepository
import com.nyamnyam.feature.meal.data.FoodSearchRepository
import com.nyamnyam.feature.meal.data.MealRepository
import com.nyamnyam.feature.meal.data.MealSaveRepository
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
 * Meal 서버 API도 여기서 만든다. Retrofit은 :core의 NetworkModule이 제공한다. 다른 feature도 MealService를 쓰게 되면
 * 중복 바인딩을 피하려고 이 제공을 NetworkModule로 올린다(android/README.md "서버 호출").
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class MealRepositoryModule {
    @Binds
    abstract fun bindMealRepository(repository: DefaultMealRepository): MealRepository

    @Binds
    abstract fun bindFoodSearchRepository(repository: DefaultFoodSearchRepository): FoodSearchRepository

    @Binds
    abstract fun bindMealSaveRepository(repository: DefaultMealSaveRepository): MealSaveRepository

    companion object {
        @Provides
        @Singleton
        fun provideMealService(retrofit: Retrofit): MealService = retrofit.create()
    }
}
