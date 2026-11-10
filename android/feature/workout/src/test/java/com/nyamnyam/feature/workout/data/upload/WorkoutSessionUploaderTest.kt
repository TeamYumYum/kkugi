package com.nyamnyam.feature.workout.data.upload

import com.nyamnyam.core.database.WorkoutSessionDao
import com.nyamnyam.core.network.NetworkJson
import com.nyamnyam.core.network.generated.model.ApiResponseWorkoutSessionUploadResponse
import com.nyamnyam.core.network.generated.model.WorkoutSessionUploadRequest
import com.nyamnyam.core.network.networkConverterFactory
import com.nyamnyam.core.network.service.WorkoutService
import com.nyamnyam.feature.workout.data.DefaultWorkoutSessionRepository
import com.nyamnyam.feature.workout.data.FakeRecordWorkoutService
import com.nyamnyam.feature.workout.data.FakeWorkoutSessionDao
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.SessionExercise
import com.nyamnyam.feature.workout.data.model.SessionSet
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.SetValues
import com.nyamnyam.feature.workout.data.model.WeightType
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState.NEEDS_ATTENTION
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState.PENDING_UPLOAD
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState.SAVED
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState.UPLOADING
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.create
import java.io.IOException
import java.time.Instant
import java.util.UUID

/** 플랜 S15P31E101-100 T1-T13, T21-T23(리뷰 A·B·C), 플랜 S15P31E101-341 T1-T4(거절 코드). 실제 Repository와 메모리 DAO 위에서 서버 응답만 바꾼다 */
class WorkoutSessionUploaderTest {
    private val dao = FakeWorkoutSessionDao()
    private var memberId: Long? = 1
    private val repository = DefaultWorkoutSessionRepository(dao, FakeRecordWorkoutService()) { memberId }
    private val service = FakeUploadService()
    private val uploader = WorkoutSessionUploader(repository, { memberId }, service)

    @Test
    fun `업로드가_성공하면_응답의_새_기록과_새_뱃지를_남긴다`() =
        runTest {
            val id = finished(0)
            val response = resultResponse(id)
            val data = checkNotNull(response.data)
            service.respond = { Response.success(200, response) }

            assertEquals(UploadRun.DONE, uploader.uploadPending())

            val row = dao.rows.getValue(id)
            assertEquals(SAVED.name, row.state)
            assertEquals(NetworkJson.encodeToString(data.newRecords), row.newRecords)
            assertEquals(NetworkJson.encodeToString(data.newBadges), row.newBadges)
        }

    @Test
    fun `같은_기록을_다시_보내_빈_목록을_받아도_먼저_남긴_값을_지우지_않는다`() =
        runTest {
            val id = finished(0)
            service.respond = { Response.success(200, resultResponse(id)) }
            uploader.uploadPending()
            val first = dao.rows.getValue(id)
            repository.setUploadState(id, PENDING_UPLOAD)
            service.respond = { FakeUploadService.ok(it.clientUuid, 200) }

            assertEquals(UploadRun.DONE, uploader.uploadPending())

            assertEquals(first, dao.rows.getValue(id))
            assertEquals(listOf(id, id), service.requests.map { it.clientUuid.toString() })
        }

    @Test
    fun `전송이_실패하면_결과를_남기지_않는다`() =
        runTest {
            val id = finished(0)
            service.respond = { FakeUploadService.failure(503, "INTERNAL_ERROR") }

            assertEquals(UploadRun.RETRY, uploader.uploadPending())

            val row = dao.rows.getValue(id)
            assertEquals(PENDING_UPLOAD.name, row.state)
            assertNull(row.newRecords)
            assertNull(row.newBadges)
        }

    @Test
    fun `확인_필요가_되면_결과를_남기지_않는다`() =
        runTest {
            val id = finished(0)
            service.respond = { FakeUploadService.failure(409, "WORKOUT_SESSION_CONTENT_CONFLICT") }

            assertEquals(UploadRun.DONE, uploader.uploadPending())

            val row = dao.rows.getValue(id)
            assertEquals(NEEDS_ATTENTION.name, row.state)
            assertNull(row.newRecords)
            assertNull(row.newBadges)
        }

    private fun resultResponse(id: String): ApiResponseWorkoutSessionUploadResponse =
        NetworkJson.decodeFromString(
            """{"success":true,"data":{"id":1,"clientUuid":"$id","totalVolumeKg":600,
                "newRecords":[{"exerciseId":42,"exerciseName":"벤치프레스","reps":10,"weightKg":60.25}],
                "newBadges":[{"code":"FIRST_WORKOUT","name":"첫 운동","description":"첫 운동 기록",
                "category":"WORKOUT","conditionKind":"FIRST_RECORD","threshold":1,"earnedAt":"2026-11-10T10:00:00+09:00"}]},
                "error":null}""",
        )

