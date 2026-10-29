package com.ssafy.kkugi.domain.member.presentation;

import com.ssafy.kkugi.domain.member.application.LoginResult;
import com.ssafy.kkugi.domain.member.application.MemberAuthService;
import com.ssafy.kkugi.domain.member.presentation.dto.request.DevLoginRequest;
import com.ssafy.kkugi.domain.member.presentation.dto.response.LoginResponse;
import com.ssafy.kkugi.global.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 개발용 이메일 로그인(docs/design/auth.md 5.5절). {@code kkugi.auth.dev-login-enabled=true}인 환경에서만 빈이 등록된다.
 * 꺼진 환경에서는 이 경로가 {@code /login/{provider}}로 흘러가 404다.
 */
@Tag(name = "Auth")
@RestController
@RequestMapping("/api/v1/auth/login/dev")
@ConditionalOnProperty(prefix = "kkugi.auth", name = "dev-login-enabled", havingValue = "true")
@RequiredArgsConstructor
public class DevLoginController {

    private final MemberAuthService memberAuthService;

    @Operation(
            operationId = "loginWithDevEmail",
            summary = "개발용 이메일 로그인",
            description =
                    "소셜 심사 지연에 대비한 개발용 로그인. 설정을 켠 환경에서만 존재하며, 운영에서는 인공 트래픽용으로 켠다. 오류: INVALID_INPUT 400")
    @PostMapping
    public ResponseEntity<ApiResponse<LoginResponse>> login(
            @Valid @RequestBody DevLoginRequest request) {
        LoginResult result = memberAuthService.loginWithDevEmail(request.email());
        return ResponseEntity.ok(
                ApiResponse.ok(
                        LoginResponse.of(result.tokens(), result.onboarded(), result.memberId())));
    }
}
