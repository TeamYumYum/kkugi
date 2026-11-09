package com.nyamnyam.feature.coaching.di

import com.nyamnyam.core.auth.MemberLocalDataCleaner
import com.nyamnyam.feature.coaching.data.CoachingRepository
import com.nyamnyam.feature.coaching.data.DefaultCoachingRepository
import com.nyamnyam.feature.coaching.data.DefaultTargetCalorieRepository
import com.nyamnyam.feature.coaching.data.DefaultWeeklyReportRepository
import com.nyamnyam.feature.coaching.data.DefaultWeightRecordRepository
import com.nyamnyam.feature.coaching.data.HealthGoalSource
import com.nyamnyam.feature.coaching.data.RemoteHealthGoalSource
import com.nyamnyam.feature.coaching.data.RemoteWeeklyReportSource
import com.nyamnyam.feature.coaching.data.SharedPreferencesWeeklyReportSeenStore
import com.nyamnyam.feature.coaching.data.TargetCalorieRepository
import com.nyamnyam.feature.coaching.data.WeeklyReportRepository
import com.nyamnyam.feature.coaching.data.WeeklyReportSeenStore
import com.nyamnyam.feature.coaching.data.WeeklyReportSource
import com.nyamnyam.feature.coaching.data.WeightRecordRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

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

    /** 목표 칼로리 근거·직접 수정·다시 계산(S15P31E101-500) */
    @Binds
    abstract fun bindTargetCalorieRepository(repository: DefaultTargetCalorieRepository): TargetCalorieRepository

    @Binds
    abstract fun bindWeeklyReportRepository(repository: DefaultWeeklyReportRepository): WeeklyReportRepository

    /** 서버 주간 리포트 조회(S15P31E101-460 D9, 플랜 S15P31E101-461 D5) */
    @Binds
    abstract fun bindWeeklyReportSource(source: RemoteWeeklyReportSource): WeeklyReportSource

    /** 체중 칩 색에 쓰는 건강 목표(프로필 조회) */
    @Binds
    abstract fun bindHealthGoalSource(source: RemoteHealthGoalSource): HealthGoalSource

    @Binds
    abstract fun bindWeeklyReportSeenStore(store: SharedPreferencesWeeklyReportSeenStore): WeeklyReportSeenStore

    /** 탈퇴·로그아웃·인증 만료 때 열어 본 리포트 기억을 지운다(GrowthEntranceStore와 같은 방식) */
    @Binds
    @IntoSet
    abstract fun bindWeeklyReportSeenCleaner(store: SharedPreferencesWeeklyReportSeenStore): MemberLocalDataCleaner
}
