package com.nyamnyam

import android.app.Application
import com.kakao.sdk.common.KakaoSdk
import dagger.hilt.android.HiltAndroidApp

/**
 * 폰 앱의 Hilt 루트(ADR-06). :wear는 따로 자기 루트를 둔다.
 * 카카오 로그인 SDK를 네이티브 앱 키로 초기화한다(S15P31E101-133). 키는 android/local.properties에서 오며, 없으면 초기화하지 않고
 * 로그인 화면이 버튼을 누를 때 안내한다.
 */
@HiltAndroidApp
class NyamApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.KAKAO_NATIVE_APP_KEY.isNotBlank()) {
            // SDK 로그는 켜지 않는다. 켜면 요청 헤더를 가리지 않고 남겨 카카오 액세스 토큰이 logcat에 나간다(Secret 규칙 2장).
            // 콘솔 설정 오류(키 해시 등)는 로그인 화면이 남기는 실패 원인 로그(태그 KkugiLogin)로 본다
            KakaoSdk.init(this, BuildConfig.KAKAO_NATIVE_APP_KEY)
        }
    }
}
