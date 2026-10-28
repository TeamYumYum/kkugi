package com.ssafy.kkugi.domain.member.presentation;

import com.ssafy.kkugi.domain.member.application.LoginResult;
import com.ssafy.kkugi.domain.member.application.MemberAuthService;
import com.ssafy.kkugi.domain.member.presentation.dto.request.ReviewLoginRequest;
import com.ssafy.kkugi.domain.member.presentation.dto.response.LoginResponse;
import com.ssafy.kkugi.global.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Play 심사용 테스트 계정 로그인(docs/design/auth.md 5.7절). 계약이 설정에 따라 달라지지 않게 항상 등록하고, 비밀번호 설정이 없으면 서비스가 404로
 * 닫는다.
 */
@Tag(name = "Auth")
@RestController
@RequestMapping("/api/v1/auth/login/review")
@RequiredArgsConstructor
public class ReviewLoginController {

    private final MemberAuthService memberAuthService;

    @Operation(
            operationId = "loginWithReviewAccount",
            summary = "심사용 테스트 계정 로그인",
            description =
                    "Play 심사원이 고정 아이디와 비밀번호로 로그인한다. 비밀번호 설정이 없는 환경에서는 404다. 오류: INVALID_INPUT 400,"
                            + " AUTH_REVIEW_LOGIN_INVALID 401, NOT_FOUND 404")
    @PostMapping
    public ResponseEntity<ApiResponse<LoginResponse>> login(
            @Valid @RequestBody ReviewLoginRequest request) {
        LoginResult result =
                memberAuthService.loginWithReviewAccount(request.loginId(), request.password());
        return ResponseEntity.ok(
                ApiResponse.ok(
                        LoginResponse.of(result.tokens(), result.onboarded(), result.memberId())));
    }
}
