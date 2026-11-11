package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.database.ExerciseCatalogDao
import com.nyamnyam.core.database.ExerciseCatalogEntity
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.NetworkJson
import com.nyamnyam.core.network.generated.model.ApiResponseExercisePageResponse
import com.nyamnyam.core.network.generated.model.ApiResponsePersonalRecordListResponse
import com.nyamnyam.core.network.generated.model.RoutineRecommendationSaveRequest
import com.nyamnyam.core.network.generated.model.RoutineSaveRequest
import com.nyamnyam.core.network.generated.model.WorkoutScheduleCreateRequest
import com.nyamnyam.core.network.generated.model.WorkoutScheduleMoveRequest
import com.nyamnyam.core.network.generated.model.WorkoutSessionUploadRequest
import com.nyamnyam.core.network.service.WorkoutService
import com.nyamnyam.feature.workout.data.model.BodyPart
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import retrofit2.Response
import java.io.IOException

/**
 * 플랜 S15P31E101-111의 인수 테스트 T1-T10. 전체 수신 뒤에만 사본을 바꾸는지, 오프라인 검색이 서버 검색 규칙과 같은지 본다.
 * 서버 응답은 JSON 문자열을 [NetworkJson]으로 읽어 만들고, DAO는 메모리 목록으로 대신한다.
 */
class DefaultExerciseCatalogRepositoryTest {
    private val dao = FakeExerciseCatalogDao()

    @Test
    fun refreshStoresAllPagesInServerOrder() =
        runTest {
            val all = (1..262).map { item(id = it.toLong(), nameKo = "운동%03d".format(it)) }
            val service = FakeWorkoutService(pagesOf(all, total = 262))

            DefaultExerciseCatalogRepository(service, dao).refreshCatalog()

            assertEquals(listOf(0 to 100, 1 to 100, 2 to 100), service.requests)
            assertEquals((1..262).map { it.toLong() }, dao.rows.map { it.id })
            assertEquals((0 until 262).toList(), dao.rows.map { it.sortOrder })
            assertTrue(DefaultExerciseCatalogRepository(service, dao).hasCatalog())
        }

    @Test
    fun pageFailureKeepsExistingCopy() =
        runTest {
            dao.rows = existing
            val pages = pagesOf((1..150).map { item(id = it.toLong()) }, total = 150)
            val service = FakeWorkoutService(listOf(pages[0], { throw IOException("끊김") }))

            val e = expectApiException { DefaultExerciseCatalogRepository(service, dao).refreshCatalog() }

            assertEquals(ApiException.NETWORK, e.code)
            assertEquals(existing, dao.rows)
            assertEquals(0, dao.replaceCount)
        }

    @Test
    fun unknownEnumKeepsExistingCopy() =
        runTest {
            dao.rows = existing
            val second = page(listOf(item(id = 101, bodyPart = "NECK")), page = 1, total = 101)
            val service = FakeWorkoutService(listOf(pagesOf((1..100).map { item(id = it.toLong()) }, total = 101)[0], second))

            val e = expectApiException { DefaultExerciseCatalogRepository(service, dao).refreshCatalog() }

            assertEquals(ApiException.UNKNOWN, e.code)
            assertEquals(existing, dao.rows)
        }

    @Test
    fun inconsistentPagesKeepExistingCopy() =
        runTest {
            val first = (1..100).map { item(id = it.toLong()) }
            val cases =
                mapOf(
                    "전체 수가 바뀜" to listOf(page(first, page = 0, total = 150), page(listOf(item(id = 101)), page = 1, total = 101)),
                    "목표 전에 빈 쪽" to listOf(page(first, page = 0, total = 150), page(emptyList(), page = 1, total = 150)),
                    "ID 중복" to listOf(page(first, page = 0, total = 101), page(listOf(item(id = 1)), page = 1, total = 101)),
                    "전체 수보다 많음" to
                        listOf(page(first, page = 0, total = 101), page(listOf(item(id = 101), item(id = 102)), page = 1, total = 101)),
                    "전체 0개" to listOf(page(emptyList(), page = 0, total = 0)),
                )
            for ((name, pages) in cases) {
                dao.rows = existing

                val e = expectApiException { DefaultExerciseCatalogRepository(FakeWorkoutService(pages), dao).refreshCatalog() }

                assertEquals(name, ApiException.UNKNOWN, e.code)
                assertEquals(name, existing, dao.rows)
            }
            assertEquals(0, dao.replaceCount)
        }

