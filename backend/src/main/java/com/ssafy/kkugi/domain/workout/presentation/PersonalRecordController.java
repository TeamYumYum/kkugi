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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 종목별 현재 PR 조회 API(REQ-WORKOUT-31, S15P31E101-563). PR은 운동 세션과 다른 자원이라 운동 기록 경로 아래에 두지 않는다. 쓰기는 운동
 * 저장이 맡으므로 조회만 둔다.
 */
@Tag(name = "Workout")
@RestController
@RequestMapping(value = "/api/v1/personal-records", produces = MediaType.APPLICATION_JSON_VALUE)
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
public class PersonalRecordController {
    private final WorkoutRecordQueryService queries;

    @Operation(
            operationId = "getPersonalRecords",
            summary = "종목별 현재 PR",
            description =
                    "본인의 그 종목 현재 PR을 반복 횟수 오름차순으로 돌려준다. 같은 반복 횟수에서 가장 무거운 기록 하나가 그 횟수의 현재 PR이고, 기준선으로 보관한 첫 기록도 가장 무거우면 함께 보여 준다. 종목 이름은 운동 카탈로그에서 읽는다. 아직 그 종목으로 세운 기록이 없으면 빈 배열로 200이다. 오류: INVALID_INPUT(400) exerciseId 누락·0 이하·형식 오류, 카탈로그에 없는 종목, UNAUTHORIZED(401), MEMBER_NOT_ONBOARDED(403).")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "그 종목의 횟수별 현재 PR",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "400",
            description = "INVALID_INPUT: exerciseId 누락·0 이하·형식 오류, 카탈로그에 없는 종목",
            content =
                    @Content(
                            mediaType = "application/json",
                            schema = @Schema(ref = "#/components/schemas/ApiResponseVoid")))
    @GetMapping
    public ResponseEntity<ApiResponse<PersonalRecordListResponse>> list(
            @Valid @ParameterObject @ModelAttribute PersonalRecordQueryRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        return ResponseEntity.ok(
                ApiResponse.ok(
                        PersonalRecordListResponse.from(
                                queries.currentPersonalRecords(
                                        member.memberId(), request.exerciseId()))));
    }
}
