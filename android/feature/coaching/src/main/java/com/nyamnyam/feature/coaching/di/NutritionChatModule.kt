package com.nyamnyam.feature.coaching.di

import com.nyamnyam.feature.coaching.data.DefaultNutritionChatRepository
import com.nyamnyam.feature.coaching.data.NutritionChatRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class NutritionChatModule {
    @Binds
    abstract fun bindNutritionChatRepository(implementation: DefaultNutritionChatRepository): NutritionChatRepository
}