    @Test
    fun serverErrorKeepsExistingCopy() =
        runTest {
            dao.rows = existing
            val forbidden: suspend () -> Response<ApiResponseExercisePageResponse> = {
                Response.error(
                    403,
                    """{"success":false,"data":null,"error":{"code":"MEMBER_NOT_ONBOARDED","message":"온보딩 전"}}"""
                        .toResponseBody("application/json".toMediaType()),
                )
            }

            val e = expectApiException { DefaultExerciseCatalogRepository(FakeWorkoutService(listOf(forbidden)), dao).refreshCatalog() }

            assertEquals("MEMBER_NOT_ONBOARDED", e.code)
            assertEquals(existing, dao.rows)
        }

    @Test
    fun searchWithoutFilterReturnsServerOrder() =
        runTest {
            // 코드 포인트 순서(대문자 < 소문자 < 한글)와 다른 서버 순서를 그대로 지키는지 본다
            val serverOrder =
                listOf(
                    item(id = 3, nameKo = "가슴 운동"),
                    item(id = 1, nameKo = "ez바 컬"),
                    item(id = 2, nameKo = "EZ바 프리처 컬"),
                )
            DefaultExerciseCatalogRepository(FakeWorkoutService(pagesOf(serverOrder, total = 3)), dao).refreshCatalog()

            val result = DefaultExerciseCatalogRepository(FakeWorkoutService(emptyList()), dao).searchExercises("", null)

            assertEquals(listOf(3L, 1L, 2L), result.map { it.id })
        }

    @Test
    fun searchMatchesKoreanAndEnglishPartially() =
        runTest {
            val repository = storedCatalog()

            val byKorean = repository.searchExercises("벤치", null).map { it.id }
            val byUpperEnglish = repository.searchExercises("BENCH", null).map { it.id }
            val byPaddedEnglish = repository.searchExercises("  bench  ", null).map { it.id }

            assertEquals(listOf(10L, 11L, 12L), byKorean)
            assertEquals(byKorean, byUpperEnglish)
            assertEquals(byKorean, byPaddedEnglish)
        }

    @Test
    fun searchCombinesBodyPartAndKeyword() =
        runTest {
            val repository = storedCatalog()

            assertEquals(listOf(10L, 11L), repository.searchExercises("프레스", BodyPart.CHEST).map { it.id })
            assertEquals(listOf(10L, 11L, 13L), repository.searchExercises("", BodyPart.CHEST).map { it.id })
        }

    @Test
    fun searchTreatsWildcardsLiterally() =
        runTest {
            val repository = storedCatalog()

            assertTrue(repository.searchExercises("%", null).isEmpty())
            assertTrue(repository.searchExercises("_", null).isEmpty())
        }

    /** 플랜 S15P31E101-265의 T1. 그림 URL은 받은 그대로 사본에 두고, 검색 결과에는 시작 자세만 싣는다 */
    @Test
    fun refreshStoresImageUrls() =
        runTest {
            val base = "https://kkugi-storage.s3.ap-northeast-2.amazonaws.com/exercise-images/"
            val catalog =
                listOf(
                    item(id = 42, startImageUrl = base + "0042-relaxation.png", endImageUrl = base + "0042-tension.png"),
                    item(id = 3),
                )
            val repository = DefaultExerciseCatalogRepository(FakeWorkoutService(pagesOf(catalog, total = 2)), dao)

            repository.refreshCatalog()

            assertEquals(listOf(base + "0042-relaxation.png", null), dao.rows.map { it.startImageUrl })
            assertEquals(listOf(base + "0042-tension.png", null), dao.rows.map { it.endImageUrl })
            assertEquals(listOf(base + "0042-relaxation.png", null), repository.searchExercises("", null).map { it.startImageUrl })
        }