    @Test
    fun createdMarksSaved() =
        runTest {
            val id = finished(0)

            assertEquals(UploadRun.DONE, uploader.uploadPending())

            assertEquals(SAVED, state(id))
            assertEquals(1, service.requests.size)
        }

    @Test
    fun replayMarksSaved() =
        runTest {
            val id = finished(0)
            service.respond = { FakeUploadService.ok(it.clientUuid, 200) }

            assertEquals(UploadRun.DONE, uploader.uploadPending())

            assertEquals(SAVED, state(id))
        }

    @Test
    fun lostResponseResendsWithoutDuplicate() =
        runTest {
            val id = finished(0)
            service.respond = {
                service.store(it)
                throw IOException("응답 유실")
            }

            assertEquals(UploadRun.RETRY, uploader.uploadPending())
            assertEquals(PENDING_UPLOAD, state(id))

            service.respond = { service.store(it) }
            assertEquals(UploadRun.DONE, uploader.uploadPending())

            assertEquals(SAVED, state(id))
            assertEquals(2, service.requests.size)
            assertEquals(
                1,
                service.requests
                    .map { it.clientUuid }
                    .distinct()
                    .size,
            )
            assertEquals(1, service.saved.size)
        }

    @Test
    fun transientErrorsKeepPendingAndRetry() =
        runTest {
            val responders: List<suspend (WorkoutSessionUploadRequest) -> Response<ApiResponseWorkoutSessionUploadResponse>> =
                listOf<
                    suspend (
                        WorkoutSessionUploadRequest,
                    ) -> Response<ApiResponseWorkoutSessionUploadResponse>,
                >({ throw IOException("연결 실패") }) +
                    listOf(429, 500, 502, 503, 504).map { status -> { FakeUploadService.failure(status, "INTERNAL_ERROR") } }
            for (responder in responders) {
                dao.rows.clear()
                service.requests.clear()
                val first = finished(0)
                val second = finished(1)
                service.respond = responder

                assertEquals(UploadRun.RETRY, uploader.uploadPending())

                assertEquals(PENDING_UPLOAD, state(first))
                assertEquals(null, rejectCode(first))
                assertEquals(PENDING_UPLOAD, state(second))
                assertEquals(1, service.requests.size)
            }
        }

    @Test
    fun validationAndConflictStopAsNeedsAttention() =
        runTest {
            val rejections =
                listOf(
                    400 to "INVALID_INPUT",
                    409 to "WORKOUT_SESSION_CONTENT_CONFLICT",
                    409 to "WORKOUT_SESSION_DELETED",
                    409 to "WORKOUT_SESSION_CLIENT_UUID_CONFLICT",
                    409 to "WORKOUT_SCHEDULE_ALREADY_COMPLETED",
                )
            for ((status, code) in rejections) {
                dao.rows.clear()
                val rejected = finished(0)
                val next = finished(1)
                service.respond =
                    { if (it.clientUuid.toString() == rejected) FakeUploadService.failure(status, code) else service.store(it) }

                assertEquals(UploadRun.DONE, uploader.uploadPending())

                assertEquals(code, NEEDS_ATTENTION, state(rejected))
                assertEquals(code, code, rejectCode(rejected))
                assertEquals(code, SAVED, state(next))
                assertEquals(code, null, rejectCode(next))
            }
        }

    /** 플랜 S15P31E101-341 리뷰 A. 형식이 다르거나 64자를 넘는 코드는 UNKNOWN으로 저장하고 다음 기록을 계속 보낸다 */
    @Test
    fun malformedRejectCodeIsStoredAsUnknown() =
        runTest {
            for (code in listOf("A".repeat(65), "invalid-code", "")) {
                dao.rows.clear()
                val rejected = finished(0)
                val next = finished(1)
                service.respond =
                    { if (it.clientUuid.toString() == rejected) FakeUploadService.failure(400, code) else service.store(it) }

                assertEquals(UploadRun.DONE, uploader.uploadPending())

                assertEquals(code, NEEDS_ATTENTION, state(rejected))
                assertEquals(code, "UNKNOWN", rejectCode(rejected))
                assertEquals(code, SAVED, state(next))
            }
            dao.rows.clear()
            val longest = finished(0)
            service.respond = { FakeUploadService.failure(400, "A".repeat(64)) }
            uploader.uploadPending()
            assertEquals("A".repeat(64), rejectCode(longest))
        }

