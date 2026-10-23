package com.ssafy.kkugi.domain.workout.presentation;

import com.ssafy.kkugi.domain.workout.application.RoutineQueryService;
import com.ssafy.kkugi.domain.workout.application.RoutineService;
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
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Workout")
@RestController
@RequestMapping(value = "/api/v1/routines", produces = MediaType.APPLICATION_JSON_VALUE)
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
public class RoutineController {
    private final RoutineService service;
    private final RoutineQueryService queries;

    @Operation(
            operationId = "createRoutine",
            summary = "루틴 생성",
            description =
                    "회원 자신의 루틴을 생성한다. 생성 멱등 키가 없으므로 POST 자동 재시도를 하지 않는다. 성공 응답 유실 시 목록으로 확인한다. 오류: INVALID_INPUT(400) 본문 구조, WORKOUT_ROUTINE_INVALID(400) 이름·구성·목표·휴식·하위 ID, WORKOUT_ROUTINE_EXERCISE_UNAVAILABLE(400) 신규 종목 선택 불가, UNAUTHORIZED(401), MEMBER_NOT_ONBOARDED(403).")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "201",
            description = "생성된 전체 루틴. Location에 상세 주소가 있다",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "400",
            description =
                    "INVALID_INPUT 또는 WORKOUT_ROUTINE_INVALID 또는 WORKOUT_ROUTINE_EXERCISE_UNAVAILABLE",
            content =
                    @Content(
                            mediaType = "application/json",
                            schema = @Schema(ref = "#/components/schemas/ApiResponseVoid")))
    @PostMapping
    public ResponseEntity<ApiResponse<RoutineResponse>> create(
            @Valid @RequestBody RoutineSaveRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        RoutineResponse response =
                RoutineResponse.from(service.create(member.memberId(), request.toCommand()));
        return ResponseEntity.created(URI.create("/api/v1/routines/" + response.id()))
                .body(ApiResponse.ok(response));
    }

    @Operation(
            operationId = "listRoutines",
            summary = "전체 루틴 목록",
            description =
                    "폰 전체 사본을 한 번에 수신하기 위한 페이징 예외 목록이다. 본인의 전체 구성만 루틴 ID 오름차순으로 반환한다. 텍스트는 exerciseId로 카탈로그와 결합한다. 오류: UNAUTHORIZED(401), MEMBER_NOT_ONBOARDED(403).")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "본인의 전체 루틴 목록",
            useReturnTypeSchema = true)
    @GetMapping
    public ResponseEntity<ApiResponse<RoutineListResponse>> list(
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        return ResponseEntity.ok(
                ApiResponse.ok(RoutineListResponse.from(queries.list(member.memberId()))));
    }

    @Operation(
            operationId = "getRoutine",
            summary = "루틴 상세",
            description =
                    "본인의 전체 루틴 구성을 반환한다. 오류: INVALID_INPUT(400) 경로 ID 형식, UNAUTHORIZED(401), MEMBER_NOT_ONBOARDED(403), WORKOUT_ROUTINE_NOT_FOUND(404) 없음 또는 타인 루틴.")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "400",
            description = "INVALID_INPUT: 경로 ID 형식",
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
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "상세 루틴",
            useReturnTypeSchema = true)
    @GetMapping("/{routineId}")
    public ResponseEntity<ApiResponse<RoutineResponse>> get(
            @PathVariable Long routineId,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        return ResponseEntity.ok(
                ApiResponse.ok(RoutineResponse.from(queries.get(member.memberId(), routineId))));
    }

    @Operation(
            operationId = "replaceRoutine",
            summary = "루틴 전체 수정",
            description =
                    "전체 구성을 교체하며 나중에 처리한 입력이 적용된다. 유지·재정렬할 항목은 routineExerciseId를 보내고 신규 항목은 생략/null로 보낸다. 빠진 항목은 삭제한다. 세트 목표 복사는 targets에 같은 목표를 추가해 처리한다. 오류: INVALID_INPUT(400) 구조·경로 형식, WORKOUT_ROUTINE_INVALID(400) 이름·구성·목표·휴식·하위 참조, WORKOUT_ROUTINE_EXERCISE_UNAVAILABLE(400) 신규 종목 선택 불가, UNAUTHORIZED(401), MEMBER_NOT_ONBOARDED(403), WORKOUT_ROUTINE_NOT_FOUND(404) 없음 또는 타인 루틴.")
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
            description = "WORKOUT_ROUTINE_NOT_FOUND: 없음 또는 타인 루틴",
            content =
                    @Content(
                            mediaType = "application/json",
                            schema = @Schema(ref = "#/components/schemas/ApiResponseVoid")))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "교체한 전체 루틴",
            useReturnTypeSchema = true)
    @PutMapping("/{routineId}")
    public ResponseEntity<ApiResponse<RoutineResponse>> replace(
            @PathVariable Long routineId,
            @Valid @RequestBody RoutineSaveRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        return ResponseEntity.ok(
                ApiResponse.ok(
                        RoutineResponse.from(
                                service.replace(
                                        member.memberId(), routineId, request.toCommand()))));
    }

    @Operation(
            operationId = "deleteRoutine",
            summary = "루틴 삭제",
            description =
                    "본인의 루틴을 삭제하고 data=null을 반환한다. 오류: INVALID_INPUT(400) 경로 ID 형식, UNAUTHORIZED(401), MEMBER_NOT_ONBOARDED(403), WORKOUT_ROUTINE_NOT_FOUND(404) 없음·타인·이미 삭제한 루틴. 미시작 일정 정리는 일정 연동 서비스가 담당한다.")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "400",
            description = "INVALID_INPUT: 경로 ID 형식",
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
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "삭제 성공. data=null",
            useReturnTypeSchema = true)
    @DeleteMapping("/{routineId}")
    public ResponseEntity<ApiResponse<Void>> delete(
            @PathVariable Long routineId,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        service.delete(member.memberId(), routineId);
        return ResponseEntity.ok(ApiResponse.ok(null));
    }
}
