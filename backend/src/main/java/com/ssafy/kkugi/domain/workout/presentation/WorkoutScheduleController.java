package com.ssafy.kkugi.domain.workout.presentation;

import com.ssafy.kkugi.domain.workout.application.WorkoutScheduleQueryService;
import com.ssafy.kkugi.domain.workout.application.WorkoutScheduleService;
import com.ssafy.kkugi.global.response.ApiResponse;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** 운동 일정 API(REQ-WORKOUT-03). 저장 규칙은 S15P31E101-118의 일정 서비스가 지키고 여기서는 HTTP로 노출만 한다. */
@Tag(name = "Workout")
@RestController
@RequestMapping(value = "/api/v1/workout-schedules", produces = MediaType.APPLICATION_JSON_VALUE)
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
public class WorkoutScheduleController {
    private final WorkoutScheduleService service;
    private final WorkoutScheduleQueryService queries;

    @Operation(
            operationId = "createWorkoutSchedule",
            summary = "운동 일정 예약",
            description =
                    "본인 루틴을 날짜에 예약한다. 같은 날 여러 일정을 둘 수 있다. 생성 멱등 키가 없으므로 POST 자동 재시도를 하지 않고 성공 응답 유실 시 기간 조회로 확인한다. 오류: INVALID_INPUT(400) 본문 구조·날짜 형식, WORKOUT_SCHEDULE_INVALID(400) 한국 날짜 오늘보다 이전, UNAUTHORIZED(401), MEMBER_NOT_ONBOARDED(403), WORKOUT_ROUTINE_NOT_FOUND(404) 없음 또는 타인 루틴.")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "201",
            description = "생성된 일정. Location에 일정 주소가 있다",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "400",
            description = "INVALID_INPUT 또는 WORKOUT_SCHEDULE_INVALID",
            content =
                    @Content(
                            mediaType = "application/json",
                            schema = @Schema(ref = "#/components/schemas/ApiResponseVoid")))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "404",
            description = "WORKOUT_ROUTINE_NOT_FOUND: 없음 또는 타인 루틴",
            content =
                    @Content(
                            mediaType = "application/json",
                            schema = @Schema(ref = "#/components/schemas/ApiResponseVoid")))
    @PostMapping
    public ResponseEntity<ApiResponse<WorkoutScheduleResponse>> create(
            @Valid @RequestBody WorkoutScheduleCreateRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        WorkoutScheduleResponse response =
                WorkoutScheduleResponse.from(
                        service.create(
                                member.memberId(), request.routineId(), request.scheduledDate()));
        return ResponseEntity.created(URI.create("/api/v1/workout-schedules/" + response.id()))
                .body(ApiResponse.ok(response));
    }

    @Operation(
            operationId = "listWorkoutSchedules",
            summary = "기간별 운동 일정 목록",
            description =
                    "양 끝을 포함한 기간 안의 본인 일정 전체를 예정일·일정 ID 오름차순으로 돌려준다. 폰이 앞으로의 일정 사본을 한 번에 받기 위한 페이징 예외 목록이며, 지난 미수행·완료·루틴이 삭제된 완료 일정도 포함한다. 루틴 텍스트는 routineId로 루틴 사본과 결합한다. 오류: INVALID_INPUT(400) from·to 누락·형식 오류·from이 to보다 늦음, WORKOUT_SCHEDULE_INVALID(400) 기간이 366일을 넘음, UNAUTHORIZED(401), MEMBER_NOT_ONBOARDED(403).")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "기간 안의 본인 일정 전체",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "400",
            description = "INVALID_INPUT 또는 WORKOUT_SCHEDULE_INVALID",
            content =
                    @Content(
                            mediaType = "application/json",
                            schema = @Schema(ref = "#/components/schemas/ApiResponseVoid")))
    @GetMapping
    public ResponseEntity<ApiResponse<WorkoutScheduleListResponse>> list(
            @Valid @ParameterObject @ModelAttribute WorkoutScheduleListRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        return ResponseEntity.ok(
                ApiResponse.ok(
                        WorkoutScheduleListResponse.from(
                                queries.findBetween(
                                        member.memberId(), request.from(), request.to()))));
    }

    @Operation(
            operationId = "moveWorkoutSchedule",
            summary = "운동 일정 날짜 이동",
            description =
                    "미완료 일정의 예정일을 바꾼다. 과거 날짜로도 옮길 수 있다. 오류: INVALID_INPUT(400) 본문 구조·날짜 형식·경로 ID 형식, WORKOUT_SCHEDULE_INVALID(400) 날짜 범위, UNAUTHORIZED(401), MEMBER_NOT_ONBOARDED(403), WORKOUT_SCHEDULE_NOT_FOUND(404) 없음 또는 타인 일정, WORKOUT_SCHEDULE_ALREADY_COMPLETED(409) 완료 기록이 연결된 일정.")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "이동한 일정",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "400",
            description = "INVALID_INPUT 또는 WORKOUT_SCHEDULE_INVALID",
            content =
                    @Content(
                            mediaType = "application/json",
                            schema = @Schema(ref = "#/components/schemas/ApiResponseVoid")))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "404",
            description = "WORKOUT_SCHEDULE_NOT_FOUND: 없음 또는 타인 일정",
            content =
                    @Content(
                            mediaType = "application/json",
                            schema = @Schema(ref = "#/components/schemas/ApiResponseVoid")))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "409",
            description = "WORKOUT_SCHEDULE_ALREADY_COMPLETED: 완료 기록이 연결된 일정",
            content =
                    @Content(
                            mediaType = "application/json",
                            schema = @Schema(ref = "#/components/schemas/ApiResponseVoid")))
    @PatchMapping("/{scheduleId}")
    public ResponseEntity<ApiResponse<WorkoutScheduleResponse>> move(
            @PathVariable Long scheduleId,
            @Valid @RequestBody WorkoutScheduleMoveRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        return ResponseEntity.ok(
                ApiResponse.ok(
                        WorkoutScheduleResponse.from(
                                service.move(
                                        member.memberId(), scheduleId, request.scheduledDate()))));
    }

    @Operation(
            operationId = "deleteWorkoutSchedule",
            summary = "미수행 운동 일정 삭제",
            description =
                    "완료 기록이 연결되지 않은 본인 일정을 삭제하고 data=null을 반환한다. 지난 미수행 일정도 삭제할 수 있다. 루틴과 완료 기록은 바뀌지 않는다. 오류: INVALID_INPUT(400) 경로 ID 형식, UNAUTHORIZED(401), MEMBER_NOT_ONBOARDED(403), WORKOUT_SCHEDULE_NOT_FOUND(404) 없음·타인·이미 삭제한 일정, WORKOUT_SCHEDULE_ALREADY_COMPLETED(409) 완료 기록이 연결된 일정.")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "삭제 성공. data=null",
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
            description = "WORKOUT_SCHEDULE_NOT_FOUND: 없음 또는 타인 일정",
            content =
                    @Content(
                            mediaType = "application/json",
                            schema = @Schema(ref = "#/components/schemas/ApiResponseVoid")))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "409",
            description = "WORKOUT_SCHEDULE_ALREADY_COMPLETED: 완료 기록이 연결된 일정",
            content =
                    @Content(
                            mediaType = "application/json",
                            schema = @Schema(ref = "#/components/schemas/ApiResponseVoid")))
    @DeleteMapping("/{scheduleId}")
    public ResponseEntity<ApiResponse<Void>> delete(
            @PathVariable Long scheduleId,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        service.delete(member.memberId(), scheduleId);
        return ResponseEntity.ok(ApiResponse.ok(null));
    }
}
