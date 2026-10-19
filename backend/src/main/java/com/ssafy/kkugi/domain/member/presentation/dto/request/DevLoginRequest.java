package com.ssafy.kkugi.domain.member.presentation.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

/**
 * @param email 개발용 계정의 이메일. 같은 이메일이면 같은 회원이다
 */
public record DevLoginRequest(
        @Schema(description = "개발용 계정 이메일", requiredMode = Schema.RequiredMode.REQUIRED)
                @NotBlank
                @Email
                String email) {}
