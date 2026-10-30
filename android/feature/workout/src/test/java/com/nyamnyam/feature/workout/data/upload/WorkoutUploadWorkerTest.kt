package com.nyamnyam.feature.workout.data.upload

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.impl.WorkManagerImpl
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import androidx.work.workDataOf
import com.nyamnyam.feature.workout.data.DefaultWorkoutSessionRepository
import com.nyamnyam.feature.workout.data.FakeRecordWorkoutService
import com.nyamnyam.feature.workout.data.FakeWorkoutSessionDao
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant
import java.util.UUID

/** 플랜 S15P31E101-100 T16-T18, T24(리뷰 D). 업로드 결과가 WorkManager 결과와 다음 재시도 예약으로 바뀌는지 본다 */
@RunWith(RobolectricTestRunner::class)
class WorkoutUploadWorkerTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val dao = FakeWorkoutSessionDao()
    private val repository = DefaultWorkoutSessionRepository(dao, FakeRecordWorkoutService()) { 1L }
    private val service = FakeUploadService()
    private val uploader = WorkoutSessionUploader(repository, { 1L }, service)

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration
                .Builder()
                .setExecutor(SynchronousExecutor())
                .setWorkerFactory(factory)
                .build(),
        )
    }

    /** 리뷰 D. 실행 중인 unique 작업 뒤에 재시도가 붙고, 그 작업이 다음에 실행되어 저장을 끝내는지 본다 */
    @Test
    fun retryChainsAfterRunningWorkAndSaves() =
        runTest {
            val id = finishSession()
            var calls = 0
            service.respond = { if (calls++ == 0) FakeUploadService.failure(503, "INTERNAL_ERROR") else service.store(it) }
            val driver = WorkManagerTestInitHelper.getTestDriver(context)!!

            WorkManagerUploadScheduler(context).requestUpload()
            val first = scheduled().single()
            driver.setAllConstraintsMet(first.id)
            val afterFirst =
                awaitScheduled { infos ->
                    infos.size == 2 &&
                        infos.any { it.id == first.id && it.state == WorkInfo.State.SUCCEEDED }
                }

            val next = afterFirst.single { it.id != first.id }
            assertEquals(WorkInfo.State.ENQUEUED, next.state)
            assertEquals(NetworkType.CONNECTED, next.constraints.requiredNetworkType)
            assertEquals(1, failuresOf(next))
            assertEquals("PENDING_UPLOAD", dao.rows.getValue(id).state)

            driver.setInitialDelayMet(next.id)
            driver.setAllConstraintsMet(next.id)
            awaitScheduled { infos -> infos.single { it.id == next.id }.state == WorkInfo.State.SUCCEEDED }

            assertEquals("SAVED", dao.rows.getValue(id).state)
            assertEquals(2, service.requests.size)
            assertEquals(1, service.saved.size)
        }

    @Test
    fun completedRunReturnsSuccess() =
        runTest {
            finishSession()

            assertEquals(ListenableWorker.Result.success(), worker().doWork())
            assertTrue(scheduled().isEmpty())
        }

    @Test
    fun stoppedRunReturnsFailure() =
        runTest {
            finishSession()
            service.respond = { FakeUploadService.failure(401, "UNAUTHORIZED") }

            assertEquals(ListenableWorker.Result.failure(), worker().doWork())
            assertTrue(scheduled().isEmpty())
        }

    @Test
    fun transientRunSchedulesNextAttempt() =
        runTest {
            finishSession()
            service.respond = { FakeUploadService.failure(503, "INTERNAL_ERROR") }

            assertEquals(ListenableWorker.Result.success(), worker(failures = 2).doWork())

            val next = scheduled().single()
            assertEquals(WorkInfo.State.ENQUEUED, next.state)
            assertEquals(NetworkType.CONNECTED, next.constraints.requiredNetworkType)
            assertTrue("대기 ${next.initialDelayMillis}", next.initialDelayMillis in 0 until 120_000L)
            assertEquals(3, failuresOf(next))
        }

    private val factory =
        object : WorkerFactory() {
            override fun createWorker(
                appContext: Context,
                workerClassName: String,
                workerParameters: WorkerParameters,
            ) = WorkoutUploadWorker(appContext, workerParameters, uploader)
        }

    private fun worker(failures: Int = 0): WorkoutUploadWorker =
        TestListenableWorkerBuilder<WorkoutUploadWorker>(context)
            .setInputData(workDataOf(WorkoutUploadWorker.KEY_FAILURES to failures))
            .setWorkerFactory(factory)
            .build()

    private fun failuresOf(work: WorkInfo): Int =
        WorkManagerImpl
            .getInstance(context)
            .workDatabase
            .workSpecDao()
            .getWorkSpec(work.id.toString())!!
            .input
            .getInt(WorkoutUploadWorker.KEY_FAILURES, -1)

    /** CoroutineWorker는 테스트 실행기 밖의 디스패처에서 끝나므로 상태가 맞을 때까지 기다린다 */
    private fun awaitScheduled(done: (List<WorkInfo>) -> Boolean): List<WorkInfo> {
        repeat(100) {
            val infos = scheduled()
            if (done(infos)) return infos
            Thread.sleep(50)
        }
        error("작업 상태가 기대와 다르다: ${scheduled().map { it.state }}")
    }

    private fun scheduled(): List<WorkInfo> =
        WorkManager.getInstance(context).getWorkInfosForUniqueWork(WorkoutUploadWorker.UNIQUE_NAME).get()

    private suspend fun finishSession(): String {
        val id = UUID.randomUUID().toString()
        val startedAt = Instant.parse("2026-10-20T01:00:00Z")
        repository.start(WorkoutSession(id, startedAt, source = null, startExercises = emptyList(), performedExercises = emptyList()))
        repository.finish(id, startedAt.plusSeconds(600))
        return id
    }
}
