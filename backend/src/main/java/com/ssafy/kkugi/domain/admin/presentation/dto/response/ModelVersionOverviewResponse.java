package com.ssafy.kkugi.domain.admin.presentation.dto.response;

import com.ssafy.kkugi.domain.admin.application.ModelVersionService;
import com.ssafy.kkugi.domain.admin.application.ServingModelProbe;
import com.ssafy.kkugi.domain.admin.application.ServingModelProbe.ServingModel;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 관리자 모델 화면(REQ-ADMIN-17, S15P31E101-655). 레지스트리의 버전 목록과 인식 서버가 지금 쓰는 모델이다. */
public record ModelVersionOverviewResponse(
        @Schema(
                        description = "등록 모델 이름",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "nyamnyam-vision")
                String modelName,
        @Schema(
                        description =
                                "인식 서버가 지금 쓰는 모델. 인식 서버는 다시 시작할 때만 모델을 받으므로 승격 직후에는 Production 버전과 다르다."
                                        + " 인식 서버에 닿지 못하면 null",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                Serving serving,
        @Schema(description = "버전 목록. 높은 버전부터다", requiredMode = Schema.RequiredMode.REQUIRED)
                List<ModelVersionResponse> versions) {

    @Schema(name = "ServingModelResponse")
    public record Serving(
            @Schema(
                            description = "받은 버전. 모델을 찾지 못했으면 null",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "1")
                    String version,
            @Schema(
                            description = "받을 때 쓴 stage 이름. 없으면 null",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "Production")
                    String stage,
            @Schema(description = "사진을 인식할 수 있는지", requiredMode = Schema.RequiredMode.REQUIRED)
                    boolean ready,
            @Schema(
                            description =
                                    "모델을 받은 곳. REGISTRY는 레지스트리, CACHE는 레지스트리 장애로 마지막 로컬 캐시. 없으면 null",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "REGISTRY")
                    ServingModelProbe.Source source) {

        static Serving from(ServingModel model) {
            return new Serving(model.version(), model.stage(), model.ready(), model.source());
        }
    }

    public static ModelVersionOverviewResponse from(ModelVersionService.Overview overview) {
        return new ModelVersionOverviewResponse(
                overview.modelName(),
                overview.serving().map(Serving::from).orElse(null),
                overview.versions().stream().map(ModelVersionResponse::from).toList());
    }
}
