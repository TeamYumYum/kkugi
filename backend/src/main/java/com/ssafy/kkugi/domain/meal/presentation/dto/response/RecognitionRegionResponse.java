package com.ssafy.kkugi.domain.meal.presentation.dto.response;

import com.ssafy.kkugi.domain.meal.model.RecognitionRegion;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * 인식 영역 하나(REQ-MEAL-02, S15P31E101-660). 사진에서 음식 하나가 있는 곳과 그 음식의 대안 후보 1~3개다. 앱은 영역마다 순위 1 후보를 기본으로
 * 보여 주고, 회원은 2·3순위나 검색한 음식으로 바꿀 수 있다.
 */
public record RecognitionRegionResponse(
        @Schema(
                        description = "영역 번호. 1부터 이어진다. 식사를 저장할 때 항목이 어느 영역의 후보에서 왔는지 이 값으로 보낸다",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "1")
                int regionNo,
        @Schema(
                        description =
                                "영역의 상자(똑바로 세운 사진 기준). 사진 전체를 한 음식으로 인식했으면 null이다. 탐지한 영역은 모두 상자가 있다. 2026-11-13 이전의 인식 결과는 영역이 여럿이어도 상자가 없다",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                RegionBoxResponse box,
        @Schema(
                        description = "이 영역 음식의 대안 후보. 순위 1부터 1~3개이고 같은 음식이 반복되지 않는다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                List<RecognitionCandidateResponse> candidates) {

    public static RecognitionRegionResponse from(RecognitionRegion region) {
        return new RecognitionRegionResponse(
                region.regionNo(),
                RegionBoxResponse.from(region.box()),
                region.candidates().stream().map(RecognitionCandidateResponse::from).toList());
    }
}
