package com.ssafy.kkugi.domain.member.presentation.dto.response;

import com.ssafy.kkugi.domain.member.model.MemberNotification;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import org.springframework.data.domain.Page;

/** API 규약 4장의 목록 형식. 공통 타입이 생기기 전까지 Member 안에 둔다. */
public record MemberNotificationPageResponse(
        @Schema(
                        description = "이 페이지의 알림. 보낸 시각 최신순",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                List<MemberNotificationResponse> items,
        @Schema(
                        description = "페이지 번호. 0부터",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                int page,
        @Schema(
                        description = "페이지 크기",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                int size,
        @Schema(
                        description = "내 알림 전체 수",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                long totalElements) {

    public static MemberNotificationPageResponse from(Page<MemberNotification> notifications) {
        return new MemberNotificationPageResponse(
                notifications.map(MemberNotificationResponse::from).getContent(),
                notifications.getNumber(),
                notifications.getSize(),
                notifications.getTotalElements());
    }
}
