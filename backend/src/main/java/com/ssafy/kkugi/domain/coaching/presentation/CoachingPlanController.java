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
import org.springframework.web.bind.annotation.PutMapping;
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
                    "지금 적용 중인 목표 칼로리와 영양 비율, 재계산 대기 여부, 추천값과 직접 수정 범위, 조정 근거를 돌려준다. 홈은 recalcPending이 true면 다시 계산할지 묻는 안내를"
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
                            + " 다시 조회해 본다. 계산은 주간 재조정과 같은 방법이고, 기록이 부족하면 기본 공식으로 계산한다. 회원이 직접 고친 목표도"
                            + " 새로 계산한 목표로 바뀐다. data는 null이다. 오류: INVALID_INPUT(400) recalculate가 없거나 true·false로 읽을 수"
                            + " 없음, COACHING_RECALC_UNAVAILABLE(503) 계산 서버 실패(목표와 recalcPending 그대로, 다시 보내면 된다),"
                            + " CONFLICT(409) 계산하는 사이 계획이 바뀜(계획을 다시 조회한다), MEMBER_NOT_ONBOARDED(403) 온보딩 전 회원,"
                            + " UNAUTHORIZED(401) 로그인하지 않음")
    @PostMapping("/me/recalc-choice")
    public ResponseEntity<ApiResponse<Void>> chooseRecalc(
            @Valid @RequestBody RecalcChoiceRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        planService.choose(member.memberId(), request.recalculate());
        return ResponseEntity.ok(ApiResponse.ok(null));
    }

    @Operation(
            operationId = "changeCoachingPlanTarget",
            summary = "목표 칼로리 직접 수정",
            description =
                    "회원이 정한 목표 칼로리로 새 계획을 연다. 값은 계획 조회의 manualRange 안이어야 한다(추천값의 80% 이상 120% 이하, 성별 하한"
                            + " 이상). 오늘 하루 목표는 그대로이고 새 값은 내일 하루 목표부터 적용된다. 이후 주간 재조정은 이 값을 바꾸지 않고"
                            + " 추천값과 근거만 새로 남긴다. data는 바뀐 계획이다. 오류: COACHING_TARGET_OUT_OF_RANGE(400) 범위 밖,"
                            + " INVALID_INPUT(400) targetKcal이 없거나 정수가 아님, MEMBER_NOT_ONBOARDED(403) 온보딩 전 회원,"
                            + " UNAUTHORIZED(401) 로그인하지 않음")
    @PutMapping("/me/target")
    public ResponseEntity<ApiResponse<CoachingPlanResponse>> changeTarget(
            @Valid @RequestBody TargetChangeRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        return ResponseEntity.ok(
                ApiResponse.ok(
                        CoachingPlanResponse.from(
                                planService.changeTarget(
                                        member.memberId(), request.targetKcal()))));
    }
}
