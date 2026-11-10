package com.ssafy.kkugi.global.response;

import com.ssafy.kkugi.domain.growth.application.GrowthBadge;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;

/**
 * 기록 저장 응답이 담는 "이번에 새로 받은 뱃지"(REQ-GROWTH-08, S15P31E101-589).
 *
 * <p>성장 요약의 뱃지 칸과 모양이 같지만 그 record를 그대로 쓰지 않는다. 쓰면 Growth 관리자가 자기 응답 칸을 고칠 때 Meal과 Workout의 계약이 함께
 * 바뀐다. 소유자가 모르는 사이에 남의 계약이 바뀌는 구조다. ADR-0008이 연 범위도 public service 호출이지 presentation DTO 공유가 아니다(리뷰
 * R1 F5 · R2 F4).
 *
 * <p>성장 요약과 다른 점이 둘 있다. 방금 지급한 뱃지만 담으므로 {@code earnedAt}이 반드시 있고, 저장 응답에 담기는 것은 첫 기록 뱃지뿐이라 {@code
 * conditionKind}가 항상 {@code FIRST_RECORD}다. 여기에 두면 그 차이를 칸 설명에 그대로 적을 수 있다(리뷰 R1 F6).
 *
 * <p>Meal과 Workout이 함께 쓰므로 어느 한 도메인이 아니라 {@code global}에 둔다.
 */
@Schema(name = "NewBadgeResponse")
public record NewBadgeResponse(
        @Schema(description = "뱃지 식별 코드", requiredMode = Schema.RequiredMode.REQUIRED) String code,
        @Schema(description = "화면에 쓰는 표시명", requiredMode = Schema.RequiredMode.REQUIRED)
                String name,
        @Schema(description = "뱃지를 받은 조건 설명", requiredMode = Schema.RequiredMode.REQUIRED)
                String description,
        @Schema(description = "분류. DIET 또는 WORKOUT", requiredMode = Schema.RequiredMode.REQUIRED)
                String category,
        @Schema(
                        description = "지급 조건의 종류. 저장 응답에 담기는 것은 항상 FIRST_RECORD다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                String conditionKind,
        @Schema(description = "조건의 기준 값. 첫 기록 뱃지는 1이다", requiredMode = Schema.RequiredMode.REQUIRED)
                int threshold,
        @Schema(
                        description = "이번 저장으로 지급한 시각(+09:00). 방금 받은 뱃지만 담으므로 항상 값이 있다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                OffsetDateTime earnedAt) {

    public static NewBadgeResponse from(GrowthBadge badge) {
        return new NewBadgeResponse(
                badge.code(),
                badge.name(),
                badge.description(),
                badge.category(),
                badge.conditionKind(),
                badge.threshold(),
                badge.earnedAt());
    }
}
