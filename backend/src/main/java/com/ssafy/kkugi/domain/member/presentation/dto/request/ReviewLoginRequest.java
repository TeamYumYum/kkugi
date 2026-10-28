package com.ssafy.kkugi.domain.member.presentation.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * @param loginId 심사용 테스트 계정의 아이디
 * @param password 심사용 테스트 계정의 비밀번호
 */
public record ReviewLoginRequest(
        @Schema(description = "심사용 테스트 계정 아이디", requiredMode = Schema.RequiredMode.REQUIRED)
                @NotBlank
                @Size(max = 100)
                String loginId,
        @Schema(description = "심사용 테스트 계정 비밀번호", requiredMode = Schema.RequiredMode.REQUIRED)
                @NotBlank
                @Size(max = 200)
                String password) {

    /** 비밀번호가 로그에 찍히지 않게 가린다. */
    @Override
    public String toString() {
        return "ReviewLoginRequest[loginId=%s]".formatted(loginId);
    }
}
