package com.nyamnyam.core.di

import com.nyamnyam.core.auth.MemberLocalDataCleaner
import com.nyamnyam.core.badge.SharedPreferencesShownBadgeStore
import com.nyamnyam.core.badge.ShownBadgeStore
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

/** 식사·운동·성장이 함께 쓰는 "보여 준 뱃지" 기록(S15P31E101-675). 로그아웃·탈퇴 때 비우도록 정리기로도 등록한다 */
@Module
@InstallIn(SingletonComponent::class)
abstract class ShownBadgeModule {
    @Binds
    abstract fun bindShownBadgeStore(store: SharedPreferencesShownBadgeStore): ShownBadgeStore

    @Binds
    @IntoSet
    abstract fun bindShownBadgeCleaner(store: SharedPreferencesShownBadgeStore): MemberLocalDataCleaner
}
