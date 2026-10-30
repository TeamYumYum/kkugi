package com.nyamnyam

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.kakao.sdk.common.KakaoSdk
import com.nyamnyam.core.auth.AuthSession
import com.nyamnyam.core.push.PushDeviceSync
import com.nyamnyam.feature.workout.data.upload.WorkManagerUploadScheduler
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 폰 앱의 Hilt 루트(ADR-06). :wear는 따로 자기 루트를 둔다.
 * 카카오 로그인 SDK를 네이티브 앱 키로 초기화한다(S15P31E101-133). 키는 android/local.properties에서 오며, 없으면 초기화하지 않고
 * 로그인 화면이 버튼을 누를 때 안내한다.
 * WorkManager는 기본 초기화를 매니페스트에서 빼고 여기서 [HiltWorkerFactory]로 만든다(ADR-0006). 운동 기록 업로드는
 * 로그인 상태를 따라 예약·취소한다(S15P31E101-100).
 */
@HiltAndroidApp
class NyamApplication :
    Application(),
    Configuration.Provider {
    @Inject lateinit var workerFactory: HiltWorkerFactory

    @Inject lateinit var authSession: AuthSession

    @Inject lateinit var workoutUploadScheduler: WorkManagerUploadScheduler

    @Inject lateinit var pushDeviceSync: PushDeviceSync

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        // 프로세스 동안 로그인 상태를 따른다. 프로세스가 끝나면 함께 끝난다
        MainScope().launch { workoutUploadScheduler.followAuthState(authSession.state) }
        // 로그인 상태가 되면(앱 재실행·세션 복구 포함) 알림 기기를 다시 등록해 서버와 맞춘다(S15P31E101-363 D5)
        MainScope().launch { pushDeviceSync.followAuthState(authSession.state) }
        if (BuildConfig.KAKAO_NATIVE_APP_KEY.isNotBlank()) {
            // SDK 로그는 켜지 않는다. 켜면 요청 헤더를 가리지 않고 남겨 카카오 액세스 토큰이 logcat에 나간다(Secret 규칙 2장).
            // 콘솔 설정 오류(키 해시 등)는 로그인 화면이 남기는 실패 원인 로그(태그 KkugiLogin)로 본다
            KakaoSdk.init(this, BuildConfig.KAKAO_NATIVE_APP_KEY)
        }
    }
}
