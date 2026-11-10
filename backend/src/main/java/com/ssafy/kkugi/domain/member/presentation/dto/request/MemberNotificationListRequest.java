package com.ssafy.kkugi.domain.member.presentation.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * 알림함 목록 조건(GET /api/v1/members/me/notifications의 쿼리). 범위를 벗어난 page·size는 400 INVALID_INPUT이다.
 *
 * @param page 0부터. 없으면 0. offset이 int를 넘지 않도록 상한을 둔다
 * @param size 1-100. 없으면 20(API 규약 4장)
 */
public record MemberNotificationListRequest(
        @Schema(
                        description = "페이지 번호. 0부터",
                        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
                        defaultValue = "0",
                        minimum = "0",
                        maximum = "10000")
                @Min(0)
                @Max(MAX_PAGE)
                Integer page,
        @Schema(
                        description = "페이지 크기",
                        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
                        defaultValue = "20",
                        minimum = "1",
                        maximum = "100")
                @Min(1)
                @Max(100)
                Integer size) {

    private static final int MAX_PAGE = 10_000;
    private static final int DEFAULT_SIZE = 20;

    public MemberNotificationListRequest {
        page = page == null ? 0 : page;
        size = size == null ? DEFAULT_SIZE : size;
    }
}
