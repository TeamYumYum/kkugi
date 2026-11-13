package com.ssafy.kkugi.domain.admin.presentation.dto.response;

import com.ssafy.kkugi.domain.admin.application.ModelRegistry.ModelVersion;
import com.ssafy.kkugi.domain.admin.model.ModelStage;
import com.ssafy.kkugi.domain.admin.model.ModelVersionStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;

/** 레지스트리의 모델 버전 하나(REQ-ADMIN-13·17, S15P31E101-655). */
public record ModelVersionResponse(
        @Schema(
                        description = "버전 번호. 1부터 오르는 정수의 문자열",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "2")
                String version,
        @Schema(
                        description =
                                "stage. STAGING은 교체 후보, PRODUCTION은 승인한 버전, ARCHIVED는 보관한 예전 버전, NONE은 후보가 아닌 버전",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                ModelStage stage,
        @Schema(
                        description = "레지스트리의 준비 상태. READY여야 승격할 수 있다",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "READY")
                ModelVersionStatus status,
        @Schema(
                        description = "등록 시각(한국 시간, +09:00). 레지스트리에 없으면 null",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "2026-11-10T21:04:11+09:00")
                OffsetDateTime createdAt,
        @Schema(
                        description = "마지막으로 바뀐 시각(한국 시간, +09:00). 레지스트리에 없으면 null",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "2026-11-12T10:15:00+09:00")
                OffsetDateTime lastUpdatedAt,
        @Schema(
                        description = "이 버전을 만든 MLflow run ID. 없으면 null",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                String runId,
        @Schema(
                        description = "버전 설명. 없으면 null",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                String description,
        @Schema(
                        description =
                                "근거 태그. 키 순서다. 품질 게이트(gate_passed·gate_reason), 등록자(registered_by), 승인 기록(approved_by·approved_at·"
                                        + "approved_via·previous_production) 등이다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                List<Tag> tags) {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    @Schema(name = "ModelVersionTagResponse")
    public record Tag(
            @Schema(description = "태그 키", requiredMode = Schema.RequiredMode.REQUIRED) String key,
            @Schema(description = "태그 값", requiredMode = Schema.RequiredMode.REQUIRED)
                    String value) {}

    public static ModelVersionResponse from(ModelVersion version) {
        return new ModelVersionResponse(
                version.version(),
                version.stage(),
                version.status(),
                seoul(version.createdAt()),
                seoul(version.lastUpdatedAt()),
                version.runId(),
                version.description(),
                version.tags().stream().map(t -> new Tag(t.key(), t.value())).toList());
    }

    private static OffsetDateTime seoul(Instant instant) {
        return instant == null ? null : instant.atZone(SEOUL).toOffsetDateTime();
    }
}
