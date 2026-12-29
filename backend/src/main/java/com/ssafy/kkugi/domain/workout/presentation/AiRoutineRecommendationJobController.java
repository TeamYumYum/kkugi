package com.ssafy.kkugi.domain.workout.presentation;

import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommendationJobService;
import com.ssafy.kkugi.global.response.ApiResponse;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** AI 루틴 추천 작업의 등록과 조회(S15P31E101-807 플랜 결정 2, 3). 추천은 워커가 만들고 앱은 조회로 결과를 받는다. */
@Tag(name = "Workout")
@RestController
@RequestMapping(
        value = "/api/v1/routine-recommendations/ai/jobs",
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
public class AiRoutineRecommendationJobController {
    private final AiRoutineRecommendationJobService jobs;

    @Operation(
            operationId = "createAiRoutineRecommendationJob",
            summary = "AI 루틴 추천 작업 등록",
            description =
                    "설문을 검사하고 추천 작업을 등록한 뒤 곧바로 202와 작업 ID를 준다. AI는 워커가 부른다. 앱은 작업 조회를 몇 초 간격으로 불러 SUCCEEDED나 FAILED가 될 때까지 기다린다. 등록 응답을 못 받았으면 같은 clientRequestId로 다시 보내도 된다. 같은 값이면 처음 만든 작업을 상태와 관계없이 202로 준다. 무료 횟수(주 5회)를 먼저 쓰고, 다 쓰면 이용권을 하나 쓴다. 추천을 받았을 때만 세고, FAILED는 세지 않으며 쓴 이용권을 돌려준다. 한도는 이번 주 받은 추천과 진행 중 작업을 합쳐 본다. 오류: INVALID_INPUT(400) clientRequestId 없음·범위·길이·중복 선택·집중과 제외 겹침·CUSTOM과 직접 입력의 짝·집중할 부위의 후보 없음·빼고 나면 후보 없음, UNAUTHORIZED(401), MEMBER_NOT_ONBOARDED(403) 프로필 없음, WORKOUT_AI_RECOMMENDATION_IN_PROGRESS(409) 다른 clientRequestId의 작업이 진행 중(그 작업의 결과는 사용 현황으로 찾는다), WORKOUT_AI_RECOMMENDATION_LIMIT_EXCEEDED(429) 이번 주 무료 5회와 이용권을 모두 사용, WORKOUT_AI_RECOMMENDATION_UNAVAILABLE(503) 운동 후보가 너무 많아 추천할 수 없음(횟수를 세지 않는다).")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "400",
            description = "INVALID_INPUT: 설문 규칙 위반",
            content =
                    @Content(
                            mediaType = "application/json",
                            schema = @Schema(ref = "#/components/schemas/ApiResponseVoid")))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "409",
            description = "WORKOUT_AI_RECOMMENDATION_IN_PROGRESS: 같은 회원의 다른 추천 작업이 진행 중이다",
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
            description = "WORKOUT_AI_RECOMMENDATION_UNAVAILABLE: 추천할 수 없다. 횟수는 그대로다",
            content =
                    @Content(
                            mediaType = "application/json",
                            schema = @Schema(ref = "#/components/schemas/ApiResponseVoid")))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "202",
            description = "등록한 작업. 같은 clientRequestId로 다시 보냈으면 처음 만든 작업이다",
            useReturnTypeSchema = true)
    @PostMapping
    public ResponseEntity<ApiResponse<AiRoutineRecommendationJobResponse>> create(
            @Valid @RequestBody AiRoutineRecommendationJobRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(
                        ApiResponse.ok(
                                AiRoutineRecommendationJobResponse.from(
                                        jobs.register(
                                                member.memberId(),
                                                request.clientRequestId(),
                                                request.toSurvey(),
                                                request.weightKg()))));
    }

    @Operation(
            operationId = "getAiRoutineRecommendationJob",
            summary = "AI 루틴 추천 작업 조회",
            description =
                    "작업 상태를 본다. 앱은 몇 초 간격으로 불러 SUCCEEDED면 result를, FAILED면 failureCode를 보여 준다. FAILED는 횟수를 세지 않는다. 끝난 작업은 7일 뒤 지워져 404가 된다. 오류: UNAUTHORIZED(401), MEMBER_NOT_ONBOARDED(403), WORKOUT_AI_RECOMMENDATION_JOB_NOT_FOUND(404) 없거나 다른 회원의 작업.")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "404",
            description = "WORKOUT_AI_RECOMMENDATION_JOB_NOT_FOUND",
            content =
                    @Content(
                            mediaType = "application/json",
                            schema = @Schema(ref = "#/components/schemas/ApiResponseVoid")))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "작업 상태",
            useReturnTypeSchema = true)
    @GetMapping("/{jobId}")
    public ResponseEntity<ApiResponse<AiRoutineRecommendationJobResponse>> get(
            @PathVariable Long jobId,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        return ResponseEntity.ok(
                ApiResponse.ok(
                        AiRoutineRecommendationJobResponse.from(
                                jobs.get(member.memberId(), jobId))));
    }
}
