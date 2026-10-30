package com.ssafy.kkugi.domain.member.presentation;

import com.ssafy.kkugi.domain.member.application.MemberDeviceService;
import com.ssafy.kkugi.domain.member.presentation.dto.request.MemberDeviceRequest;
import com.ssafy.kkugi.global.response.ApiResponse;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 알림을 받을 기기의 등록과 해제(REQ-MEMBER-12, 모델 문서 2.2). HTTP 경계만 맡는다(ADR-0021). 온보딩 게이트 안에 있어 온보딩 전 회원은 403,
 * 탈퇴 회원은 401이다(플랜 S15P31E101-361 D10).
 */
@Tag(name = "Member", description = "온보딩과 프로필. 상세는 docs/design/models/member.md")
@RestController
@RequestMapping("/api/v1/members/me/devices")
@RequiredArgsConstructor
public class MemberDeviceController {

    /** Firebase 설치 ID는 22자 base64url이다. 여유를 두고 64자까지 받는다(플랜 D4). */
    private static final String INSTALL_ID_PATTERN = "^[A-Za-z0-9_-]{1,64}$";

    private final MemberDeviceService memberDeviceService;

    @Operation(
            summary = "알림 기기 등록",
            description =
                    "이 폰의 Firebase 설치 ID와 FCM 토큰을 알림을 받을 기기로 등록한다. 같은 설치 ID가 있으면 주인과 토큰을 바꾸고,"
                            + " 같은 토큰이 다른 설치 ID에 있으면 그 기기를 지운다. 같은 요청을 다시 보내도 결과가 같다."
                            + " 오류: INVALID_INPUT 400(설치 ID 형식, 빈 토큰, 512자 넘는 토큰),"
                            + " MEMBER_NOT_ONBOARDED 403(온보딩 전 회원), UNAUTHORIZED 401,"
                            + " MEMBER_WITHDRAWN 401(탈퇴한 회원, 등록 중 탈퇴가 먼저 끝난 경우 포함)")
    @PutMapping("/{installId}")
    public ResponseEntity<ApiResponse<Void>> register(
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member,
            @Parameter(description = "Firebase 설치 ID", example = "cXk2Lm9QR3a8bTzW1yN0pQ")
                    @PathVariable
                    @Pattern(regexp = INSTALL_ID_PATTERN)
                    String installId,
            @Valid @RequestBody MemberDeviceRequest request) {
        memberDeviceService.register(member.memberId(), installId, request.fcmToken());
        return ResponseEntity.ok(ApiResponse.ok(null));
    }

    @Operation(
            summary = "알림 기기 해제",
            description =
                    "이 폰을 알림을 받을 기기에서 뺀다. 폰은 로그아웃 API를 부르기 직전에 부른다. 없거나 다른 회원의 기기면 아무것도 바꾸지 않고"
                            + " 성공한다. 오류: INVALID_INPUT 400(설치 ID 형식), MEMBER_NOT_ONBOARDED 403(온보딩 전 회원),"
                            + " UNAUTHORIZED 401, MEMBER_WITHDRAWN 401(탈퇴한 회원)")
    @DeleteMapping("/{installId}")
    public ResponseEntity<ApiResponse<Void>> unregister(
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member,
            @Parameter(description = "Firebase 설치 ID", example = "cXk2Lm9QR3a8bTzW1yN0pQ")
                    @PathVariable
                    @Pattern(regexp = INSTALL_ID_PATTERN)
                    String installId) {
        memberDeviceService.unregister(member.memberId(), installId);
        return ResponseEntity.ok(ApiResponse.ok(null));
    }
}
