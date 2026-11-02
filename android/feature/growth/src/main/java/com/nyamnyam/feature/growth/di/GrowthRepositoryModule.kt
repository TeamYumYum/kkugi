package com.nyamnyam.feature.growth.di

import com.nyamnyam.core.auth.MemberLocalDataCleaner
import com.nyamnyam.feature.growth.data.DefaultGrowthRepository
import com.nyamnyam.feature.growth.data.GrowthEntranceStore
import com.nyamnyam.feature.growth.data.GrowthRepository
import com.nyamnyam.feature.growth.data.SharedPreferencesGrowthEntranceStore
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

/**
 * feature가 자기 Repository 바인딩을 제공한다(ADR-06). 테스트에서 바꿔치기하려면 @TestInstallIn으로 이 모듈을 대체한다.
 * Growth 서버 API(GrowthService)는 홈(:feature:home)도 쓰므로 :core의 NetworkModule이 만든다(android/README.md "서버 호출", S15P31E101-194).
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class GrowthRepositoryModule {
    @Binds
    abstract fun bindGrowthRepository(repository: DefaultGrowthRepository): GrowthRepository

    @Binds
    abstract fun bindGrowthEntranceStore(store: SharedPreferencesGrowthEntranceStore): GrowthEntranceStore

    /**
     * 탈퇴 때 입장 연출 기억을 지운다(S15P31E101-286 설계 결정 5).
     * 로그아웃과 인증 만료 때도 같은 정리기가 불려 기기에 남은 기억을 비운다(S15P31E101-306).
     */
    @Binds
    @IntoSet
    abstract fun bindGrowthEntranceCleaner(store: SharedPreferencesGrowthEntranceStore): MemberLocalDataCleaner
}
