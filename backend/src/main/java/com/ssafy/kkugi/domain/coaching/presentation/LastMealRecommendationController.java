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
}
