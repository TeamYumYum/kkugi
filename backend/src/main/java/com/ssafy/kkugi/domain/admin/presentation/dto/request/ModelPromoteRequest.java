package com.ssafy.kkugi.domain.admin.presentation.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;

/**
 * 모델 버전 승격 본문(POST /api/v1/admin/model-versions/{version}/promote). 승인자와 승인 시각은 서버가 정하므로 받지 않는다.
 *
 * @param expectedProductionVersion 관리자가 화면에서 본 Production 버전. Production이 없었으면 null이다. 서버의 지금
 *     Production과 다르면 아무것도 바꾸지 않고 409다
 */
public record ModelPromoteRequest(
        @Schema(
                        description =
                                "화면에서 본 Production 버전. 없었으면 null. 서버의 지금 Production과 다르면"
                                        + " ADMIN_MODEL_PRODUCTION_CHANGED(409)",
                        nullable = true,
                        example = "1")
                @Pattern(regexp = "[1-9][0-9]{0,17}")
                String expectedProductionVersion) {}
