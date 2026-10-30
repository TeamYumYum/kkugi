package com.nyamnyam.core.di

import com.nyamnyam.core.auth.MemberLocalDataCleaner
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds

/**
 * 탈퇴·로그아웃 때의 로컬 데이터 정리기 묶음(S15P31E101-286 설계 결정 5, S15P31E101-340). feature는 자기 정리기를 `di/`에서 `@IntoSet`으로 더한다.
 * 정리기가 하나도 없어도(워치 앱 등) 빈 묶음이 주입된다.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class MemberLocalDataModule {
    @Multibinds
    abstract fun memberLocalDataCleaners(): Set<MemberLocalDataCleaner>
}
