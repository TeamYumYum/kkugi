package com.nyamnyam.feature.meal.data

import android.graphics.Bitmap
import java.math.BigDecimal

/**
 * 서버로 보낼 사진 한 장. 원본 바이트와 화면용으로 줄인 미리보기를 메모리에만 들고 있다가 화면을 떠나면 함께 사라진다(ADR-0023).
 * 바이트 비교 비용과 비트맵 동일성 문제를 피하려고 data class로 두지 않는다.
 */
class MealPhoto(
    val bytes: ByteArray,
    val mimeType: String,
    val preview: Bitmap,
)

/** 사진을 올리기 전에 거른 이유. */
enum class MealPhotoProblem {
    /** JPEG·PNG·WebP가 아니다 */
    UNSUPPORTED_TYPE,

    /** 10MB를 넘는다 */
    TOO_LARGE,

    /** 파일을 열지 못했거나 이미지로 읽지 못했다 */
    UNREADABLE,
}

class MealPhotoException(
    val problem: MealPhotoProblem,
    cause: Throwable? = null,
) : Exception(problem.name, cause)

/**
 * 사진 인식 응답. [recognized]가 false면 HTTP 201이어도 인식 실패다(status FAILED).
 * [foods]는 같은 음식의 대안이 아니라 사진에서 찾은 서로 다른 음식이다(REQ-MEAL-02). 이 응답은 식사 저장이 아니다.
 */
data class MealPhotoRecognition(
    val recognitionId: Long,
    val recognized: Boolean,
    val foods: List<RecognizedFood>,
)

/** 인식한 음식 하나. [listed]가 false면 음식 목록에 없어 양과 영양이 0이다. */
data class RecognizedFood(
    val rank: Int,
    val name: String,
    val listed: Boolean,
    val grams: Int,
    val kcal: BigDecimal,
    val carbohydrateG: BigDecimal,
    val proteinG: BigDecimal,
    val fatG: BigDecimal,
)

interface MealPhotoRepository {
    /**
     * 카메라 앱이 사진을 쓸 일시 파일의 content URI를 만든다. 앱 캐시의 하위 폴더에 촬영마다 새로 만든다.
     * 파일 경로만 정하고 내용은 카메라 앱이 쓴다.
     */
    fun newCaptureUri(): String

    /** [newCaptureUri]로 만든 파일을 지운다. 촬영을 취소했거나 바이트를 읽은 뒤에 부른다. */
    fun discardCapture(uri: String)

    /** 남아 있는 일시 촬영 파일을 모두 지운다. 진행 중인 촬영이 없을 때만 부른다. */
    fun clearCaptures()

    /** [uri]의 사진을 읽어 형식·크기를 확인하고 미리보기를 만든다. 실패하면 [MealPhotoException]이다. */
    suspend fun load(uri: String): MealPhoto

    /** 사진을 서버에 보내 인식한다. 서버 실패는 `ApiException`이다. */
    suspend fun recognize(photo: MealPhoto): MealPhotoRecognition
}
