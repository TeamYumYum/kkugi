package com.nyamnyam.feature.home.ui.widget

import com.nyamnyam.core.auth.MemberLocalDataCleaner
import javax.inject.Inject

/**
 * 로그아웃·인증 만료·탈퇴 때 위젯 표시값을 지우고 위젯을 안내 상태로 다시 그린다(ADR-0032 결정 3, 플랜 S15P31E101-448 D5).
 * 같은 폰에서 계정을 바꿔도 이전 회원의 숫자가 보이지 않게 한다. 네트워크는 쓰지 않는다([MemberLocalDataCleaner] 계약).
 */
class HomeWidgetCleaner
    @Inject
    constructor(
        private val updater: HomeWidgetUpdater,
    ) : MemberLocalDataCleaner {
        override suspend fun clear(memberId: Long) = clearAndRedraw()

        override suspend fun clearOnSignOut() = clearAndRedraw()

        private suspend fun clearAndRedraw() {
            updater.clearAndUpdate()
        }
    }