    /** 플랜 S15P31E101-357 T3. 오류 필드 타입이 계약과 달라도 공통 파서가 UNKNOWN으로 바꿔 다음 기록을 계속 보낸다 */
    @Test
    fun nonStringErrorFieldsAreStoredAsUnknown() =
        runTest {
            // code가 문자열이면 message 타입과 관계없이 서버 코드를 남긴다
            val errors =
                listOf(
                    Triple(400, """{"code":{},"message":"실패"}""", "UNKNOWN"),
                    Triple(409, """{"code":"WORKOUT_SESSION_DELETED","message":{}}""", "WORKOUT_SESSION_DELETED"),
                    Triple(409, """{"code":["CONFLICT"],"message":[]}""", "UNKNOWN"),
                )
            for ((status, error, code) in errors) {
                dao.rows.clear()
                val rejected = finished(0)
                val next = finished(1)
                val body = """{"success":false,"data":null,"error":$error}""".toResponseBody("application/json".toMediaType())
                service.respond =
                    { if (it.clientUuid.toString() == rejected) Response.error(status, body) else service.store(it) }

                assertEquals(error, UploadRun.DONE, uploader.uploadPending())

                assertEquals(error, NEEDS_ATTENTION, state(rejected))
                assertEquals(error, code, rejectCode(rejected))
                assertEquals(error, SAVED, state(next))
            }
        }

    @Test
    fun needsAttentionIsNotResent() =
        runTest {
            val id = finished(0)
            repository.setUploadState(id, NEEDS_ATTENTION)

            assertEquals(UploadRun.DONE, uploader.uploadPending())

            assertTrue(service.requests.isEmpty())
            assertEquals(NEEDS_ATTENTION, state(id))
        }

    @Test
    fun authFailureStopsAndKeepsPending() =
        runTest {
            for ((status, code) in listOf(401 to "UNAUTHORIZED", 403 to "MEMBER_NOT_ONBOARDED")) {
                dao.rows.clear()
                service.requests.clear()
                val first = finished(0)
                val second = finished(1)
                service.respond = { FakeUploadService.failure(status, code) }

                assertEquals(UploadRun.STOPPED, uploader.uploadPending())

                assertEquals(PENDING_UPLOAD, state(first))
                assertEquals(null, rejectCode(first))
                assertEquals(PENDING_UPLOAD, state(second))
                assertEquals(1, service.requests.size)
            }
        }

    @Test
    fun leftoverUploadingIsResent() =
        runTest {
            val id = finished(0)
            service.store(repository.getUnsentSessions().single().toUploadRequest())
            // 보내는 중에 프로세스가 죽어 전송 중으로 남은 행
            repository.setUploadState(id, UPLOADING)

            assertEquals(UploadRun.DONE, uploader.uploadPending())

            assertEquals(SAVED, state(id))
            assertEquals(1, service.saved.size)
        }

    @Test
    fun sendsNothingWhenSignedOut() =
        runTest {
            val id = finished(0)
            memberId = null

            assertEquals(UploadRun.DONE, uploader.uploadPending())

            assertTrue(service.requests.isEmpty())
            assertEquals(PENDING_UPLOAD.name, dao.rows.getValue(id).state)
        }

    @Test
    fun otherMembersSessionsAreNotSent() =
        runTest {
            val first = finished(0)
            memberId = 2
            val second = finished(1)

            assertEquals(UploadRun.DONE, uploader.uploadPending())

            assertEquals(listOf(second), service.requests.map { it.clientUuid.toString() })
            assertEquals(PENDING_UPLOAD.name, dao.rows.getValue(first).state)
            assertEquals(SAVED.name, dao.rows.getValue(second).state)
        }

    @Test
    fun stopsWhenMemberChangesMidRun() =
        runTest {
            val first = finished(0)
            val second = finished(1)
            service.respond = {
                memberId = 2
                service.store(it)
            }

            assertEquals(UploadRun.DONE, uploader.uploadPending())

            assertEquals(listOf(first), service.requests.map { it.clientUuid.toString() })
            assertEquals(PENDING_UPLOAD.name, dao.rows.getValue(second).state)
        }

    @Test
    fun picksUpSessionFinishedDuringRun() =
        runTest {
            val first = finished(0)
            var later: String? = null
            service.respond = {
                if (later == null) later = finished(1)
                service.store(it)
            }

            assertEquals(UploadRun.DONE, uploader.uploadPending())

            assertEquals(SAVED, state(first))
            assertEquals(SAVED, state(later!!))
        }

    @Test
    fun unconvertibleSessionNeedsAttention() =
        runTest {
            val broken = finished(0, clientId = "not-a-uuid")
            val next = finished(1)

            assertEquals(UploadRun.DONE, uploader.uploadPending())

            assertEquals(NEEDS_ATTENTION, state(broken))
            assertEquals(null, rejectCode(broken))
            assertEquals(SAVED, state(next))
            assertEquals(1, service.requests.size)
        }

