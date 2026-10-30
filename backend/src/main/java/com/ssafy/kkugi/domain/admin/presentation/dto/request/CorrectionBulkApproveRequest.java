package com.ssafy.kkugi.domain.admin.presentation.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 일괄 승인 본문(POST /api/v1/admin/correction-pairs/bulk-approve). 검수자와 검수 시각은 서버가 정하므로 받지 않는다.
 *
 * @param photoRecognitionIds 승인할 쌍의 사진 인식 ID. 1~50건(Q-ADMIN-06)
 */
public record CorrectionBulkApproveRequest(
        @Schema(description = "승인할 쌍의 사진 인식 ID. 1~50건", requiredMode = Schema.RequiredMode.REQUIRED)
                @NotNull
                @Size(min = 1, max = MAX_SIZE)
                List<@NotNull Long> photoRecognitionIds) {

    /** 한 번에 승인할 수 있는 건수(Q-ADMIN-06). */
    public static final int MAX_SIZE = 50;
}
