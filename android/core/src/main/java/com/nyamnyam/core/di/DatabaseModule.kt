package com.nyamnyam.core.di

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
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
            .withNyamMigrations()
            .build()

    @Provides
    fun provideWorkoutSessionDao(database: NyamDatabase): WorkoutSessionDao = database.workoutSessionDao()

    @Provides
    fun provideExerciseCatalogDao(database: NyamDatabase): ExerciseCatalogDao = database.exerciseCatalogDao()

    @Provides
    fun provideRoutineCacheDao(database: NyamDatabase): RoutineCacheDao = database.routineCacheDao()

    @Provides
    fun provideWorkoutScheduleCacheDao(database: NyamDatabase): WorkoutScheduleCacheDao = database.workoutScheduleCacheDao()
}

/**
 * 마이그레이션과 debug 자동 삭제 범위(android/core/AGENTS.md 5장, S15P31E101-177). 테스트가 같은 설정으로 파일 DB를 연다.
 * debug에서만 [destructiveFrom] 버전의 DB와 버전 하강을 지우고 새로 만든다. 그 밖의 버전에서 마이그레이션이 빠지면 debug도 종료한다.
 * release에는 두지 않는다. 아직 업로드하지 않은 운동 기록이 사라지기 때문이다.
 * 기본값 1, 2는 데모 기준 v6 이전 중 v6까지 경로가 없는 버전이다. 3·4·7·8은 MIGRATION_3_4·MIGRATION_7_8의 양 끝이라 넣으면 Room이 build()에서 거부한다
 */
internal fun RoomDatabase.Builder<NyamDatabase>.withNyamMigrations(
    debug: Boolean = BuildConfig.DEBUG,
    destructiveFrom: IntArray = intArrayOf(1, 2),
): RoomDatabase.Builder<NyamDatabase> =
    addMigrations(NyamDatabase.MIGRATION_3_4, NyamDatabase.MIGRATION_7_8).apply {
        if (debug) {
            // 두 호출 모두 requireMigration을 켠 채로 둔다. fallbackToDestructiveMigration()은 이를 꺼서 모든 누락을 가린다(S15P31E101-164 T3)
            fallbackToDestructiveMigrationFrom(true, *destructiveFrom)
            fallbackToDestructiveMigrationOnDowngrade(true)
        }
    }
