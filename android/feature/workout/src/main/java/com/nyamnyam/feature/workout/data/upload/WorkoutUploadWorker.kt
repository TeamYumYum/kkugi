package com.nyamnyam.feature.workout.data.upload

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

/**
 * 종료한 운동 기록을 올리는 백그라운드 작업(ADR-0006 `HiltWorkerFactory`, 플랜 S15P31E101-100 2.2-2.5).
 * 일시 오류에는 `Result.retry()` 대신 같은 이름 뒤에 다음 작업을 붙인다. WorkManager 백오프는 지터가 없고 상한이 5시간이라
 * API 규약 7장(기준 30초, 상한 30분, full jitter)과 맞지 않기 때문이다.
 */
@HiltWorker
class WorkoutUploadWorker
    @AssistedInject
    constructor(
        @Assisted context: Context,
        @Assisted params: WorkerParameters,
        private val uploader: WorkoutSessionUploader,
    ) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result =
            when (uploader.uploadPending()) {
                UploadRun.DONE -> Result.success()
                UploadRun.STOPPED -> Result.failure()
                UploadRun.RETRY -> {
                    val failures = inputData.getInt(KEY_FAILURES, 0) + 1
                    WorkManager
                        .getInstance(applicationContext)
                        .enqueueUniqueWork(
                            UNIQUE_NAME,
                            ExistingWorkPolicy.APPEND_OR_REPLACE,
                            uploadWork(failures, uploadRetryDelayMillis(failures)),
                        )
                    Result.success()
                }
            }

        companion object {
            /** 업로드 작업은 이 이름으로 하나만 돈다. 두 실행이 같은 기록을 동시에 보내지 않는다 */
            const val UNIQUE_NAME = "workout-session-upload"

            /** 지금까지 연속한 일시 오류 수. 트리거로 만든 작업은 0이다 */
            const val KEY_FAILURES = "failures"
        }
    }

/** 연결이 있을 때만 실행하는 업로드 작업. 연결이 없으면 WorkManager가 복구를 기다린다(네트워크 복구 트리거) */
internal fun uploadWork(
    failures: Int,
    delayMillis: Long,
): OneTimeWorkRequest =
    OneTimeWorkRequestBuilder<WorkoutUploadWorker>()
        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
        .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
        .setInputData(workDataOf(WorkoutUploadWorker.KEY_FAILURES to failures))
        .build()
