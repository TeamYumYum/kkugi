package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.database.ExerciseCatalogDao
import com.nyamnyam.core.database.ExerciseCatalogEntity
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.NetworkJson
import com.nyamnyam.core.network.apiCall
import com.nyamnyam.core.network.generated.model.ExercisePageResponse
import com.nyamnyam.core.network.generated.model.ExerciseResponse
import com.nyamnyam.core.network.service.WorkoutService
import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.Equipment
import com.nyamnyam.feature.workout.data.model.Exercise
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.WeightType
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import javax.inject.Inject

/**
 * [ExerciseCatalogRepository] 구현. 운동 목록 API(`GET /api/v1/exercises`)를 조건 없이 끝까지 받아 :core의 Room 사본을 바꾼다.
 *
 * 정렬은 다시 계산하지 않는다. 서버는 MySQL 정렬 규칙으로 한국어 이름순을 만들고 SQLite와 결과가 같다는 보장이 없으므로,
 * 받은 위치를 `sortOrder`로 보관한다. 필터는 상대 순서를 바꾸지 않으므로 오프라인 결과도 온라인과 같은 순서다.
 */
class DefaultExerciseCatalogRepository
    @Inject
    constructor(
        private val service: WorkoutService,
        private val dao: ExerciseCatalogDao,
    ) : ExerciseCatalogRepository {
        override suspend fun refreshCatalog() {
            val received = mutableListOf<ExerciseResponse>()
            // 건너뛴 운동까지 센 수. 서버의 전체 수는 앱이 모르는 운동도 센다
            var receivedCount = 0L
            var total: Long? = null
            var page = 0
            while (total == null || receivedCount < total) {
                val (response, rawCount) = apiCall({ service.search(page = page, size = PAGE_SIZE) }) { it["data"] as? JsonObject }.toPage()
                if (total != null && response.totalElements != total) incomplete("페이지마다 전체 수가 다르다")
                total = response.totalElements
                if (total == 0L) incomplete("서버 카탈로그가 비었다")
                if (rawCount == 0) incomplete("${page}쪽이 비었다")
                received += response.items
                receivedCount += rawCount
                page++
            }
            // 모두 모르는 부위면 사본을 비우지 않는다(리뷰 F1)
            if (received.isEmpty()) incomplete("읽을 수 있는 운동이 없다")
            if (receivedCount != total) incomplete("전체 수보다 많이 받았다")
            if (received.distinctBy { it.id }.size != received.size) incomplete("같은 운동이 두 번 왔다")
            dao.replaceAll(received.mapIndexed { index, item -> item.toEntity(sortOrder = index) })
        }

        override suspend fun hasCatalog(): Boolean = dao.count() > 0

        override suspend fun searchExercises(
            keyword: String,
            bodyPart: BodyPart?,
        ): List<Exercise> {
            // 서버와 같은 규칙: 앞뒤 공백 제거, 대소문자 무시 부분 일치, 부위와 AND. LIKE가 아니므로 %·_도 글자 그대로다
            val word = keyword.trim()
            return dao
                .getAll()
                .map { it.toExercise() }
                .filter { bodyPart == null || it.bodyPart == bodyPart }
                .filter { word.isEmpty() || it.nameKo.contains(word, ignoreCase = true) || it.nameEn.contains(word, ignoreCase = true) }
        }

        /**
         * 쪽 하나를 읽는다. 부위 값을 모르는 운동은 빼고 읽어, 서버가 부위를 더해도 갱신이 깨지지 않게 한다(S15P31E101-518).
         * 다른 필드를 읽지 못하면 원인을 모르므로 지금처럼 실패하고 사본을 지킨다. 두 번째 값은 건너뛴 운동까지 센 받은 수다.
         */
        private fun JsonObject.toPage(): Pair<ExercisePageResponse, Int> =
            try {
                val items = getValue("items").jsonArray
                val known = items.filter { it.jsonObject.isKnownOrMalformed() }
                NetworkJson.decodeFromJsonElement(ExercisePageResponse.serializer(), JsonObject(this + ("items" to JsonArray(known)))) to
                    items.size
            } catch (e: IllegalArgumentException) {
                // SerializationException과 jsonArray·jsonObject의 모양 오류가 여기로 온다. items가 없으면 아래 NoSuchElementException이다
                incomplete("응답을 읽지 못했다", e)
            } catch (e: NoSuchElementException) {
                incomplete("응답을 읽지 못했다", e)
            }

        /** 문자열인데 모르는 부위 값일 때만 거짓이다. 부위가 없거나 문자열이 아니면 남겨 두어 읽기가 실패하게 한다(리뷰 F2) */
        private fun JsonObject.isKnownOrMalformed(): Boolean {
            val bodyPart = (get("bodyPart") as? JsonPrimitive)?.takeIf { it.isString } ?: return true
            return bodyPart.content in KNOWN_BODY_PARTS
        }

        private fun incomplete(
            reason: String,
            cause: Throwable? = null,
        ): Nothing = throw ApiException(status = null, code = ApiException.UNKNOWN, message = reason, cause = cause)

        private companion object {
            /** 계약의 최대 페이지 크기. 267개를 세 번에 받는다 */
            const val PAGE_SIZE = 100

            /** 앱이 아는 부위 값. 생성 enum의 값이며, [toEntity]의 `when`이 모든 값을 화면 enum으로 바꾼다 */
            val KNOWN_BODY_PARTS =
                ExerciseResponse.BodyPart.entries
                    .map { it.value }
                    .toSet()
        }
    }

