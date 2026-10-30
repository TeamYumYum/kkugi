package com.ssafy.kkugi.domain.member.presentation.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 알림 기기 등록 요청(REQ-MEMBER-12, 플랜 S15P31E101-361 D4). 비었거나 512자를 넘으면 {@code INVALID_INPUT}이다. */
public record MemberDeviceRequest(
        @Schema(
                        description = "FCM이 이 설치에 발급한 등록 토큰",
                        example = "fJ3k9...:APA91bH...",
                        maxLength = 512,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                @NotBlank
                @Size(max = 512)
                String fcmToken) {}
