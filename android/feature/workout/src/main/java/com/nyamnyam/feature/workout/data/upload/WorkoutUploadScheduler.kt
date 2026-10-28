package com.nyamnyam.feature.workout.data.upload

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.WorkManager
import com.nyamnyam.core.auth.AuthState
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/** 운동 기록 업로드 요청. 세션 종료(-99)가 `finish()` 다음에 부른다. ViewModel 테스트는 가짜 구현을 쓴다 */
interface WorkoutUploadScheduler {
    /** 업로드 작업을 예약한다. 이미 대기·실행 중이면 그 작업이 이어서 보낸다 */
    fun requestUpload()
}

/** WorkManager unique work(정책 KEEP)로 업로드를 예약한다(플랜 S15P31E101-100 2.3) */
class WorkManagerUploadScheduler
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : WorkoutUploadScheduler {
        // 앱 onCreate의 필드 주입보다 늦게 얻는다. WorkManager 초기화가 주입된 HiltWorkerFactory를 쓰기 때문이다
        private val workManager: WorkManager get() = WorkManager.getInstance(context)

        override fun requestUpload() {
            workManager.enqueueUniqueWork(
                WorkoutUploadWorker.UNIQUE_NAME,
                ExistingWorkPolicy.KEEP,
                uploadWork(failures = 0, delayMillis = 0),
            )
        }

        /**
         * 로그인 상태를 따른다. 로그인(앱 시작 때 저장된 토큰 확인 포함)이면 예약해 앱 시작·재로그인 트리거를 겸하고,
         * 로그아웃·만료면 전송 중인 요청까지 취소한다. 로그아웃이 다른 계정의 로그인보다 먼저이므로 이전 회원의 요청이
         * 새 회원의 토큰으로 재발급·재전송되지 않는다(플랜 2.6). 앱이 프로세스 동안 한 번 부르며 돌아오지 않는다
         */
        suspend fun followAuthState(state: Flow<AuthState>) {
            state.collect {
                when (it) {
                    AuthState.SignedIn -> requestUpload()
                    is AuthState.SignedOut -> workManager.cancelUniqueWork(WorkoutUploadWorker.UNIQUE_NAME)
                    AuthState.Unknown -> Unit
                }
            }
        }
    }
