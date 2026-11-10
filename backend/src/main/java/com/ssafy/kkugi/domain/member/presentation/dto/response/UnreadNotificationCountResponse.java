package com.ssafy.kkugi.domain.member.presentation.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** 안 읽은 알림 수. 홈 종 아이콘의 점에 쓴다(S15P31E101-603 D9). */
public record UnreadNotificationCountResponse(
        @Schema(
                        description = "안 읽은 알림 수",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "2")
                long unreadCount) {}
