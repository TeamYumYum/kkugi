package com.ssafy.kkugi.domain.member.presentation;

import com.ssafy.kkugi.domain.member.application.MemberNotificationService;
import com.ssafy.kkugi.domain.member.presentation.dto.request.MemberNotificationListRequest;
import com.ssafy.kkugi.domain.member.presentation.dto.response.MemberNotificationPageResponse;
import com.ssafy.kkugi.domain.member.presentation.dto.response.UnreadNotificationCountResponse;
import com.ssafy.kkugi.global.response.ApiResponse;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 알림함(시안 G H4, S15P31E101-603 D9). HTTP 경계만 맡는다(ADR-0021). 온보딩 게이트 안에 있어 온보딩 전 회원은 403, 탈퇴 회원은
 * 401이다.
 */
@Tag(name = "Member", description = "온보딩과 프로필. 상세는 docs/design/models/member.md")
@RestController
@RequestMapping("/api/v1/members/me/notifications")
@RequiredArgsConstructor
public class MemberNotificationController {

    private static final String COMMON_ERRORS =
            " MEMBER_NOT_ONBOARDED 403(온보딩 전 회원), UNAUTHORIZED 401, MEMBER_WITHDRAWN 401(탈퇴한 회원)";

    private final MemberNotificationService notificationService;

    @Operation(
            summary = "알림함 목록",
            description =
                    "내게 보낸 알림을 보낸 시각 최신순으로 돌려준다. 같은 알림을 다시 보내면 한 건으로 남고 맨 위로 올라와 안 읽음이 된다."
                            + " 오류: INVALID_INPUT 400(page가 0-10000 밖, size가 1-100 밖),"
                            + COMMON_ERRORS)
    @GetMapping
    public ResponseEntity<ApiResponse<MemberNotificationPageResponse>> list(
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member,
            @Valid @ParameterObject @ModelAttribute MemberNotificationListRequest request) {
        return ResponseEntity.ok(
                ApiResponse.ok(
                        MemberNotificationPageResponse.from(
                                notificationService.list(
                                        member.memberId(), request.page(), request.size()))));
    }

    @Operation(summary = "안 읽은 알림 수", description = "홈 종 아이콘의 점에 쓴다. 오류:" + COMMON_ERRORS)
    @GetMapping("/unread-count")
    public ResponseEntity<ApiResponse<UnreadNotificationCountResponse>> unreadCount(
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        return ResponseEntity.ok(
                ApiResponse.ok(
                        new UnreadNotificationCountResponse(
                                notificationService.unreadCount(member.memberId()))));
    }

    @Operation(
            summary = "알림 읽음",
            description =
                    "그 알림을 읽음으로 한다. 이미 읽었으면 그대로 성공한다."
                            + " 오류: NOT_FOUND 404(없거나 다른 회원의 알림), INVALID_INPUT 400(ID 형식),"
                            + COMMON_ERRORS)
    @PostMapping("/{notificationId}/read")
    public ResponseEntity<ApiResponse<Void>> markRead(
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member,
            @Parameter(description = "알림 ID", example = "12") @PathVariable Long notificationId) {
        notificationService.markRead(member.memberId(), notificationId);
        return ResponseEntity.ok(ApiResponse.ok(null));
    }

    @Operation(summary = "알림 모두 읽음", description = "안 읽은 내 알림을 모두 읽음으로 한다. 오류:" + COMMON_ERRORS)
    @PostMapping("/read-all")
    public ResponseEntity<ApiResponse<Void>> markAllRead(
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        notificationService.markAllRead(member.memberId());
        return ResponseEntity.ok(ApiResponse.ok(null));
    }
}
