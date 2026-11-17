package com.ssafy.kkugi.domain.admin.presentation;

import com.ssafy.kkugi.domain.admin.application.CorrectionPairQueryService;
import com.ssafy.kkugi.domain.admin.presentation.dto.request.CorrectionPairSearchRequest;
import com.ssafy.kkugi.domain.admin.presentation.dto.request.CorrectionPairStatsRequest;
import com.ssafy.kkugi.domain.admin.presentation.dto.response.ApprovedCorrectionPairListResponse;
import com.ssafy.kkugi.domain.admin.presentation.dto.response.CorrectionPairDetailResponse;
import com.ssafy.kkugi.domain.admin.presentation.dto.response.CorrectionPairPageResponse;
import com.ssafy.kkugi.domain.admin.presentation.dto.response.CorrectionPairStatsResponse;
import com.ssafy.kkugi.global.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 관리자 검수 대상 조회(REQ-ADMIN-01~04·07·09·16). ADMIN 역할만 부른다(API 규약 6장). 쌍은 사진 인식 ID로 가리킨다.
 *
 * <p>사진은 응답의 {@code photoUrl}(GET presigned URL)로 S3에서 직접 받는다(S15P31E101-387).
 */
@Tag(name = "Admin")
@RestController
@RequestMapping(CorrectionPairController.PATH)
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class CorrectionPairController {

    static final String PATH = "/api/v1/admin/correction-pairs";

    private final CorrectionPairQueryService service;

    @Operation(
            operationId = "listCorrectionPairs",
            summary = "검수 대상 목록",
            description =
                    "아직 검수하지 않은 예측·수정 쌍을 식사한 시각의 최신순으로 돌려준다. 식사한 날짜가 오늘(한국 시간)보다 이전인 사진 식사만"
                            + " 대상이며, 회원이 지운 식사도 넣는다. 회원을 알아볼 정보는 싣지 않는다."
                            + " 오류: INVALID_INPUT(400) 날짜·신뢰도 형식 오류, from이 to보다 늦음, minConfidence가"
                            + " maxConfidence보다 큼, 신뢰도가 0-1 밖, page가 0-10000 밖, size가 1-100 밖, foodName이 100자 초과,"
                            + " FORBIDDEN(403) ADMIN이 아님, MEMBER_WITHDRAWN(401) 탈퇴한 계정")
    @GetMapping
    public ResponseEntity<ApiResponse<CorrectionPairPageResponse>> list(
            @Valid @ParameterObject @ModelAttribute CorrectionPairSearchRequest request) {
        CorrectionPairPageResponse response =
                CorrectionPairPageResponse.from(
                        service.findUnreviewed(request.toFilter(), request.page(), request.size()));
        return ResponseEntity.ok(ApiResponse.ok(response));
    }

    @Operation(
            operationId = "getCorrectionPairStats",
            summary = "검수 현황",
            description =
                    "조건에 맞는 검수 대상 쌍의 대기·승인·반려 건수와 수정률을 돌려준다. 대상은 목록과 같이 식사한 날짜가 오늘(한국 시간)보다"
                            + " 이전인 사진 식사이며 회원이 지운 식사도 넣는다. 수정률은 회원이 고친 쌍 수를 쌍 수로 나눈 값이고, 쌍이 없으면 null이다."
                            + " 오류: INVALID_INPUT(400) 날짜 형식 오류, from이 to보다 늦음,"
                            + " FORBIDDEN(403) ADMIN이 아님, MEMBER_WITHDRAWN(401) 탈퇴한 계정")
    @GetMapping("/stats")
    public ResponseEntity<ApiResponse<CorrectionPairStatsResponse>> stats(
            @ParameterObject @ModelAttribute CorrectionPairStatsRequest request) {
        return ResponseEntity.ok(
                ApiResponse.ok(
                        CorrectionPairStatsResponse.from(service.findStats(request.toFilter()))));
    }

    @Operation(
            operationId = "listApprovedCorrectionPairs",
            summary = "승인한 쌍 전체",
            description =
                    "관리자가 승인한 예측·수정 쌍 전체를 사진 인식 ID 오름차순으로 돌려준다. 학습 데이터셋을 만드는 입력이다(REQ-ADMIN-09)."
                            + " 반려한 쌍과 검수하지 않은 쌍은 넣지 않는다. 회원이 고치지 않은 쌍과 회원이 지운 식사의 쌍도 승인했으면 넣는다."
                            + " 페이지로 나누지 않는다. 사진 주소는 10분 뒤 만료되므로 받은 즉시 사진을 내려받는다."
                            + " 오류: FORBIDDEN(403) ADMIN이 아님, MEMBER_WITHDRAWN(401) 탈퇴한 계정")
    @GetMapping("/approved")
    public ResponseEntity<ApiResponse<ApprovedCorrectionPairListResponse>> approved() {
        return ResponseEntity.ok(
                ApiResponse.ok(ApprovedCorrectionPairListResponse.from(service.findApproved())));
    }

    @Operation(
            operationId = "getCorrectionPair",
            summary = "검수 대상 상세",
            description =
                    "쌍 하나의 예측과 회원이 저장한 값, 검수 결과를 돌려준다. 이미 검수한 쌍과 회원이 지운 식사의 쌍도 볼 수 있다."
                            + " 오류: NOT_FOUND(404) 검수 대상이 아님(없음, 인식 실패, 식사 없음, 오늘 식사),"
                            + " FORBIDDEN(403) ADMIN이 아님, MEMBER_WITHDRAWN(401) 탈퇴한 계정")
    @GetMapping("/{photoRecognitionId}")
    public ResponseEntity<ApiResponse<CorrectionPairDetailResponse>> get(
            @Parameter(description = "사진 인식 ID") @PathVariable long photoRecognitionId) {
        return ResponseEntity.ok(
                ApiResponse.ok(
                        CorrectionPairDetailResponse.from(service.findDetail(photoRecognitionId))));
    }
}
