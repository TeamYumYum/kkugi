package com.nyamnyam.feature.home.di

import com.nyamnyam.core.auth.MemberLocalDataCleaner
import com.nyamnyam.feature.home.data.HomeWidgetCache
import com.nyamnyam.feature.home.data.SharedPreferencesHomeWidgetCache
import com.nyamnyam.feature.home.ui.widget.GlanceHomeWidgetUpdater
import com.nyamnyam.feature.home.ui.widget.HomeWidgetCleaner
import com.nyamnyam.feature.home.ui.widget.HomeWidgetUpdater
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Singleton

/** 폰 홈 화면 위젯의 저장소, 갱신 요청, 로그아웃·탈퇴 정리기(ADR-0032) */
@Module
@InstallIn(SingletonComponent::class)
abstract class HomeWidgetModule {
    @Binds
    abstract fun bindHomeWidgetCache(cache: SharedPreferencesHomeWidgetCache): HomeWidgetCache

    /** 앱 전체 범위의 코루틴을 하나만 두려고 싱글턴으로 둔다 */
    @Binds
    @Singleton
    abstract fun bindHomeWidgetUpdater(updater: GlanceHomeWidgetUpdater): HomeWidgetUpdater

    /** 로그아웃·인증 만료·탈퇴 때 위젯 표시값을 지운다(ADR-0032 결정 3) */
    @Binds
    @IntoSet
    abstract fun bindHomeWidgetCleaner(cleaner: HomeWidgetCleaner): MemberLocalDataCleaner
}
