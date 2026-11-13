package com.ssafy.kkugi.domain.coaching.presentation;

import com.ssafy.kkugi.domain.coaching.application.LastMealManualRunService;
import com.ssafy.kkugi.global.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 마지막 끼니 추천 관리자 수동 실행(S15P31E101-671). {@code kkugi.coaching.last-meal.manual-run-enabled=true}일 때만
 * 빈이 등록되고, 꺼지면 경로가 없다(D2). backend 서버는 운영 겸용 한 대뿐이라 시연·확인하는 동안만 켠다(배포 Runbook). ADMIN만 부른다(D1). 회원
 * ID를 본문에 받는 것은 관리자 API라서다(API 규약 6장). 시험·시연용이라 계약 파일에 넣지 않는다(D3).
 */
@Tag(name = "Admin")
@RestController
@RequestMapping(LastMealManualRunController.PATH)
@PreAuthorize("hasRole('ADMIN')")
@ConditionalOnProperty(
        prefix = "kkugi.coaching.last-meal",
        name = "manual-run-enabled",
        havingValue = "true")
@RequiredArgsConstructor
public class LastMealManualRunController {
    static final String PATH = "/api/v1/admin/last-meal-recommendations/run";

    private final LastMealManualRunService service;

    @Operation(
            operationId = "runLastMealRecommendationManually",
            summary = "마지막 끼니 추천 수동 실행(시연·확인할 때만 켬)",
            description =
                    "한 회원의 오늘 마지막 끼니 추천을 기준 시각(17:00)을 기다리지 않고 지금 만든다. 오늘 추천이 있으면 지우고 다시 만든다."
                            + " 만드는 과정(후보 계산·AI 선택·알림)과 다른 조건(식사 1회 이상, 남은 열량 상한, 저녁 식사 없음)은 배치와 같다."
                            + " 응답 status: RECOMMENDED 음식 추천, GOAL_MET 목표 채움(알림 없음), RETRY_PENDING AI 실패(다시 부른다)나 후보 없음(식사 기록이 바뀌어야 달라진다)."
                            + " 기존 추천을 지운 뒤 실패하면(409·500) 추천이 없는 채로 남는다. 같은 요청을 다시 부른다."
                            + " notified=true는 발송을 요청했다는 뜻이다."
                            + " 오류: CONFLICT(409) 열린 계획·하루 목표·오늘 식사 없음, 남은 열량 초과, 저녁 식사 있음, 다시 추천 진행 중,"
                            + " INVALID_INPUT(400) 형식 오류, FORBIDDEN(403) ADMIN이 아님, UNAUTHORIZED(401)")
    @PostMapping
    public ResponseEntity<ApiResponse<LastMealManualRunResponse>> run(
            @Valid @RequestBody LastMealManualRunRequest request) {
        return ResponseEntity.ok(
                ApiResponse.ok(LastMealManualRunResponse.from(service.run(request.memberId()))));
    }
}
