package com.ssafy.kkugi.domain.member.presentation;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import com.ssafy.kkugi.global.response.ApiResponse;
import io.swagger.v3.oas.annotations.Hidden;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 개발용 로그인이 꺼진 환경에서 {@code POST /api/v1/auth/login/dev}를 404로 닫는다(docs/design/auth.md 5.5절). 이 매핑이
 * 없으면 요청이 {@code /login/{provider}}로 흘러가 본문 검증의 400이 먼저 나온다.
 */
@Hidden
@RestController
@RequestMapping("/api/v1/auth/login/dev")
@ConditionalOnProperty(
        prefix = "kkugi.auth",
        name = "dev-login-enabled",
        havingValue = "false",
        matchIfMissing = true)
public class DevLoginDisabledController {

    @PostMapping
    public ResponseEntity<ApiResponse<Void>> disabled() {
        throw new BusinessException(ErrorCode.NOT_FOUND);
    }
}
