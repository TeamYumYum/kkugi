package com.ssafy.kkugi.domain.member.presentation;

import com.ssafy.kkugi.domain.member.application.MemberOnboardingService;
import com.ssafy.kkugi.domain.member.presentation.dto.request.OnboardingRequest;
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
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 회원 온보딩. HTTP 경계만 맡고 변환만 한다(ADR-0021). 회원은 토큰에서만 얻는다(API 규약 2·6장). */
@Tag(name = "Member", description = "온보딩과 프로필. 상세는 docs/design/models/member.md")
@RestController
@RequestMapping("/api/v1/members")
@RequiredArgsConstructor
public class MemberController {

    private final MemberOnboardingService memberOnboardingService;

    @Operation(
            summary = "온보딩 완료",
            description =
                    "닉네임, 건강 목표, 신체 정보를 받아 온보딩을 마치고 프로필을 돌려준다. 한 번만 할 수 있다."
                            + " 오류: MEMBER_ALREADY_ONBOARDED 409(이미 마침), INVALID_INPUT 400(빠진 항목·모르는 값),"
                            + " MEMBER_NICKNAME_LENGTH·MEMBER_NICKNAME_CHARACTER·MEMBER_HEIGHT_OUT_OF_RANGE·"
                            + "MEMBER_WEIGHT_OUT_OF_RANGE·MEMBER_BIRTH_DATE_IN_FUTURE·MEMBER_UNDER_MIN_AGE 400,"
                            + " UNAUTHORIZED 401, NOT_FOUND 404(토큰의 회원이 없음)")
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
}
