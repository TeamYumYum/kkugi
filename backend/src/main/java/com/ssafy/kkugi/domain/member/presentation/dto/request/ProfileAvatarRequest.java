package com.ssafy.kkugi.domain.member.presentation.dto.request;

import com.ssafy.kkugi.domain.member.model.ProfileAvatar;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/** 프로필 그림 변경 요청(REQ-MEMBER-08, Q-MEMBER-14). 목록에 없는 값은 요청 해석 단계에서 {@code INVALID_INPUT}이다. */
public record ProfileAvatarRequest(
        @Schema(
                        description = "고른 꾸기 그림",
                        example = "SMILE",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                @NotNull
                ProfileAvatar avatar) {}
