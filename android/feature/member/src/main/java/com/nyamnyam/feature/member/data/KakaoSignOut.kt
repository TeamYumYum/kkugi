package com.nyamnyam.feature.member.data

import com.kakao.sdk.user.UserApiClient
import com.nyamnyam.feature.member.BuildConfig
import javax.inject.Inject

/**
 * 기기에 남은 카카오 SDK 토큰을 지운다(S15P31E101-134 4장 Q4-B). 로그아웃 때 마지막 제공자가 카카오이면 부른다.
 * 결과를 기다리지 않고 실패는 무시한다. 우리 서버의 로그아웃과는 무관하다. 테스트는 이 인터페이스에 대역을 넣는다.
 */
interface KakaoSignOut {
    fun signOut()

    /**
     * 카카오 계정과 앱의 연결을 끊는다. 탈퇴할 때 부른다(S15P31E101-286 플랜 7장 U4). 다시 가입하면 동의 화면이 처음부터 나온다.
     * 결과를 기다리지 않고 실패는 무시한다
     */
    fun unlink()
}

/** 카카오 SDK의 `UserApiClient.logout`. Activity가 필요 없다. 이 빌드에 카카오 키가 없으면 SDK가 초기화되지 않았으므로 부르지 않는다 */
class KakaoSdkSignOut
    @Inject
    constructor() : KakaoSignOut {
        override fun signOut() {
            if (!BuildConfig.KAKAO_CONFIGURED) return
            // 실패(이미 만료된 카카오 토큰, 연결 실패)는 회원에게 알릴 일이 아니므로 무시한다
            UserApiClient.instance.logout { }
        }

        override fun unlink() {
            if (!BuildConfig.KAKAO_CONFIGURED) return
            // 카카오 토큰이 이미 만료됐거나 연결이 끊겨도 탈퇴는 이미 끝났으므로 무시한다
            UserApiClient.instance.unlink { }
        }
    }
