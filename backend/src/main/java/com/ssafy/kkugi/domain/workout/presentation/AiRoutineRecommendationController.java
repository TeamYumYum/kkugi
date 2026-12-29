package com.ssafy.kkugi.domain.workout.presentation;

import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommendationService;
import com.ssafy.kkugi.global.response.ApiResponse;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 설문 기반 AI 루틴 추천(REQ-WORKOUT-01, D54, S15P31E101-573). */
@Tag(name = "Workout")
@RestController
@RequestMapping(
        value = "/api/v1/routine-recommendations/ai",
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
public class AiRoutineRecommendationController {
    private final AiRoutineRecommendationService service;

    @Operation(
            operationId = "getAiRoutineRecommendationUsage",
            summary = "AI 루틴 추천 사용 현황",
            description =
                    "이번 주(한국 시간 월-일)에 받은 횟수, 남은 횟수(무료와 이용권의 합), 이용권 잔액, 다음 초기화 시각, 이번 주 추천 목록을 준다. 남은 횟수가 0이면 버튼을 막는다. 추천 받기 응답을 못 받았으면 목록의 마지막 추천을 다시 보기로 연다. 오류: UNAUTHORIZED(401), MEMBER_NOT_ONBOARDED(403).")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "사용 현황",
            useReturnTypeSchema = true)
    @GetMapping
    public ResponseEntity<ApiResponse<AiRoutineRecommendationUsageResponse>> usage(
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        return ResponseEntity.ok(
                ApiResponse.ok(
                        AiRoutineRecommendationUsageResponse.from(
                                service.usage(member.memberId()))));
    }

    @Operation(
            operationId = "createAiRoutineRecommendation",
            summary = "AI 루틴 추천 받기",
            deprecated = true,
            description =
                    "새 앱은 작업 경로(createAiRoutineRecommendationJob, getAiRoutineRecommendationJob)를 쓴다. 이 경로는 작업을 등록하고 최대 55초 기다린다. 설문과 회원 프로필(성별, 체중, 활동량)로 AI 추천을 만든다. 서버는 작업이 끝나기를 최대 55초 기다리고, 넘으면 503으로 답한다. 이 503은 작업을 취소하지 않는다. 작업이 나중에 끝나면 추천이 저장되고 주 5회에 센다. 결과는 사용 현황의 마지막 추천에서 찾는다. 앱은 이 요청만 읽기 제한을 70초로 둔다. 무료 횟수(주 5회)를 먼저 쓰고, 다 쓰면 이용권을 하나 쓴다. 추천을 받았을 때만 센다. 종목 이름만 주고 세트·횟수·휴식은 주지 않는다. 멱등이 아니므로 자동 재시도하지 않는다. 응답을 못 받았으면 사용 현황의 마지막 추천을 다시 본다. 오류: INVALID_INPUT(400) 범위·길이·중복 선택·집중과 제외 겹침·CUSTOM과 직접 입력의 짝·집중할 부위의 후보 없음·빼고 나면 후보 없음, UNAUTHORIZED(401), MEMBER_NOT_ONBOARDED(403) 프로필 없음, WORKOUT_AI_RECOMMENDATION_IN_PROGRESS(409) 같은 회원의 추천이 진행 중(자동 재시도하지 않고 사용 현황으로 결과를 찾는다), WORKOUT_AI_RECOMMENDATION_LIMIT_EXCEEDED(429) 이번 주 무료 5회와 이용권을 모두 사용, WORKOUT_AI_RECOMMENDATION_UNAVAILABLE(503) AI 실패·결과 확인 실패·시도 소진·후보 400개 초과(횟수를 세지 않는다) 또는 55초 대기 초과(작업은 이어서 진행되어, 끝나면 횟수에 센다).")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "400",
            description = "INVALID_INPUT: 설문 규칙 위반",
            content =
                    @Content(
                            mediaType = "application/json",
                            schema = @Schema(ref = "#/components/schemas/ApiResponseVoid")))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "409",
            description = "WORKOUT_AI_RECOMMENDATION_IN_PROGRESS: 같은 회원의 추천이 진행 중이다",
            content =
                    @Content(
                            mediaType = "application/json",
                            schema = @Schema(ref = "#/components/schemas/ApiResponseVoid")))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "429",
            description = "WORKOUT_AI_RECOMMENDATION_LIMIT_EXCEEDED: 이번 주 무료 5회와 이용권을 모두 썼다",
            content =
                    @Content(
                            mediaType = "application/json",
                            schema = @Schema(ref = "#/components/schemas/ApiResponseVoid")))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "503",
            description =
                    "WORKOUT_AI_RECOMMENDATION_UNAVAILABLE: 추천을 만들지 못했거나 55초 안에 끝나지 않았다. 실패면 횟수는 그대로다. 55초 초과면 작업이 이어서 진행되고, 끝나면 추천이 저장되어 횟수에 센다. 결과는 사용 현황에서 찾는다",
            content =
                    @Content(
                            mediaType = "application/json",
                            schema = @Schema(ref = "#/components/schemas/ApiResponseVoid")))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "추천 결과",
            useReturnTypeSchema = true)
    @PostMapping
    public ResponseEntity<ApiResponse<AiRoutineRecommendationResponse>> recommend(
            @Valid @RequestBody AiRoutineRecommendationRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        return ResponseEntity.ok(
                ApiResponse.ok(
                        AiRoutineRecommendationResponse.from(
                                service.recommend(
                                        member.memberId(),
                                        request.toSurvey(),
                                        request.weightKg()))));
    }

    @Operation(
            operationId = "getAiRoutineRecommendation",
            summary = "AI 루틴 추천 다시 보기",
            description =
                    "만든 추천을 다시 본다. 설명(comment)은 저장하지 않아 null이다. 횟수를 쓰지 않는다. 오류: UNAUTHORIZED(401), MEMBER_NOT_ONBOARDED(403), WORKOUT_AI_RECOMMENDATION_NOT_FOUND(404) 없거나 다른 회원의 추천.")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "404",
            description = "WORKOUT_AI_RECOMMENDATION_NOT_FOUND",
            content =
                    @Content(
                            mediaType = "application/json",
                            schema = @Schema(ref = "#/components/schemas/ApiResponseVoid")))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "추천 결과",
            useReturnTypeSchema = true)
    @GetMapping("/{recommendationId}")
    public ResponseEntity<ApiResponse<AiRoutineRecommendationResponse>> get(
            @PathVariable Long recommendationId,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        return ResponseEntity.ok(
                ApiResponse.ok(
                        AiRoutineRecommendationResponse.from(
                                service.get(member.memberId(), recommendationId))));
    }

    @Operation(
            operationId = "saveAiRecommendedRoutines",
            summary = "AI 추천 루틴 저장",
            description =
                    "고른 AI 추천 루틴을 내 루틴에 새로 저장한다. 본문은 규칙 추천 저장과 같다. 세트·횟수·휴식은 AI 값이고, 종류(유산소 여부·기록 방식)가 다른 운동으로 바꾼 자리는 건강 목표의 보조 운동 기본값이다. 목표 무게는 0kg이다. 같은 추천을 다시 저장하면 루틴을 더한다. 모두 저장하거나 하나도 저장하지 않는다. 멱등 키가 없으므로 자동 재시도하지 않는다. 오류: INVALID_INPUT(400) 본문 구조·개수, WORKOUT_ROUTINE_INVALID(400) 모르는 키·같은 키·없는 자리·같은 자리·유산소 자리에 유산소가 아닌 운동, WORKOUT_ROUTINE_EXERCISE_UNAVAILABLE(400) 없거나 꺼진 운동, UNAUTHORIZED(401), MEMBER_NOT_ONBOARDED(403), WORKOUT_AI_RECOMMENDATION_NOT_FOUND(404) 없거나 다른 회원의 추천.")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "400",
            description =
                    "INVALID_INPUT 또는 WORKOUT_ROUTINE_INVALID 또는 WORKOUT_ROUTINE_EXERCISE_UNAVAILABLE",
            content =
                    @Content(
                            mediaType = "application/json",
                            schema = @Schema(ref = "#/components/schemas/ApiResponseVoid")))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "404",
            description = "WORKOUT_AI_RECOMMENDATION_NOT_FOUND",
            content =
                    @Content(
                            mediaType = "application/json",
                            schema = @Schema(ref = "#/components/schemas/ApiResponseVoid")))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "저장한 루틴 목록. 요청 순서와 같다",
            useReturnTypeSchema = true)
    @PostMapping("/{recommendationId}/routines")
    public ResponseEntity<ApiResponse<RoutineListResponse>> save(
            @PathVariable Long recommendationId,
            @Valid @RequestBody RoutineRecommendationSaveRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        return ResponseEntity.ok(
                ApiResponse.ok(
                        RoutineListResponse.from(
                                service.save(
                                        member.memberId(),
                                        recommendationId,
                                        request.toSelection()))));
    }
}
