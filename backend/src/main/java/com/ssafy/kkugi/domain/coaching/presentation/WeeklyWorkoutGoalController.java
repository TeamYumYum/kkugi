package com.ssafy.kkugi.domain.coaching.presentation;

import com.ssafy.kkugi.domain.coaching.application.WeeklyWorkoutGoalService;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 주간 운동 목표(REQ-COACH-16). 회원마다 목표가 하나라 자기 리소스 경로 {@code /me}를 쓴다(API 규약 2장). PUT은 처음이든 변경이든 같은 자리를
 * 고치므로 항상 200이다. 루틴과 따로 동작해, 폰은 루틴 설정이나 목표 안내 어디서든 부를 수 있다.
 */
@Tag(name = "Coaching")
@RestController
@RequestMapping("/api/v1/weekly-workout-goal")
@RequiredArgsConstructor
public class WeeklyWorkoutGoalController {

    private final WeeklyWorkoutGoalService service;

    @Operation(
            operationId = "getWeeklyWorkoutGoal",
            summary = "주간 운동 목표",
            description =
                    "이번 주와 다음 주에 적용되는 목표를 돌려준다. 정한 적이 없으면 configured=false이고 두 주는 null이다."
                            + " 오류: MEMBER_NOT_ONBOARDED(403) 온보딩 전 회원")
    @GetMapping("/me")
    public ResponseEntity<ApiResponse<WeeklyWorkoutGoalResponse>> get(
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        return ResponseEntity.ok(
                ApiResponse.ok(WeeklyWorkoutGoalResponse.from(service.get(member.memberId()))));
    }

    @Operation(
            operationId = "putWeeklyWorkoutGoal",
            summary = "주간 운동 목표 정하기",
            description =
                    "처음 정하면 이번 주는 1회(첫 주), 다음 주부터 고른 횟수다. 그 뒤 바꾸면 이번 주는 그대로이고 다음 주부터 적용된다."
                            + " 다음 주가 오기 전에 다시 바꾸면 마지막 값이 남는다. 처음이든 변경이든 200과 바뀐 목표를 돌려준다."
                            + " 오류: WEEKLY_WORKOUT_GOAL_OUT_OF_RANGE(400) 1~7 밖의 정수,"
                            + " INVALID_INPUT(400) 값이 없거나 정수가 아님, MEMBER_NOT_ONBOARDED(403) 온보딩 전 회원")
    @PutMapping("/me")
    public ResponseEntity<ApiResponse<WeeklyWorkoutGoalResponse>> put(
            @Valid @RequestBody WeeklyWorkoutGoalPutRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        return ResponseEntity.ok(
                ApiResponse.ok(
                        WeeklyWorkoutGoalResponse.from(
                                service.set(member.memberId(), request.targetCount()))));
    }
}
