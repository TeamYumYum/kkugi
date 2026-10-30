package com.ssafy.kkugi.domain.admin.presentation;

import com.ssafy.kkugi.domain.admin.application.CorrectionBulkApproveService;
import com.ssafy.kkugi.domain.admin.application.CorrectionReviewCommandService;
import com.ssafy.kkugi.domain.admin.model.CorrectionReview;
import com.ssafy.kkugi.domain.admin.presentation.dto.request.CorrectionBulkApproveRequest;
import com.ssafy.kkugi.domain.admin.presentation.dto.request.CorrectionReviewRequest;
import com.ssafy.kkugi.domain.admin.presentation.dto.response.CorrectionBulkApproveResponse;
import com.ssafy.kkugi.domain.admin.presentation.dto.response.CorrectionPairDetailResponse;
import com.ssafy.kkugi.global.response.ApiResponse;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 관리자 단건 승인·반려(REQ-ADMIN-05·07). ADMIN 역할만 부른다(API 규약 6장). 검수자는 로그인한 관리자다. */
@Tag(name = "Admin")
@RestController
@RequestMapping(CorrectionPairController.PATH)
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class CorrectionReviewController {

    private final CorrectionReviewCommandService service;
    private final CorrectionBulkApproveService bulkApproveService;

    @Operation(
            operationId = "reviewCorrectionPair",
            summary = "쌍 승인·반려",
            description =
                    "쌍 하나를 승인하거나 반려한다. 반려하려면 사유를 골라야 하고, 승인에는 사유를 붙이지 않는다. 검수자는 로그인한 관리자이고"
                            + " 검수 시각은 서버 시각이다. 검수 결과는 바꿀 수 없다. 회원이 지운 식사의 쌍도 검수할 수 있다."
                            + " 오류: INVALID_INPUT(400) 판정이 없거나 모르는 값, 승인에 사유가 있음, 반려에 사유가 없음,"
                            + " NOT_FOUND(404) 검수 대상이 아님(없음, 인식 실패, 식사 없음, 오늘 식사),"
                            + " ADMIN_ALREADY_REVIEWED(409) 이미 검수한 쌍, FORBIDDEN(403) ADMIN이 아님,"
                            + " MEMBER_NOT_ONBOARDED(403) 온보딩 전 계정")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "201",
            description = "검수했다. Location 헤더에 쌍 상세 주소가 있다")
    @PostMapping("/{photoRecognitionId}/review")
    public ResponseEntity<ApiResponse<CorrectionPairDetailResponse.Review>> review(
            @Parameter(description = "사진 인식 ID") @PathVariable long photoRecognitionId,
            @Valid @RequestBody CorrectionReviewRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember admin) {
        CorrectionReview review =
                service.review(
                        photoRecognitionId,
                        admin.memberId(),
                        request.decision(),
                        request.rejectReason());
        return ResponseEntity.created(
                        URI.create(CorrectionPairController.PATH + "/" + photoRecognitionId))
                .body(ApiResponse.ok(CorrectionPairDetailResponse.Review.from(review)));
    }

    @Operation(
            operationId = "bulkApproveCorrectionPairs",
            summary = "여러 쌍 한 번에 승인",
            description =
                    "고른 쌍을 한 번에 승인한다. 이미 검수했거나 검수 대상이 아닌 쌍, 요청 안에서 겹친 ID는 건너뛰고 건수만 돌려준다."
                            + " 쌍마다 따로 저장하므로 일부만 승인될 수 있다. 검수자는 로그인한 관리자다."
                            + " 오류: INVALID_INPUT(400) 목록이 비었거나 50건을 넘음, null ID,"
                            + " FORBIDDEN(403) ADMIN이 아님, MEMBER_WITHDRAWN(401) 탈퇴한 계정")
    @PostMapping("/bulk-approve")
    public ApiResponse<CorrectionBulkApproveResponse> bulkApprove(
            @Valid @RequestBody CorrectionBulkApproveRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember admin) {
        return ApiResponse.ok(
                CorrectionBulkApproveResponse.from(
                        bulkApproveService.approve(
                                request.photoRecognitionIds(), admin.memberId())));
    }
}
