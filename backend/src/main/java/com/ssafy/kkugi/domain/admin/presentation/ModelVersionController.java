package com.ssafy.kkugi.domain.admin.presentation;

import com.ssafy.kkugi.domain.admin.application.ModelVersionService;
import com.ssafy.kkugi.domain.admin.presentation.dto.request.ModelPromoteRequest;
import com.ssafy.kkugi.domain.admin.presentation.dto.response.ModelVersionOverviewResponse;
import com.ssafy.kkugi.domain.admin.presentation.dto.response.ModelVersionResponse;
import com.ssafy.kkugi.global.response.ApiResponse;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 사진 인식 모델 버전 조회와 Production 승격·되돌리기(REQ-ADMIN-13·17, S15P31E101-655). ADMIN 역할만 부른다(API 규약 6장).
 * MLflow는 외부에 열지 않고 Spring이 대신 부른다(ADR-0011).
 */
@Tag(name = "Admin")
@RestController
@RequestMapping(ModelVersionController.PATH)
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class ModelVersionController {

    static final String PATH = "/api/v1/admin/model-versions";

    private final ModelVersionService service;

    @Operation(
            operationId = "listModelVersions",
            summary = "모델 버전 목록",
            description =
                    "사진 인식 모델의 레지스트리 버전을 높은 버전부터 돌려준다. 버전마다 stage, 등록 시각, 근거 태그가 있다. 인식 서버가 지금 쓰는"
                            + " 모델도 함께 돌려주며, 인식 서버에 닿지 못하면 serving이 null이다."
                            + " 오류: ADMIN_MODEL_REGISTRY_UNAVAILABLE(503) 레지스트리에 닿지 못함,"
                            + " FORBIDDEN(403) ADMIN이 아님, MEMBER_WITHDRAWN(401) 탈퇴한 계정")
    @GetMapping
    public ApiResponse<ModelVersionOverviewResponse> list() {
        return ApiResponse.ok(ModelVersionOverviewResponse.from(service.overview()));
    }

    @Operation(
            operationId = "promoteModelVersion",
            summary = "모델 버전 Production 승격·되돌리기",
            description =
                    "Staging 버전(승격)이나 Archived 버전(되돌리기)을 Production으로 올리고, 지금 Production인 버전을 Archived로"
                            + " 보관한다. 승인자(approved_by=member:회원 ID), 승인 시각, 이전 Production을 버전 태그로 남긴다. 인식 서버는 다시 시작해야"
                            + " 새 버전을 쓴다. 다시 보내면 대상이 이미 Production이라 409다."
                            + " 오류: INVALID_INPUT(400) 버전이 1 미만이거나 정수가 아님, expectedProductionVersion 형식 오류,"
                            + " NOT_FOUND(404) 없는 버전, ADMIN_MODEL_VERSION_NOT_PROMOTABLE(409) Staging·Archived가 아니거나"
                            + " READY가 아님, ADMIN_MODEL_PRODUCTION_CHANGED(409) 지금 Production이 expectedProductionVersion과 다름,"
                            + " ADMIN_MODEL_REGISTRY_UNAVAILABLE(503) 레지스트리에 닿지 못함,"
                            + " FORBIDDEN(403) ADMIN이 아님, MEMBER_WITHDRAWN(401) 탈퇴한 계정")
    @PostMapping("/{version}/promote")
    public ApiResponse<ModelVersionResponse> promote(
            @Parameter(description = "버전 번호") @PathVariable @Min(1) long version,
            @Valid @RequestBody ModelPromoteRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember admin) {
        return ApiResponse.ok(
                ModelVersionResponse.from(
                        service.promote(
                                String.valueOf(version),
                                request.expectedProductionVersion(),
                                admin.memberId())));
    }
}
