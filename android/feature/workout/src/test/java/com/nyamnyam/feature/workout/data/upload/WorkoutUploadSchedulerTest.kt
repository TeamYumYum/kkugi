package com.nyamnyam.feature.workout.data.upload

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.nyamnyam.core.auth.AuthState
import com.nyamnyam.core.auth.SignOutReason
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** 플랜 S15P31E101-100 T19-T20. 연결 제약 때문에 테스트 WorkManager는 작업을 실행하지 않고 대기로 둔다 */
@RunWith(RobolectricTestRunner::class)
class WorkoutUploadSchedulerTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scheduler = WorkManagerUploadScheduler(context)

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context, Configuration.Builder().setExecutor(SynchronousExecutor()).build())
    }

    @Test
    fun requestUploadKeepsSingleWork() {
        scheduler.requestUpload()
        scheduler.requestUpload()

        val work = scheduled().single()
        assertEquals(WorkInfo.State.ENQUEUED, work.state)
        assertEquals(NetworkType.CONNECTED, work.constraints.requiredNetworkType)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun signInEnqueuesAndSignOutCancels() =
        runTest {
            val state = MutableStateFlow<AuthState>(AuthState.Unknown)
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { scheduler.followAuthState(state) }
            assertTrue(scheduled().isEmpty())

            state.value = AuthState.SignedIn
            assertEquals(WorkInfo.State.ENQUEUED, scheduled().single().state)

            state.value = AuthState.SignedOut(SignOutReason.LOGGED_OUT)
            assertEquals(WorkInfo.State.CANCELLED, scheduled().single().state)
        }

    private fun scheduled(): List<WorkInfo> =
        WorkManager.getInstance(context).getWorkInfosForUniqueWork(WorkoutUploadWorker.UNIQUE_NAME).get()
}
