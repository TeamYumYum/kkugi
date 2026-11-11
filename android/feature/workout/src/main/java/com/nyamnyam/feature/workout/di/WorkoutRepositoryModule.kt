package com.nyamnyam.feature.workout.di

import com.nyamnyam.core.auth.CurrentMemberProvider
import com.nyamnyam.core.auth.MemberLocalDataCleaner
import com.nyamnyam.core.network.service.WorkoutService
import com.nyamnyam.core.workout.TodayWorkoutReader
import com.nyamnyam.feature.workout.data.CurrentMemberIdProvider
import com.nyamnyam.feature.workout.data.DefaultExerciseCatalogRepository
import com.nyamnyam.feature.workout.data.DefaultPersonalRecordRepository
import com.nyamnyam.feature.workout.data.DefaultRoutineRepository
import com.nyamnyam.feature.workout.data.DefaultTodayWorkoutReader
import com.nyamnyam.feature.workout.data.DefaultWeeklyWorkoutRepository
import com.nyamnyam.feature.workout.data.DefaultWorkoutRecordRepository
import com.nyamnyam.feature.workout.data.DefaultWorkoutRepository
import com.nyamnyam.feature.workout.data.DefaultWorkoutScheduleRepository
import com.nyamnyam.feature.workout.data.DefaultWorkoutSessionRepository
import com.nyamnyam.feature.workout.data.ExerciseCatalogRepository
import com.nyamnyam.feature.workout.data.PersonalRecordRepository
import com.nyamnyam.feature.workout.data.RoutineRepository
import com.nyamnyam.feature.workout.data.WeeklyWorkoutRepository
import com.nyamnyam.feature.workout.data.WorkoutLocalDataCleaner
import com.nyamnyam.feature.workout.data.WorkoutRecordRepository
import com.nyamnyam.feature.workout.data.WorkoutRepository
import com.nyamnyam.feature.workout.data.WorkoutScheduleRepository
import com.nyamnyam.feature.workout.data.WorkoutSessionRepository
import com.nyamnyam.feature.workout.data.rest.AlarmManagerRestScheduler
import com.nyamnyam.feature.workout.data.rest.RestAlarmScheduler
import com.nyamnyam.feature.workout.data.upload.WorkManagerUploadScheduler
import com.nyamnyam.feature.workout.data.upload.WorkoutUploadScheduler
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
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
    abstract fun bindPersonalRecordRepository(repository: DefaultPersonalRecordRepository): PersonalRecordRepository

    @Binds
    abstract fun bindWorkoutRepository(repository: DefaultWorkoutRepository): WorkoutRepository

    @Binds
    abstract fun bindExerciseCatalogRepository(repository: DefaultExerciseCatalogRepository): ExerciseCatalogRepository

    /** 홈·목록·편집 ViewModel이 같은 인스턴스를 써야 쓰기 세대 번호가 전체 조회를 가린다(리뷰 A) */
    @Binds
    @Singleton
    abstract fun bindRoutineRepository(repository: DefaultRoutineRepository): RoutineRepository

    @Binds
    abstract fun bindWorkoutSessionRepository(repository: DefaultWorkoutSessionRepository): WorkoutSessionRepository

    /** 홈·일정 화면이 같은 인스턴스를 써야 요청 순번이 늦은 갱신 응답을 가린다(S15P31E101-119 리뷰 B) */
    @Binds
    @Singleton
    abstract fun bindWorkoutScheduleRepository(repository: DefaultWorkoutScheduleRepository): WorkoutScheduleRepository

    /** 탈퇴 때 이 폰의 운동 기록과 루틴 사본을 지운다(S15P31E101-286 설계 결정 5) */
    @Binds
    @IntoSet
    abstract fun bindWorkoutLocalDataCleaner(cleaner: WorkoutLocalDataCleaner): MemberLocalDataCleaner

    /** 목록·완료 화면이 마지막으로 받은 목표·스트릭을 나눠 쓴다(S15P31E101-358 플랜 결정 4) */
    @Binds
    @Singleton
    abstract fun bindWeeklyWorkoutRepository(repository: DefaultWeeklyWorkoutRepository): WeeklyWorkoutRepository

    @Binds
    abstract fun bindWorkoutRecordRepository(repository: DefaultWorkoutRecordRepository): WorkoutRecordRepository

    /** 폰 홈 화면 위젯의 운동 칸이 읽는다(S15P31E101-449 D1). 위젯은 `:core` 인터페이스만 안다 */
    @Binds
    abstract fun bindTodayWorkoutReader(reader: DefaultTodayWorkoutReader): TodayWorkoutReader

    @Binds
    abstract fun bindWorkoutUploadScheduler(scheduler: WorkManagerUploadScheduler): WorkoutUploadScheduler

    /** 휴식 끝 알람(S15P31E101-327) */
    @Binds
    abstract fun bindRestAlarmScheduler(scheduler: AlarmManagerRestScheduler): RestAlarmScheduler

    companion object {
        /** 현재 회원 ID는 `:core/auth`의 로그인 상태에서 읽는다(S15P31E101-250·-325). 로그아웃·만료면 null이라 그 회원의 기록이 숨겨진다 */
        @Provides
        fun provideCurrentMemberIdProvider(members: CurrentMemberProvider): CurrentMemberIdProvider =
            CurrentMemberIdProvider(members::currentMemberId)

        @Provides
        @Singleton
        fun provideWorkoutService(retrofit: Retrofit): WorkoutService = retrofit.create()
    }
}
