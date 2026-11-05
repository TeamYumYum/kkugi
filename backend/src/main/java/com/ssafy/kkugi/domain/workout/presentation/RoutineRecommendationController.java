package com.ssafy.kkugi.domain.workout.presentation;

import com.ssafy.kkugi.domain.workout.application.RoutineRecommendationService;
import com.ssafy.kkugi.global.response.ApiResponse;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 주간 목표 루틴 추천(REQ-WORKOUT-32, S15P31E101-489). */
@Tag(name = "Workout")
@RestController
@RequestMapping(
        value = "/api/v1/routine-recommendations",
        produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
@io.swagger.v3.oas.annotations.responses.ApiResponse(
        responseCode = "401",
        description = "UNAUTHORIZED: 인증 필요",
        content =
                @Content(
                        mediaType = "application/json",
                        schema = @Schema(ref = "#/components/schemas/ApiResponseVoid")))
@io.swagger.v3.oas.annotations.responses.ApiResponse(
        responseCode = "403",
        description = "MEMBER_NOT_ONBOARDED: 온보딩 필요",
        content =
                @Content(
                        mediaType = "application/json",
                        schema = @Schema(ref = "#/components/schemas/ApiResponseVoid")))
public class RoutineRecommendationController {
    private final RoutineRecommendationService service;

    @Operation(
            operationId = "previewRoutineRecommendation",
            summary = "루틴 추천 미리보기",
            description =
                    "주당 횟수와 운동 방식으로 추천 묶음을 고르고 회원 프로필의 건강 목표를 적용한다. 종목 이름만 주고 세트·횟수·휴식은 주지 않는다. 꺼진 운동의 자리는 빠진다. 저장하지 않는다. 오류: INVALID_INPUT(400) 쿼리 누락·범위·형식, UNAUTHORIZED(401), MEMBER_NOT_ONBOARDED(403).")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "400",
            description = "INVALID_INPUT: 쿼리 누락·범위·형식",
            content =
                    @Content(
                            mediaType = "application/json",
                            schema = @Schema(ref = "#/components/schemas/ApiResponseVoid")))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "추천 묶음",
            useReturnTypeSchema = true)
    @GetMapping
    public ResponseEntity<ApiResponse<RoutineRecommendationResponse>> preview(
            @Valid @ParameterObject @ModelAttribute RoutineRecommendationRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        return ResponseEntity.ok(
                ApiResponse.ok(
                        RoutineRecommendationResponse.from(
                                service.preview(
                                        member.memberId(),
                                        request.timesPerWeek(),
                                        request.style()))));
    }

    @Operation(
            operationId = "saveRecommendedRoutines",
            summary = "추천 루틴 저장",
            description =
                    "고른 추천 루틴을 내 루틴에 새로 저장한다. 세트·횟수·휴식은 서버가 원래 자리와 실제 운동으로 채우고 목표 무게는 0kg이다. 모두 저장하거나 하나도 저장하지 않는다. 기존 루틴은 바꾸지 않고, 응답에는 이번에 만든 루틴만 온다. 종목 순서는 요청 배열 순서다. 멱등 키가 없으므로 POST 자동 재시도를 하지 않는다. 성공 응답 유실 시 루틴 목록으로 확인한다. 오류: INVALID_INPUT(400) 본문 구조·개수, WORKOUT_ROUTINE_INVALID(400) 모르는 키·같은 키·없는 자리·같은 자리·유산소 자리에 유산소가 아닌 운동, WORKOUT_ROUTINE_EXERCISE_UNAVAILABLE(400) 없거나 꺼진 운동, UNAUTHORIZED(401), MEMBER_NOT_ONBOARDED(403).")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "400",
            description =
                    "INVALID_INPUT 또는 WORKOUT_ROUTINE_INVALID 또는 WORKOUT_ROUTINE_EXERCISE_UNAVAILABLE",
            content =
                    @Content(
                            mediaType = "application/json",
                            schema = @Schema(ref = "#/components/schemas/ApiResponseVoid")))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "저장한 루틴 목록. 요청 순서와 같다",
            useReturnTypeSchema = true)
    @PostMapping("/routines")
    public ResponseEntity<ApiResponse<RoutineListResponse>> save(
            @Valid @RequestBody RoutineRecommendationSaveRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        return ResponseEntity.ok(
                ApiResponse.ok(
                        RoutineListResponse.from(
                                service.save(member.memberId(), request.toSelection()))));
    }
}
