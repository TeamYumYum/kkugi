package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.Exercise

/**
 * 폰에 보관한 전체 운동 카탈로그(REQ-WORKOUT-04·20, D31~D35). 검색은 네트워크 없이 사본에서 하며 결과는 온라인 검색과 같다.
 */
interface ExerciseCatalogRepository {
    /**
     * 서버의 전체 카탈로그를 받아 사본을 바꾼다. 모든 페이지를 받은 뒤에만 바꾸고, 실패하면 기존 사본을 그대로 둔다(D31).
     * 앱이 모르는 부위 값의 운동은 건너뛰고 나머지를 저장한다(S15P31E101-518).
     *
     * @throws ApiException 연결 실패(NETWORK), 서버 오류, 읽을 수 없거나 앞뒤가 맞지 않는 응답(UNKNOWN)
     */
    suspend fun refreshCatalog()

    /** 한 번이라도 받은 사본이 있는가. 없으면 화면은 최초 연결을 안내한다(D34) */
    suspend fun hasCatalog(): Boolean

    /**
     * 사본에서 운동을 찾는다. 검색어는 한국어·영어 이름의 일부이고 대소문자와 앞뒤 공백을 무시한다. 부위와 함께 주면 둘 다 맞아야 한다.
     * 결과는 서버가 준 순서(한국어 이름순)다. 사본이 없으면 빈 목록이다.
     *
     * @param keyword 비어 있으면 조건 없음
     * @param bodyPart null이면 전체
     */
    suspend fun searchExercises(
        keyword: String,
        bodyPart: BodyPart?,
    ): List<Exercise>
}
