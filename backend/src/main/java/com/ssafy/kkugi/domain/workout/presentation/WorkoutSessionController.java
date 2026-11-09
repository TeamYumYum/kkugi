package com.ssafy.kkugi.domain.workout.presentation;

import com.ssafy.kkugi.domain.workout.application.WorkoutSessionService;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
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
@RequestMapping(value = "/api/v1/workout-sessions", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
public class WorkoutSessionController {
    private final WorkoutSessionService service;

    @Operation(
            operationId = "uploadWorkoutSession",
            summary = "완료 운동 기록 업로드",
            description =
                    "폰이 끝난 운동 기록을 올린다. clientUuid로 멱등하다: 새 기록은 201, 같은 내용의 재전송은 200으로 같은 세션 ID를 돌려준다. newRecords는 이번 저장에서 세운 PR 목록이다. 기준선과 재전송은 빈 목록이다. 백그라운드 전송은 네트워크 오류·429·500·502·503·504만 자동 재시도하고 4xx는 재시도하지 않는다. 최초 저장 경합은 500으로 나가며 재전송하면 200으로 판정된다. 오류: INVALID_INPUT(400) 본문 구조·수치·시각·완료 세트·없는 종목, UNAUTHORIZED(401), MEMBER_NOT_ONBOARDED(403), WORKOUT_SESSION_CONTENT_CONFLICT(409) 같은 ID의 다른 내용, WORKOUT_SESSION_DELETED(409) 삭제된 ID, WORKOUT_SESSION_CLIENT_UUID_CONFLICT(409) 다른 회원의 ID, WORKOUT_SCHEDULE_ALREADY_COMPLETED(409) 이미 완료된 일정.")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "201",
            description = "새로 저장했다. Location에 서버 세션 주소가 있다",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "같은 ID·같은 내용이 이미 저장되어 있다",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "400",
            description = "INVALID_INPUT",
            content =
                    @Content(
                            mediaType = "application/json",
                            schema = @Schema(ref = "#/components/schemas/ApiResponseVoid")))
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
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "409",
            description =
                    "WORKOUT_SESSION_CONTENT_CONFLICT 또는 WORKOUT_SESSION_DELETED 또는 WORKOUT_SESSION_CLIENT_UUID_CONFLICT 또는 WORKOUT_SCHEDULE_ALREADY_COMPLETED",
            content =
                    @Content(
                            mediaType = "application/json",
                            schema = @Schema(ref = "#/components/schemas/ApiResponseVoid")))
    @PostMapping
    public ResponseEntity<ApiResponse<WorkoutSessionUploadResponse>> upload(
            @Valid @RequestBody WorkoutSessionUploadRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        var data = request.toData();
        var result = service.store(member.memberId(), request.clientUuid(), data);
        var body =
                ApiResponse.ok(
                        WorkoutSessionUploadResponse.from(
                                result, request.clientUuid(), data.totalVolumeKg()));
        return switch (result.status()) {
            case CREATED ->
                    ResponseEntity.created(
                                    URI.create("/api/v1/workout-sessions/" + result.sessionId()))
                            .body(body);
            case REPLAY -> ResponseEntity.ok(body);
            case CONTENT_CONFLICT ->
                    throw new BusinessException(ErrorCode.WORKOUT_SESSION_CONTENT_CONFLICT);
            case DELETED -> throw new BusinessException(ErrorCode.WORKOUT_SESSION_DELETED);
            case OWNER_MISMATCH ->
                    throw new BusinessException(ErrorCode.WORKOUT_SESSION_CLIENT_UUID_CONFLICT);
        };
    }
}