    @Test
    fun doesNotSendWhenMemberChangesBeforeRequest() =
        runTest {
            val id = finished(0)
            // 전송 중 기록을 기다리는 사이 계정이 바뀐다(리뷰 A)
            val switching =
                object : WorkoutSessionDao by dao {
                    override suspend fun updateUploadState(
                        memberId: Long,
                        clientId: String,
                        state: String,
                        rejectCode: String?,
                    ) {
                        dao.updateUploadState(memberId, clientId, state, rejectCode)
                        if (state == UPLOADING.name) this@WorkoutSessionUploaderTest.memberId = 2
                    }
                }
            val uploader =
                WorkoutSessionUploader(
                    DefaultWorkoutSessionRepository(switching, FakeRecordWorkoutService()) { memberId },
                    { memberId },
                    service,
                )

            assertEquals(UploadRun.DONE, uploader.uploadPending())

            assertTrue(service.requests.isEmpty())
            assertEquals(UPLOADING.name, dao.rows.getValue(id).state)
        }

    @Test
    fun unreadableSavedResponseRetries() =
        runTest {
            // 실제 Retrofit과 NetworkJson으로 201 본문의 잘못된 UUID를 읽는다(리뷰 B)
            val client =
                OkHttpClient
                    .Builder()
                    .addInterceptor { chain ->
                        okhttp3.Response
                            .Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(201)
                            .message("Created")
                            .body(
                                """{"success":true,"data":{"id":1,"clientUuid":"not-a-uuid"},"error":null}"""
                                    .toResponseBody("application/json".toMediaType()),
                            ).build()
                    }.build()
            val realService =
                Retrofit
                    .Builder()
                    .baseUrl("http://localhost/")
                    .client(client)
                    .addConverterFactory(networkConverterFactory())
                    .build()
                    .create<WorkoutService>()
            val id = finished(0)

            assertEquals(UploadRun.RETRY, WorkoutSessionUploader(repository, { memberId }, realService).uploadPending())

            assertEquals(PENDING_UPLOAD, state(id))
        }

    @Test
    fun emptySuccessResponseRetries() =
        runTest {
            // 성공 상태인데 본문이나 data가 비었다(리뷰 C)
            val empty =
                NetworkJson.decodeFromString<ApiResponseWorkoutSessionUploadResponse>(
                    """{"success":true,"data":null,"error":null}""",
                )
            val noBody: ApiResponseWorkoutSessionUploadResponse? = null
            for (response in listOf(Response.success(201, noBody), Response.success(200, noBody), Response.success(201, empty))) {
                dao.rows.clear()
                service.saved.clear()
                val id = finished(0)
                service.respond = {
                    service.store(it)
                    response
                }

                assertEquals(UploadRun.RETRY, uploader.uploadPending())
                assertEquals(PENDING_UPLOAD, state(id))

                service.respond = { service.store(it) }
                assertEquals(UploadRun.DONE, uploader.uploadPending())
                assertEquals(SAVED, state(id))
                assertEquals(1, service.saved.size)
            }
        }

    /** 현재 회원으로 운동을 시작하고 바로 끝낸 세션. [order]가 클수록 늦게 시작해 뒤에 보낸다 */
    private suspend fun finished(
        order: Long,
        clientId: String = UUID.randomUUID().toString(),
    ): String {
        val startedAt = START.plusSeconds(order * 3600)
        assertTrue(repository.start(session(clientId, startedAt)))
        repository.finish(clientId, startedAt.plusSeconds(600))
        return clientId
    }

    private fun state(clientId: String): WorkoutSessionState = WorkoutSessionState.valueOf(dao.rows.getValue(clientId).state)

    private fun rejectCode(clientId: String): String? = dao.rows.getValue(clientId).rejectCode

    private companion object {
        val START: Instant = Instant.parse("2026-10-20T01:00:00Z")

        fun session(
            clientId: String,
            startedAt: Instant,
        ) = WorkoutSession(
            clientId = clientId,
            startedAt = startedAt,
            source = null,
            startExercises = emptyList(),
            performedExercises =
                listOf(
                    SessionExercise(
                        sortOrder = 1,
                        originStartOrder = null,
                        exerciseId = 42,
                        exerciseName = "푸시업",
                        recordType = RecordType.REPS,
                        weightType = WeightType.NONE,
                        restSeconds = 60,
                        skipped = false,
                        sets =
                            listOf(
                                SessionSet(
                                    setNo = 1,
                                    originStartSetNo = null,
                                    target = SetValues(reps = 10),
                                    actual = SetValues(reps = 10),
                                    status = SetStatus.COMPLETED,
                                    completedAt = startedAt.plusSeconds(60),
                                ),
                            ),
                    ),
                ),
        )
    }
}
