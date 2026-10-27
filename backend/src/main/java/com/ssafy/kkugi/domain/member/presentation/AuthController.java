package com.ssafy.kkugi.domain.member.presentation;

import com.ssafy.kkugi.domain.member.application.LoginResult;
import com.ssafy.kkugi.domain.member.application.MemberAuthService;
import com.ssafy.kkugi.domain.member.presentation.dto.request.RefreshTokenRequest;
import com.ssafy.kkugi.domain.member.presentation.dto.request.SocialLoginRequest;
import com.ssafy.kkugi.domain.member.presentation.dto.response.LoginResponse;
import com.ssafy.kkugi.domain.member.presentation.dto.response.TokenResponse;
import com.ssafy.kkugi.global.response.ApiResponse;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 로그인·재발급·로그아웃(docs/design/auth.md 4·5장). HTTP 경계만 맡고 변환만 한다(ADR-0021). */
@Tag(name = "Auth", description = "소셜 로그인, 토큰 재발급, 로그아웃. 상세는 docs/design/auth.md")
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final MemberAuthService memberAuthService;

    @Operation(
            summary = "소셜 로그인",
            description =
                    "provider 토큰을 확인해 처음이면 가입하고 토큰 쌍을 돌려준다. 오류: AUTH_SOCIAL_TOKEN_INVALID 401(토큰 무효),"
                            + " NOT_FOUND 404(지원하지 않는 provider), INVALID_INPUT 400")
    @PostMapping("/login/{provider}")
    public ResponseEntity<ApiResponse<LoginResponse>> login(
            @Parameter(description = "kakao 또는 google") @PathVariable("provider") String provider,
            @Valid @RequestBody SocialLoginRequest request) {
        LoginResult result = memberAuthService.loginWithSocial(provider, request.providerToken());
        return ResponseEntity.ok(
                ApiResponse.ok(
                        LoginResponse.of(result.tokens(), result.onboarded(), result.memberId())));
    }

    @Operation(
            summary = "토큰 재발급",
            description =
                    "리프레시 토큰으로 새 토큰 쌍을 받는다. 이전 리프레시 토큰은 폐기된다. 오류: AUTH_REFRESH_INVALID 401(만료·회전됨·로그아웃됨),"
                            + " MEMBER_WITHDRAWN 401(탈퇴한 회원. 남은 리프레시 토큰도 지운다), INVALID_INPUT 400")
    @PostMapping("/refresh")
    public ResponseEntity<ApiResponse<TokenResponse>> refresh(
            @Valid @RequestBody RefreshTokenRequest request) {
        TokenResponse response =
                TokenResponse.from(memberAuthService.refresh(request.refreshToken()));
        return ResponseEntity.ok(ApiResponse.ok(response));
    }

    @Operation(
            summary = "로그아웃",
            description = "회원의 리프레시 토큰을 모두 폐기한다. 액세스 토큰은 만료까지 유효하다. 오류: UNAUTHORIZED 401")
    @PostMapping("/logout")
    public ResponseEntity<ApiResponse<Void>> logout(
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        memberAuthService.logout(member.memberId());
        return ResponseEntity.ok(ApiResponse.ok(null));
    }
}