    /** 플랜 S15P31E101-487의 T9. 계약에 더한 유산소 부위를 화면용 enum으로 저장하고 그 부위로 찾는다 */
    @Test
    fun mapsCardio() =
        runTest {
            val catalog = listOf(item(id = 9001, nameKo = "러닝머신", nameEn = "Treadmill", bodyPart = "CARDIO"), item(id = 42))
            val repository = DefaultExerciseCatalogRepository(FakeWorkoutService(pagesOf(catalog, total = 2)), dao)

            repository.refreshCatalog()

            assertEquals(listOf("CARDIO", "CHEST"), dao.rows.map { it.bodyPart })
            val cardio = repository.searchExercises("", BodyPart.CARDIO)
            assertEquals(listOf(9001L), cardio.map { it.id })
            assertEquals(BodyPart.CARDIO, cardio.single().bodyPart)
        }

    @Test
    fun beforeFirstReceiveHasNoCatalog() =
        runTest {
            val repository = DefaultExerciseCatalogRepository(FakeWorkoutService(emptyList()), dao)

            assertFalse(repository.hasCatalog())
            assertTrue(repository.searchExercises("", null).isEmpty())
        }

    /** 서버 이름순으로 받은 카탈로그. 12는 영어 이름에만 bench가 있고 한국어 이름에도 벤치가 있다 */
    private suspend fun storedCatalog(): DefaultExerciseCatalogRepository {
        val catalog =
            listOf(
                item(id = 10, nameKo = "바벨 벤치프레스", nameEn = "Bench Press: Barbell", bodyPart = "CHEST"),
                item(id = 11, nameKo = "인클라인 덤벨 벤치프레스", nameEn = "Incline Bench Press: Dumbbell", bodyPart = "CHEST"),
                item(id = 12, nameKo = "벤치 딥스", nameEn = "Bench Dip", bodyPart = "ARM"),
                item(id = 13, nameKo = "케이블 크로스오버", nameEn = "Cable Crossover", bodyPart = "CHEST"),
                item(id = 14, nameKo = "숄더 프레스: 머신", nameEn = "Shoulder Press: Machine", bodyPart = "SHOULDER"),
            )
        val repository = DefaultExerciseCatalogRepository(FakeWorkoutService(pagesOf(catalog, total = 5)), dao)
        repository.refreshCatalog()
        return repository
    }

    private val existing =
        listOf(
            ExerciseCatalogEntity(1, "기존 운동", "Old", "CHEST", "BARBELL", "WEIGHT_REPS", "EXTERNAL", 0),
            ExerciseCatalogEntity(2, "기존 운동 2", "Old 2", "BACK", "CABLE", "WEIGHT_REPS", "EXTERNAL", 1),
            ExerciseCatalogEntity(3, "기존 운동 3", "Old 3", "CORE", "BODYWEIGHT", "DURATION", "NONE", 2),
        )

    private fun item(
        id: Long,
        nameKo: String = "운동$id",
        nameEn: String = "Exercise $id",
        bodyPart: String = "CHEST",
        startImageUrl: String? = null,
        endImageUrl: String? = null,
    ) = """{"id":$id,"nameKo":"$nameKo","nameEn":"$nameEn","bodyPart":"$bodyPart",""" +
        """"equipment":"BARBELL","recordType":"WEIGHT_REPS","weightType":"EXTERNAL",""" +
        """"startImageUrl":${startImageUrl?.let { "\"$it\"" }},"endImageUrl":${endImageUrl?.let { "\"$it\"" }}}"""

    /** 서버 응답 하나. 읽기는 호출 때 하므로 계약에 없는 값은 `apiCall` 안에서 실패한다 */
    private fun page(
        items: List<String>,
        page: Int,
        total: Long,
    ): suspend () -> Response<ApiResponseExercisePageResponse> =
        {
            val body =
                """{"success":true,"data":{"items":[${items.joinToString(",")}],"page":$page,"size":100,""" +
                    """"totalElements":$total},"error":null}"""
            Response.success(NetworkJson.decodeFromString<ApiResponseExercisePageResponse>(body))
        }

