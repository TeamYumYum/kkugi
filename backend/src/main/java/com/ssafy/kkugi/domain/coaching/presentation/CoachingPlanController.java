package com.ssafy.kkugi.domain.coaching.presentation;

import com.ssafy.kkugi.domain.coaching.application.CoachingPlanService;
import com.ssafy.kkugi.global.response.ApiResponse;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 코칭 계획(REQ-COACH-17). 회원마다 열린 계획이 하나라 자기 리소스 경로 {@code /me}를 쓰고, 상태를 바꾸는 행위는 하위 POST다(API 규약 2장).
 */
@Tag(name = "Coaching")
@RestController
@RequestMapping("/api/v1/coaching-plan")
@RequiredArgsConstructor
public class CoachingPlanController {

    private final CoachingPlanService planService;

    @Operation(
            operationId = "getCoachingPlan",
            summary = "지금 코칭 계획",
            description =
                    "지금 적용 중인 목표 칼로리와 영양 비율, 재계산 대기 여부를 돌려준다. 홈은 recalcPending이 true면 다시 계산할지 묻는 안내를"
                            + " 띄운다. 계획이 아직 없으면 지금 프로필로 만들어 돌려준다."
                            + " 오류: MEMBER_NOT_ONBOARDED(403) 온보딩 전 회원, UNAUTHORIZED(401) 로그인하지 않음")
    @GetMapping("/me")
    public ResponseEntity<ApiResponse<CoachingPlanResponse>> get(
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        return ResponseEntity.ok(
                ApiResponse.ok(CoachingPlanResponse.from(planService.current(member.memberId()))));
    }

    @Operation(
            operationId = "chooseCoachingPlanRecalc",
            summary = "목표 칼로리 다시 계산 선택",
            description =
                    "프로필을 고친 뒤 홈 안내에서 고른 결과를 보낸다. recalculate=true면 지금 프로필과 최신 체중으로 목표 칼로리를 다시 계산해"
                            + " 오늘부터 적용한다(오늘 하루 목표도 바뀐다). 안내가 없어도 언제든 다시 계산한다."
                            + " false면 목표는 그대로 두고 안내만 닫는다. 어느 쪽이든 recalcPending은 false가 되고, 결과는 계획과 오늘 요약을"
                            + " 다시 조회해 본다. data는 null이다. 오류: INVALID_INPUT(400) recalculate가 없거나 true·false로 읽을 수 없음,"
                            + " MEMBER_NOT_ONBOARDED(403) 온보딩 전 회원, UNAUTHORIZED(401) 로그인하지 않음")
    @PostMapping("/me/recalc-choice")
    public ResponseEntity<ApiResponse<Void>> chooseRecalc(
            @Valid @RequestBody RecalcChoiceRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        planService.choose(member.memberId(), request.recalculate());
        return ResponseEntity.ok(ApiResponse.ok(null));
    }
}