/**
 * 생성 DTO의 enum을 화면용 enum으로 바꿔 그 이름을 저장한다. `when`이 빠짐없이 대응하므로 계약에 값이 추가되면
 * 화면용 enum을 고치기 전까지 컴파일되지 않는다. 사본에 화면용 enum이 모르는 이름이 들어가지 않는다
 */
private fun ExerciseResponse.toEntity(sortOrder: Int) =
    ExerciseCatalogEntity(
        id = id,
        nameKo = nameKo,
        nameEn = nameEn,
        bodyPart =
            when (bodyPart) {
                ExerciseResponse.BodyPart.LOWER_BODY -> BodyPart.LOWER_BODY
                ExerciseResponse.BodyPart.BACK -> BodyPart.BACK
                ExerciseResponse.BodyPart.CHEST -> BodyPart.CHEST
                ExerciseResponse.BodyPart.SHOULDER -> BodyPart.SHOULDER
                ExerciseResponse.BodyPart.ARM -> BodyPart.ARM
                ExerciseResponse.BodyPart.CORE -> BodyPart.CORE
                ExerciseResponse.BodyPart.CARDIO -> BodyPart.CARDIO
            }.name,
        equipment =
            when (equipment) {
                ExerciseResponse.Equipment.BARBELL -> Equipment.BARBELL
                ExerciseResponse.Equipment.DUMBBELL -> Equipment.DUMBBELL
                ExerciseResponse.Equipment.CABLE -> Equipment.CABLE
                ExerciseResponse.Equipment.MACHINE -> Equipment.MACHINE
                ExerciseResponse.Equipment.SMITH_MACHINE -> Equipment.SMITH_MACHINE
                ExerciseResponse.Equipment.PLATE -> Equipment.PLATE
                ExerciseResponse.Equipment.BODYWEIGHT -> Equipment.BODYWEIGHT
            }.name,
        recordType =
            when (recordType) {
                ExerciseResponse.RecordType.WEIGHT_REPS -> RecordType.WEIGHT_REPS
                ExerciseResponse.RecordType.REPS -> RecordType.REPS
                ExerciseResponse.RecordType.DURATION -> RecordType.DURATION
            }.name,
        weightType =
            when (weightType) {
                ExerciseResponse.WeightType.EXTERNAL -> WeightType.EXTERNAL
                ExerciseResponse.WeightType.ADDITIONAL -> WeightType.ADDITIONAL
                ExerciseResponse.WeightType.ASSISTANCE -> WeightType.ASSISTANCE
                ExerciseResponse.WeightType.NONE -> WeightType.NONE
            }.name,
        sortOrder = sortOrder,
        startImageUrl = startImageUrl,
        endImageUrl = endImageUrl,
    )

/** 사본에는 [toEntity]가 화면용 enum 이름만 넣으므로 이름은 항상 맞는다 */
private fun ExerciseCatalogEntity.toExercise() =
    Exercise(
        id = id,
        nameKo = nameKo,
        nameEn = nameEn,
        bodyPart = BodyPart.valueOf(bodyPart),
        equipment = Equipment.valueOf(equipment),
        recordType = RecordType.valueOf(recordType),
        weightType = WeightType.valueOf(weightType),
        startImageUrl = startImageUrl,
    )