    private fun pagesOf(
        all: List<String>,
        total: Long,
    ) = all.chunked(100).mapIndexed { index, items -> page(items, page = index, total = total) }

    private suspend fun expectApiException(block: suspend () -> Unit): ApiException {
        try {
            block()
        } catch (e: ApiException) {
            return e
        }
        fail("ApiException이 나야 한다")
        error("unreachable")
    }

    /** 쪽 번호 순서대로 응답한다. 받은 (page, size)를 기록한다 */
    private class FakeWorkoutService(
        private val pages: List<suspend () -> Response<ApiResponseExercisePageResponse>>,
    ) : WorkoutService {
        val requests = mutableListOf<Pair<Int, Int>>()

        override suspend fun getPersonalRecords(exerciseId: Long): retrofit2.Response<ApiResponsePersonalRecordListResponse> =
            error("사용하지 않는 조회")

        override suspend fun search(
            page: Int,
            size: Int,
        ): Response<ApiResponseExercisePageResponse> {
            requests += page to size
            return pages[page]()
        }

        // 루틴 API(S15P31E101-114)는 이 테스트의 대상이 아니다. 부르면 테스트가 실패한다
        override suspend fun listRoutines() = error("카탈로그 테스트는 루틴 API를 부르지 않는다")

        override suspend fun getRoutine(routineId: Long) = error("카탈로그 테스트는 루틴 API를 부르지 않는다")

        override suspend fun createRoutine(body: RoutineSaveRequest) = error("카탈로그 테스트는 루틴 API를 부르지 않는다")

        override suspend fun replaceRoutine(
            routineId: Long,
            body: RoutineSaveRequest,
        ) = error("카탈로그 테스트는 루틴 API를 부르지 않는다")

        override suspend fun deleteRoutine(routineId: Long) = error("카탈로그 테스트는 루틴 API를 부르지 않는다")

        override suspend fun uploadSession(body: WorkoutSessionUploadRequest) = error("카탈로그 테스트는 기록을 올리지 않는다")

        override suspend fun listSessions(
            from: String,
            to: String,
        ) = error("카탈로그 테스트는 기록을 읽지 않는다")

        override suspend fun getSession(sessionId: Long) = error("카탈로그 테스트는 기록을 읽지 않는다")

        override suspend fun listSchedules(
            from: String,
            to: String,
        ) = error("카탈로그 테스트는 일정 API를 부르지 않는다")

        override suspend fun createSchedule(body: WorkoutScheduleCreateRequest) = error("카탈로그 테스트는 일정 API를 부르지 않는다")

        override suspend fun moveSchedule(
            scheduleId: Long,
            body: WorkoutScheduleMoveRequest,
        ) = error("카탈로그 테스트는 일정 API를 부르지 않는다")

        override suspend fun deleteSchedule(scheduleId: Long) = error("카탈로그 테스트는 일정 API를 부르지 않는다")

        override suspend fun previewRoutineRecommendation(
            timesPerWeek: Int,
            style: String,
        ) = error("카탈로그 테스트는 추천 API를 부르지 않는다")

        override suspend fun saveRecommendedRoutines(body: RoutineRecommendationSaveRequest) = error("카탈로그 테스트는 추천 API를 부르지 않는다")
    }

    private class FakeExerciseCatalogDao : ExerciseCatalogDao {
        var rows: List<ExerciseCatalogEntity> = emptyList()
        var replaceCount = 0

        override suspend fun getAll() = rows.sortedBy { it.sortOrder }

        override suspend fun count() = rows.size

        override suspend fun replaceAll(exercises: List<ExerciseCatalogEntity>) {
            replaceCount++
            rows = exercises
        }

        override suspend fun deleteAll() {
            rows = emptyList()
        }

        override suspend fun insertAll(exercises: List<ExerciseCatalogEntity>) {
            rows = rows + exercises
        }
    }
}
