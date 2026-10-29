package com.nyamnyam.core.di

import android.content.Context
import androidx.room.Room
import com.nyamnyam.core.BuildConfig
import com.nyamnyam.core.database.ExerciseCatalogDao
import com.nyamnyam.core.database.NyamDatabase
import com.nyamnyam.core.database.RoutineCacheDao
import com.nyamnyam.core.database.WorkoutScheduleCacheDao
import com.nyamnyam.core.database.WorkoutSessionDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * :core가 Room을 제공한다(ADR-03·ADR-06).
 */
@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideNyamDatabase(
        @ApplicationContext context: Context,
    ): NyamDatabase =
        Room
            .databaseBuilder(context, NyamDatabase::class.java, NyamDatabase.DATABASE_NAME)
            .addMigrations(NyamDatabase.MIGRATION_3_4)
            .apply {
                // debug에서만: 마이그레이션이 없는 버전 상승과, 브랜치를 오가다 생기는 버전 하강에서 로컬 DB를 지우고 새로 만든다.
                // 이 호출 하나가 하강도 덮는다. fallbackToDestructiveMigrationOnDowngrade를 뒤에 더하면 상승 쪽 허용이 꺼진다.
                // release에는 두지 않는다. 아직 업로드하지 않은 운동 기록이 사라지기 때문이다(android/core/AGENTS.md 5장, S15P31E101-164)
                if (BuildConfig.DEBUG) fallbackToDestructiveMigration(dropAllTables = true)
            }.build()

    @Provides
    fun provideWorkoutSessionDao(database: NyamDatabase): WorkoutSessionDao = database.workoutSessionDao()

    @Provides
    fun provideExerciseCatalogDao(database: NyamDatabase): ExerciseCatalogDao = database.exerciseCatalogDao()

    @Provides
    fun provideRoutineCacheDao(database: NyamDatabase): RoutineCacheDao = database.routineCacheDao()

    @Provides
    fun provideWorkoutScheduleCacheDao(database: NyamDatabase): WorkoutScheduleCacheDao = database.workoutScheduleCacheDao()
}
