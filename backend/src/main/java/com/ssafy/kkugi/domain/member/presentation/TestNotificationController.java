package com.ssafy.kkugi.domain.member.presentation;

import com.ssafy.kkugi.domain.member.application.TestNotificationSender;
import com.ssafy.kkugi.global.response.ApiResponse;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 알림 수신 시험 발송(S15P31E101-362 플랜 U4 A). backend 서버가 운영 겸용 한 대뿐이라 확인하는 동안만 켜고 바로 끈다(배포 Runbook FCM
 * 절). {@code kkugi.fcm.test-send-enabled=true}인 환경에서만 빈이 등록되고, 꺼진 환경에서는 이 경로가 404다. 로그인한 회원 자기 폰에만
 * 보낸다. 폰이나 웹이 쓰는 API가 아니라서 계약에 넣지 않는다.
 */
@Tag(name = "Member")
@RestController
@ConditionalOnProperty(prefix = "kkugi.fcm", name = "test-send-enabled", havingValue = "true")
@RequiredArgsConstructor
public class TestNotificationController {

    private final TestNotificationSender testNotificationSender;

    @Operation(
            summary = "내 폰으로 시험 알림 보내기 (수신 확인 동안만 켜는 경로)",
            description =
                    "로그인한 회원이 등록한 폰들에 고정 문구의 시험 알림을 보낸다. 발송은 비동기라 응답은 바로 온다."
                            + " 서비스 계정 키가 없으면 보내지 않는다. 오류: MEMBER_NOT_ONBOARDED 403, UNAUTHORIZED 401,"
                            + " MEMBER_WITHDRAWN 401")
    @PostMapping("/api/v1/members/me/test-notification")
    public ResponseEntity<ApiResponse<Void>> send(
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        testNotificationSender.sendTo(member.memberId());
        return ResponseEntity.ok(ApiResponse.ok(null));
    }
}
