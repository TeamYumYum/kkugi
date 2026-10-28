package com.ssafy.kkugi.domain.member.presentation;

import com.ssafy.kkugi.domain.member.application.MemberOnboardingService;
import com.ssafy.kkugi.domain.member.application.MemberProfileService;
import com.ssafy.kkugi.domain.member.application.MemberWithdrawalService;
import com.ssafy.kkugi.domain.member.presentation.dto.request.OnboardingRequest;
import com.ssafy.kkugi.domain.member.presentation.dto.request.ProfileAvatarRequest;
import com.ssafy.kkugi.domain.member.presentation.dto.request.ProfileUpdateRequest;
import com.ssafy.kkugi.domain.member.presentation.dto.response.MemberProfileResponse;
import com.ssafy.kkugi.global.response.ApiResponse;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 회원 온보딩과 프로필. HTTP 경계만 맡고 변환만 한다(ADR-0021). 회원은 토큰에서만 얻는다(API 규약 2·6장). */
@Tag(name = "Member", description = "온보딩과 프로필. 상세는 docs/design/models/member.md")
@RestController
@RequestMapping("/api/v1/members")
@RequiredArgsConstructor
public class MemberController {

    private final MemberOnboardingService memberOnboardingService;
    private final MemberProfileService memberProfileService;
    private final MemberWithdrawalService memberWithdrawalService;

    @Operation(
            summary = "온보딩 완료",
            description =
                    "닉네임, 건강 목표, 신체 정보를 받아 온보딩을 마치고 프로필을 돌려준다. 한 번만 할 수 있다."
                            + " 오류: MEMBER_ALREADY_ONBOARDED 409(이미 마침), INVALID_INPUT 400(빠진 항목·모르는 값),"
                            + " MEMBER_NICKNAME_LENGTH·MEMBER_NICKNAME_CHARACTER·MEMBER_HEIGHT_OUT_OF_RANGE·"
                            + "MEMBER_WEIGHT_OUT_OF_RANGE·MEMBER_BIRTH_DATE_IN_FUTURE·MEMBER_UNDER_MIN_AGE 400,"
                            + " UNAUTHORIZED 401, MEMBER_WITHDRAWN 401(탈퇴한 회원), NOT_FOUND 404(토큰의 회원이 없음)")
    @PostMapping("/me/onboarding")
    public ResponseEntity<ApiResponse<MemberProfileResponse>> completeOnboarding(
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member,
            @Valid @RequestBody OnboardingRequest request) {
        MemberProfileResponse response =
                MemberProfileResponse.from(
                        memberOnboardingService.completeOnboarding(
                                member.memberId(), request.toCommand()));
        return ResponseEntity.ok(ApiResponse.ok(response));
    }

    @Operation(
            summary = "내 프로필 조회",
            description =
                    "닉네임, 건강 목표, 신체 정보, 프로필 그림, 온보딩 시각을 돌려준다. startWeightKg는 온보딩 때 입력한 시작 체중이고,"
                            + " 현재 몸무게는 GET /api/v1/weight-records/latest로 읽는다."
                            + " 오류: MEMBER_NOT_ONBOARDED 403(온보딩 전 회원이거나 토큰의 회원이 없음), UNAUTHORIZED 401")
    @GetMapping("/me/profile")
    public ResponseEntity<ApiResponse<MemberProfileResponse>> getProfile(
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        MemberProfileResponse response =
                MemberProfileResponse.from(memberProfileService.getProfile(member.memberId()));
        return ResponseEntity.ok(ApiResponse.ok(response));
    }

    @Operation(
            summary = "내 프로필 수정",
            description =
                    "여섯 항목을 받아 프로필을 통째로 바꾸고 바뀐 프로필을 돌려준다. 몸무게는 받지 않고 시작 체중은 그대로다."
                            + " 몸무게를 바꾸려면 PUT /api/v1/weight-records/{recordedOn}으로 체중을 기록한다."
                            + " 오류: INVALID_INPUT 400(빠진 항목·모르는 값·1900-01-01보다 이른 생년월일),"
                            + " MEMBER_NICKNAME_LENGTH·MEMBER_NICKNAME_CHARACTER·MEMBER_HEIGHT_OUT_OF_RANGE·"
                            + "MEMBER_BIRTH_DATE_IN_FUTURE·MEMBER_UNDER_MIN_AGE 400,"
                            + " MEMBER_NOT_ONBOARDED 403(온보딩 전 회원이거나 토큰의 회원이 없음), UNAUTHORIZED 401")
    @PutMapping("/me/profile")
    public ResponseEntity<ApiResponse<MemberProfileResponse>> updateProfile(
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member,
            @Valid @RequestBody ProfileUpdateRequest request) {
        MemberProfileResponse response =
                MemberProfileResponse.from(
                        memberProfileService.updateProfile(member.memberId(), request.toCommand()));
        return ResponseEntity.ok(ApiResponse.ok(response));
    }

    @Operation(
            summary = "내 프로필 그림 변경",
            description =
                    "정해진 꾸기 그림 중 하나를 받아 프로필 그림만 바꾸고 바뀐 프로필을 돌려준다. 다른 프로필 항목은 그대로다."
                            + " 오류: INVALID_INPUT 400(빠진 값·목록에 없는 그림),"
                            + " MEMBER_NOT_ONBOARDED 403(온보딩 전 회원이거나 토큰의 회원이 없음), UNAUTHORIZED 401")
    @PutMapping("/me/profile/avatar")
    public ResponseEntity<ApiResponse<MemberProfileResponse>> changeAvatar(
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member,
            @Valid @RequestBody ProfileAvatarRequest request) {
        MemberProfileResponse response =
                MemberProfileResponse.from(
                        memberProfileService.changeAvatar(member.memberId(), request.avatar()));
        return ResponseEntity.ok(ApiResponse.ok(response));
    }

    @Operation(
            summary = "탈퇴",
            description =
                    "회원을 탈퇴시키고 그 회원의 리프레시 토큰을 모두 폐기한다. 개인 데이터는 지워지고, 같은 소셜 계정으로 다시 로그인하면 새 회원이 된다."
                            + " 온보딩 전 회원도 부를 수 있고, 이미 탈퇴했어도 성공한다. 이미 발급한 액세스 토큰으로 다른 API를 부르면"
                            + " MEMBER_WITHDRAWN 401이다. 오류: UNAUTHORIZED 401, NOT_FOUND 404(토큰의 회원 행이 없음)")
    @DeleteMapping("/me")
    public ResponseEntity<ApiResponse<Void>> withdraw(
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        memberWithdrawalService.withdraw(member.memberId());
        return ResponseEntity.ok(ApiResponse.ok(null));
    }
}
