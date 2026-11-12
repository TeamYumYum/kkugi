package com.ssafy.kkugi.domain.workout.presentation;

import com.ssafy.kkugi.domain.workout.application.WorkoutRecordQueryService;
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
import org.springframework.web.bind.annotation.*;

/**
 * 완료 운동 기록 조회 API(REQ-WORKOUT-28, S15P31E101-101). 종료한 기록은 수정·삭제하지 않으므로 삭제 operation을 두지 않는다
 * (REQ-WORKOUT-30·D46). 업로드(POST)는 S15P31E101-116의 컨트롤러가 같은 경로에서 맡는다.
 */
@Tag(name = "Workout")
@RestController
@RequestMapping(value = "/api/v1/workout-sessions", produces = MediaType.APPLICATION_JSON_VALUE)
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
public class WorkoutRecordController {
    private final WorkoutRecordQueryService queries;

    @Operation(
            operationId = "listWorkoutSessions",
            summary = "기간별 운동 기록 목록",
            description =
                    "운동 종료 시각의 한국 날짜가 양 끝을 포함한 기간 안인 본인 완료 기록을 종료 시각·세션 ID 오름차순으로 모두 돌려준다. 기간 상한이 크기를 제한하므로 페이징하지 않는다. 자정을 넘긴 운동은 종료한 날짜에 속한다. 자유 운동·루틴이 삭제된 기록도 포함하고 삭제 표식이 있는 기록은 제외한다. 항목마다 수행 종목 수(exerciseCount)와 그 기록이 세운 새 PR 종목(newRecordExercises)을 함께 준다. 오류: INVALID_INPUT(400) from·to 누락·형식 오류·from이 to보다 늦음, WORKOUT_SESSION_RANGE_INVALID(400) 기간이 366일을 넘음, UNAUTHORIZED(401), MEMBER_NOT_ONBOARDED(403).")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "기간 안의 본인 완료 기록 전체",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "400",
            description = "INVALID_INPUT 또는 WORKOUT_SESSION_RANGE_INVALID",
            content =
                    @Content(
                            mediaType = "application/json",
                            schema = @Schema(ref = "#/components/schemas/ApiResponseVoid")))
    @GetMapping
    public ResponseEntity<ApiResponse<WorkoutRecordListResponse>> list(
            @Valid @ParameterObject @ModelAttribute WorkoutRecordListRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        return ResponseEntity.ok(
                ApiResponse.ok(
                        WorkoutRecordListResponse.from(
                                queries.listItems(
                                        member.memberId(), request.from(), request.to()))));
    }

    @Operation(
            operationId = "getRecentWorkoutSets",
            summary = "종목별 최근 수행 기록",
            description =
                    "종목마다 그 종목을 마지막으로 수행한 본인 완료 기록의 종목 하나와 세트 전부를 돌려준다(D30 이전 기록). 종료 당시 구성에서 완료 세트가 하나 이상 있는 종목만 수행으로 보고, 시작 시각이 가장 늦은 기록(같으면 세션 ID가 큰 기록)을, 한 기록에 같은 종목이 여럿이면 순번이 앞선 것을 고른다. 기간 제한은 없고 삭제 표식이 있는 기록은 제외한다. 기록이 없는 종목은 결과에서 빠진다. 오류: INVALID_INPUT(400) exerciseIds 누락·빈 값·50개 초과·형식 오류, UNAUTHORIZED(401), MEMBER_NOT_ONBOARDED(403).")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "기록이 있는 종목의 최근 수행 기록",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "400",
            description = "INVALID_INPUT: exerciseIds 누락·빈 값·50개 초과·형식 오류",
            content =
                    @Content(
                            mediaType = "application/json",
                            schema = @Schema(ref = "#/components/schemas/ApiResponseVoid")))
    @GetMapping("/recent-sets")
    public ResponseEntity<ApiResponse<WorkoutRecentSetListResponse>> recentSets(
            @Valid @ParameterObject @ModelAttribute WorkoutRecentSetRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        return ResponseEntity.ok(
                ApiResponse.ok(
                        WorkoutRecentSetListResponse.from(
                                queries.recentByExercise(
                                        member.memberId(), request.exerciseIds()))));
    }

    @Operation(
            operationId = "getWorkoutSession",
            summary = "운동 기록 상세",
            description =
                    "본인 완료 기록 하나의 시작 당시 구성과 종료 당시 구성, 세트별 목표·실제값·상태를 돌려준다. 오류: INVALID_INPUT(400) 경로 ID 형식, UNAUTHORIZED(401), MEMBER_NOT_ONBOARDED(403), WORKOUT_SESSION_NOT_FOUND(404) 없음·타인·삭제 표식 기록.")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "완료 기록 상세",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "400",
            description = "INVALID_INPUT: 경로 ID 형식",
            content =
                    @Content(
                            mediaType = "application/json",
                            schema = @Schema(ref = "#/components/schemas/ApiResponseVoid")))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "404",
            description = "WORKOUT_SESSION_NOT_FOUND: 없음·타인·삭제 표식 기록",
            content =
                    @Content(
                            mediaType = "application/json",
                            schema = @Schema(ref = "#/components/schemas/ApiResponseVoid")))
    @GetMapping("/{sessionId}")
    public ResponseEntity<ApiResponse<WorkoutRecordDetailResponse>> get(
            @PathVariable Long sessionId,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        return ResponseEntity.ok(
                ApiResponse.ok(
                        WorkoutRecordDetailResponse.from(
                                queries.get(member.memberId(), sessionId))));
    }
}
