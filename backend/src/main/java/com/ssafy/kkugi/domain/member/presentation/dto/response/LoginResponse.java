package com.ssafy.kkugi.domain.member.presentation.dto.response;

import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.TokenPair;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 로그인 응답(docs/design/auth.md 5.1절).
 *
 * @param accessToken 액세스 토큰. 보호 API에 {@code Authorization: Bearer}로 보낸다
 * @param refreshToken 리프레시 토큰. 재발급에만 쓴다
 * @param onboarded 온보딩을 마쳤는가. false면 온보딩 화면으로 간다(REQ-MEMBER-07)
 * @param memberId 로그인한 회원. 폰이 로컬 운동 기록의 주인을 가른다(Q-WORKOUT-27)
 * @param role 로그인한 회원의 역할. 웹이 관리자 화면을 가른다. 서버는 늘 채우지만 계약에서는 선택 칸이다(S15P31E101-266)
 */
public record LoginResponse(
        @Schema(description = "액세스 토큰(30분)", requiredMode = Schema.RequiredMode.REQUIRED)
                String accessToken,
        @Schema(description = "리프레시 토큰(14일, 재발급 시 갱신)", requiredMode = Schema.RequiredMode.REQUIRED)
                String refreshToken,
        @Schema(description = "온보딩 완료 여부", requiredMode = Schema.RequiredMode.REQUIRED)
                boolean onboarded,
        @Schema(description = "로그인한 회원 ID", requiredMode = Schema.RequiredMode.REQUIRED)
                long memberId,
        @Schema(description = "로그인한 회원의 역할. 서버는 늘 채운다. 이 칸이 없는 이전 응답도 읽을 수 있게 선택 칸으로 둔다")
                MemberRole role) {

    public static LoginResponse of(TokenPair tokens, boolean onboarded, long memberId) {
        return new LoginResponse(
                tokens.accessToken(), tokens.refreshToken(), onboarded, memberId, tokens.role());
    }
}
