package com.nyamnyam.feature.workout.di

import com.nyamnyam.core.network.service.WorkoutService
import com.nyamnyam.feature.workout.data.DefaultExerciseCatalogRepository
import com.nyamnyam.feature.workout.data.DefaultRoutineRepository
import com.nyamnyam.feature.workout.data.DefaultWorkoutRepository
import com.nyamnyam.feature.workout.data.ExerciseCatalogRepository
import com.nyamnyam.feature.workout.data.RoutineRepository
import com.nyamnyam.feature.workout.data.WorkoutRepository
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
 * Workout 서버 API도 여기서 만든다. Retrofit은 :core의 NetworkModule이 제공한다. 다른 feature도 ExerciseService를 쓰게 되면
 * 중복 바인딩을 피하려고 이 제공을 NetworkModule로 올린다(android/README.md "서버 호출").
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class WorkoutRepositoryModule {
    @Binds
    abstract fun bindWorkoutRepository(repository: DefaultWorkoutRepository): WorkoutRepository

    @Binds
    abstract fun bindExerciseCatalogRepository(repository: DefaultExerciseCatalogRepository): ExerciseCatalogRepository

    /** 홈·목록·편집 ViewModel이 같은 인스턴스를 써야 쓰기 세대 번호가 전체 조회를 가린다(리뷰 A) */
    @Binds
    @Singleton
    abstract fun bindRoutineRepository(repository: DefaultRoutineRepository): RoutineRepository

    companion object {
        @Provides
        @Singleton
        fun provideWorkoutService(retrofit: Retrofit): WorkoutService = retrofit.create()
    }
}
