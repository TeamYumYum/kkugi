package com.nyamnyam.feature.meal.data

import android.graphics.Bitmap
import com.nyamnyam.feature.meal.data.model.Nutrition

/**
 * 서버로 보낼 사진 한 장. 원본 바이트와 화면용으로 줄인 미리보기를 메모리에만 들고 있다가 화면을 떠나면 함께 사라진다(ADR-0023).
 * 바이트 비교 비용과 비트맵 동일성 문제를 피하려고 data class로 두지 않는다.
 * [clientUuid]는 사진을 읽을 때 정한 요청 식별 값이다. 같은 사진을 다시 보내면 같은 값이 가서 서버에 사진 인식이 하나만 남는다(S15P31E101-719).
 */
class MealPhoto(
    val bytes: ByteArray,
    val mimeType: String,
    val preview: Bitmap,
    val clientUuid: String,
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
 * [regions]는 음식이 있는 영역이고, 지금은 사진 전체 영역 하나다(REQ-MEAL-02, S15P31E101-660). 이 응답은 식사 저장이 아니다.
 */
data class MealPhotoRecognition(
    val recognitionId: Long,
    val recognized: Boolean,
    val regions: List<RecognizedRegion>,
)

/**
 * 음식 하나가 있는 영역(`RecognitionRegionResponse`). [candidates]는 그 음식의 대안 1~3개이고 순위 차례다.
 * 확인 화면은 영역마다 1순위를 기본으로 담는다.
 *
 * @property box 사진 안 영역 상자. 사진 전체를 한 영역으로 잡았거나 탐지하지 못했으면 null이다
 */
data class RecognizedRegion(
    val regionNo: Int,
    val candidates: List<RecognizedFood>,
    val box: RegionBox? = null,
)

/** 정방향 사진 기준의 0~1 비율 상자(`RegionBoxResponse`). 왼쪽 위 모서리 [x], [y]와 [width], [height]다 */
data class RegionBox(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
)

/**
 * 영역 안의 후보 하나(`RecognitionCandidateResponse`). 저장할 때 항목이 어느 후보에서 왔는지 영역 번호와 [rank]로 보낸다.
 *
 * @property foodId 음식 목록의 음식 ID. 목록에 없는 음식이면 null이고 양과 영양이 0이다
 * @property grams 추정한 양. 음식 목록의 기준 중량이다
 * @property nutrition 추정한 양의 영양. 서버가 항목마다 한 번 반올림한 값이다
 * @property nutritionPer100g 100그램당 영양. 회원이 양을 바꾸면 이 값으로 다시 계산한다(REQ-MEAL-03)
 */
data class RecognizedFood(
    val rank: Int,
    val foodId: Long?,
    val name: String,
    val grams: Int,
    val nutrition: Nutrition,
    val nutritionPer100g: Nutrition,
) {
    val listed: Boolean get() = foodId != null
}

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
