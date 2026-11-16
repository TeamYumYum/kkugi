package com.nyamnyam.feature.workout.di

import com.nyamnyam.core.auth.CurrentMemberProvider
import com.nyamnyam.core.auth.MemberLocalDataCleaner
import com.nyamnyam.core.network.service.AiRoutineRecommendationService
import com.nyamnyam.core.network.service.WorkoutService
import com.nyamnyam.core.workout.TodayWorkoutReader
import com.nyamnyam.feature.workout.data.AiRoutineRecommendationRepository
import com.nyamnyam.feature.workout.data.AiSurveyDraftCleaner
import com.nyamnyam.feature.workout.data.CurrentMemberIdProvider
import com.nyamnyam.feature.workout.data.DefaultAiRoutineRecommendationRepository
import com.nyamnyam.feature.workout.data.DefaultExerciseCatalogRepository
import com.nyamnyam.feature.workout.data.DefaultExerciseHistoryRepository
import com.nyamnyam.feature.workout.data.DefaultPersonalRecordRepository
import com.nyamnyam.feature.workout.data.DefaultRoutineRepository
import com.nyamnyam.feature.workout.data.DefaultTodayWorkoutReader
import com.nyamnyam.feature.workout.data.DefaultWeeklyWorkoutRepository
import com.nyamnyam.feature.workout.data.DefaultWorkoutBadgeRepository
import com.nyamnyam.feature.workout.data.DefaultWorkoutRecordRepository
import com.nyamnyam.feature.workout.data.DefaultWorkoutRepository
import com.nyamnyam.feature.workout.data.DefaultWorkoutScheduleRepository
import com.nyamnyam.feature.workout.data.DefaultWorkoutSessionRepository
import com.nyamnyam.feature.workout.data.ExerciseCatalogRepository
import com.nyamnyam.feature.workout.data.ExerciseHistoryRepository
import com.nyamnyam.feature.workout.data.PersonalRecordRepository
import com.nyamnyam.feature.workout.data.RoutineRepository
import com.nyamnyam.feature.workout.data.WeeklyWorkoutRepository
import com.nyamnyam.feature.workout.data.WorkoutBadgeRepository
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
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import retrofit2.Invocation
import retrofit2.Retrofit
import retrofit2.create
import java.util.concurrent.TimeUnit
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

    @Binds
    abstract fun bindWorkoutBadgeRepository(repository: DefaultWorkoutBadgeRepository): WorkoutBadgeRepository

    /** 홈·일정 화면이 같은 인스턴스를 써야 요청 순번이 늦은 갱신 응답을 가린다(S15P31E101-119 리뷰 B) */
    @Binds
    @Singleton
    abstract fun bindWorkoutScheduleRepository(repository: DefaultWorkoutScheduleRepository): WorkoutScheduleRepository

    /** 탈퇴 때 이 폰의 운동 기록과 루틴 사본을 지운다(S15P31E101-286 설계 결정 5) */
    @Binds
    @IntoSet
    abstract fun bindWorkoutLocalDataCleaner(cleaner: WorkoutLocalDataCleaner): MemberLocalDataCleaner

    /** 로그아웃·탈퇴 때 AI 추천 설문 초안을 지운다(S15P31E101-735) */
    @Binds
    @IntoSet
    abstract fun bindAiSurveyDraftCleaner(cleaner: AiSurveyDraftCleaner): MemberLocalDataCleaner

    /** 목록·완료 화면이 마지막으로 받은 목표·스트릭을 나눠 쓴다(S15P31E101-358 플랜 결정 4) */
    @Binds
    @Singleton
    abstract fun bindWeeklyWorkoutRepository(repository: DefaultWeeklyWorkoutRepository): WeeklyWorkoutRepository

    @Binds
    abstract fun bindWorkoutRecordRepository(repository: DefaultWorkoutRecordRepository): WorkoutRecordRepository

    /** 운동별 기록(W53-W57). 읽은 서버 상세를 화면 사이에 나눠 쓰려고 하나만 둔다 */
    @Binds
    @Singleton
    abstract fun bindExerciseHistoryRepository(repository: DefaultExerciseHistoryRepository): ExerciseHistoryRepository

    /** 폰 홈 화면 위젯의 운동 칸이 읽는다(S15P31E101-449 D1). 위젯은 `:core` 인터페이스만 안다 */
    @Binds
    abstract fun bindTodayWorkoutReader(reader: DefaultTodayWorkoutReader): TodayWorkoutReader

    @Binds
    abstract fun bindWorkoutUploadScheduler(scheduler: WorkManagerUploadScheduler): WorkoutUploadScheduler

    /** 받기 응답의 설명 문장을 결과 화면까지 들고 있으려고 하나만 둔다(S15P31E101-575) */
    @Binds
    @Singleton
    abstract fun bindAiRoutineRecommendationRepository(
        repository: DefaultAiRoutineRecommendationRepository,
    ): AiRoutineRecommendationRepository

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

        /**
         * AI 추천 서비스(S15P31E101-575 결정 2). `MealPhotoModule`처럼 공용 클라이언트를 복제한다. 인증 헤더, 토큰 재발급, 연결 풀은 같다.
         * 추천 받기 POST만 읽기 대기를 늘린다([AiRecommendReadTimeout]). 멱등이 아니므로 OkHttp의 연결 실패 재전송도 끈다(리뷰 F10).
         * 대기 인터셉터는 맨 앞에 두어 공용 인터셉터가 무엇이든 그 뒤의 호출에 늘린 대기가 걸린다
         */
        @Provides
        @Singleton
        fun provideAiRoutineRecommendationService(
            retrofit: Retrofit,
            client: OkHttpClient,
        ): AiRoutineRecommendationService =
            retrofit
                .newBuilder()
                .client(
                    client
                        .newBuilder()
                        .retryOnConnectionFailure(false)
                        .apply { interceptors().add(0, AiRecommendReadTimeout) }
                        .build(),
                ).build()
                .create()
    }
}

/**
 * 추천 받기 POST만 읽기 대기를 70초로 늘린다. 서버가 AI를 55초까지 기다리고 nginx가 60초에 끊는다.
 * Retrofit이 요청에 붙이는 [Invocation]으로 호출한 메서드를 가린다. 이름은 메서드 참조로 얻어 바꾸면 컴파일이 깨진다
 */
internal object AiRecommendReadTimeout : Interceptor {
    const val SECONDS = 70

    override fun intercept(chain: Interceptor.Chain): okhttp3.Response {
        val method =
            chain
                .request()
                .tag(Invocation::class.java)
                ?.method()
                ?.name
        val next = if (method == AiRoutineRecommendationService::recommend.name) chain.withReadTimeout(SECONDS, TimeUnit.SECONDS) else chain
        return next.proceed(chain.request())
    }
}
