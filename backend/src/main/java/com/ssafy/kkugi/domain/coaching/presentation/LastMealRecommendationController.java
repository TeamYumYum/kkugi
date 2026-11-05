package com.ssafy.kkugi.domain.coaching.presentation;

import com.ssafy.kkugi.domain.coaching.application.LastMealRecommendationQueryService;
import com.ssafy.kkugi.global.response.ApiResponse;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** 로그인한 회원의 저장된 마지막 끼니 추천(S15P31E101-476 D8). */
@Tag(name = "Coaching")
@RestController
@RequestMapping("/api/v1/last-meal-recommendations")
@RequiredArgsConstructor
public class LastMealRecommendationController {
    private final LastMealRecommendationQueryService queries;
    private final com.ssafy.kkugi.domain.coaching.application.LastMealRefreshService refreshes;

    @Operation(
            operationId = "getLastMealRecommendation",
            summary = "마지막 끼니 추천 조회",
            description =
                    "자기 추천과 조회 시 숨김 여부를 돌려준다. 재시도 대기는 UNAVAILABLE로 표시한다."
                            + " 오류: INVALID_INPUT(400) 미래 날짜 또는 날짜 형식 오류,"
                            + " UNAUTHORIZED(401) 로그인 필요, MEMBER_NOT_ONBOARDED(403) 온보딩 전 회원")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "저장된 자기 추천",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "400",
            description = "INVALID_INPUT: 미래 날짜 또는 날짜 형식 오류",
            content =
                    @io.swagger.v3.oas.annotations.media.Content(
                            mediaType = "application/json",
                            schema =
                                    @io.swagger.v3.oas.annotations.media.Schema(
                                            ref = "#/components/schemas/ApiResponseVoid")))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "401",
            description = "UNAUTHORIZED: 로그인 필요",
            content =
                    @io.swagger.v3.oas.annotations.media.Content(
                            mediaType = "application/json",
                            schema =
                                    @io.swagger.v3.oas.annotations.media.Schema(
                                            ref = "#/components/schemas/ApiResponseVoid")))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "403",
            description = "MEMBER_NOT_ONBOARDED: 온보딩 필요",
            content =
                    @io.swagger.v3.oas.annotations.media.Content(
                            mediaType = "application/json",
                            schema =
                                    @io.swagger.v3.oas.annotations.media.Schema(
                                            ref = "#/components/schemas/ApiResponseVoid")))
    @GetMapping("/{date}")
    public ResponseEntity<ApiResponse<LastMealRecommendationResponse>> get(
            @Parameter(description = "추천 날짜. yyyy-MM-dd")
                    @PathVariable
                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate date,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        return ResponseEntity.ok(
                ApiResponse.ok(
                        LastMealRecommendationResponse.from(queries.get(member.memberId(), date))));
    }

    @Operation(
            operationId = "refreshLastMealRecommendation",
            summary = "마지막 끼니 다시 추천 접수",
            description =
                    "자기 추천을 비동기로 접수한다. 조회로 진행 상태를 확인한다. 오류: INVALID_INPUT(400), UNAUTHORIZED(401), MEMBER_NOT_ONBOARDED(403), LAST_MEAL_REFRESH_UNAVAILABLE(409), LAST_MEAL_REFRESH_IN_PROGRESS(409)")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "202",
            description = "다시 추천 접수 직후 상태. 실행기 거절 시 refreshing=false, lastRefreshResult=AI_FAILED",
            useReturnTypeSchema = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "400",
            description = "INVALID_INPUT: 미래 날짜 또는 날짜 형식 오류",
            content =
                    @io.swagger.v3.oas.annotations.media.Content(
                            mediaType = "application/json",
                            schema =
                                    @io.swagger.v3.oas.annotations.media.Schema(
                                            ref = "#/components/schemas/ApiResponseVoid")))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "401",
            description = "UNAUTHORIZED: 로그인 필요",
            content =
                    @io.swagger.v3.oas.annotations.media.Content(
                            mediaType = "application/json",
                            schema =
                                    @io.swagger.v3.oas.annotations.media.Schema(
                                            ref = "#/components/schemas/ApiResponseVoid")))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "403",
            description = "MEMBER_NOT_ONBOARDED: 온보딩 필요",
            content =
                    @io.swagger.v3.oas.annotations.media.Content(
                            mediaType = "application/json",
                            schema =
                                    @io.swagger.v3.oas.annotations.media.Schema(
                                            ref = "#/components/schemas/ApiResponseVoid")))
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "409",
            description =
                    "LAST_MEAL_REFRESH_UNAVAILABLE: 오늘 아님, 추천 없음, 숨김, 횟수 소진, 목표 채움, 남은 열량 상한 초과. LAST_MEAL_REFRESH_IN_PROGRESS: 진행 중",
            content =
                    @io.swagger.v3.oas.annotations.media.Content(
                            mediaType = "application/json",
                            schema =
                                    @io.swagger.v3.oas.annotations.media.Schema(
                                            ref = "#/components/schemas/ApiResponseVoid")))
    @PostMapping("/{date}/refresh")
    public ResponseEntity<ApiResponse<LastMealRecommendationResponse>> refresh(
            @Parameter(description = "추천 날짜. yyyy-MM-dd")
                    @PathVariable
                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate date,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        return ResponseEntity.status(org.springframework.http.HttpStatus.ACCEPTED)
                .body(
                        ApiResponse.ok(
                                LastMealRecommendationResponse.from(
                                        refreshes.refresh(member.memberId(), date))));
    }
}
