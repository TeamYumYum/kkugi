package com.ssafy.kkugi.domain.coaching.presentation;

import com.ssafy.kkugi.domain.coaching.application.LatestWeightService;
import com.ssafy.kkugi.domain.coaching.application.WeightRecordResult;
import com.ssafy.kkugi.domain.coaching.application.WeightRecordService;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import com.ssafy.kkugi.global.response.ApiResponse;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 체중 기록(REQ-COACH-10). 로그인한 회원 자신의 기록만 다룬다(REQ-NF-02). */
@Tag(name = "Coaching")
@RestController
@RequestMapping("/api/v1/weight-records")
@RequiredArgsConstructor
public class WeightRecordController {

    private final WeightRecordService weightRecordService;
    private final LatestWeightService latestWeightService;

    @Operation(
            operationId = "putWeightRecord",
            summary = "그날 체중 기록",
            description =
                    "그날 기록이 없으면 만들고 있으면 체중을 바꾼다. 만들면 201, 바꾸면 200이다. 날짜는 한국 시간 기준이다."
                            + " 오류: WEIGHT_OUT_OF_RANGE(400) 체중이 20-300kg 밖, WEIGHT_DATE_IN_FUTURE(400) 오늘보다 뒤 날짜,"
                            + " INVALID_INPUT(400) 체중이 없거나 날짜 형식이 틀리거나 1900-01-01보다 이른 날짜,"
                            + " MEMBER_NOT_ONBOARDED(403) 온보딩 전 회원")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "있던 기록의 체중을 바꿨다")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "201",
            description = "새로 기록했다. Location 헤더에 기록 주소가 있다")
    @PutMapping("/{recordedOn}")
    public ResponseEntity<ApiResponse<WeightRecordResponse>> put(
            @Parameter(description = "기록 날짜. yyyy-MM-dd", example = "2026-10-19")
                    @PathVariable
                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate recordedOn,
            @Valid @RequestBody WeightRecordPutRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        WeightRecordResult result =
                weightRecordService.record(member.memberId(), recordedOn, request.weightKg());
        ApiResponse<WeightRecordResponse> body =
                ApiResponse.ok(WeightRecordResponse.from(result.record()));
        if (result.created()) {
            return ResponseEntity.created(URI.create("/api/v1/weight-records/" + recordedOn))
                    .body(body);
        }
        return ResponseEntity.ok(body);
    }

    @Operation(
            operationId = "listWeightRecords",
            summary = "체중 기록 목록",
            description =
                    "기간 안의 자기 기록을 날짜 오름차순으로 돌려준다. 양 끝 날짜를 포함하고 기록이 없는 날은 빠진다."
                            + " 오류: INVALID_INPUT(400) from·to가 없거나, from이 to보다 늦거나, 기간이 366일을 넘음,"
                            + " MEMBER_NOT_ONBOARDED(403) 온보딩 전 회원")
    @GetMapping
    public ResponseEntity<ApiResponse<WeightRecordListResponse>> list(
            @Valid @ParameterObject @ModelAttribute WeightRecordListRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        WeightRecordListResponse response =
                WeightRecordListResponse.from(
                        weightRecordService.list(member.memberId(), request.from(), request.to()));
        return ResponseEntity.ok(ApiResponse.ok(response));
    }

    @Operation(
            operationId = "getLatestWeightRecord",
            summary = "현재 몸무게",
            description =
                    "가장 최근 날짜의 체중 기록을 돌려준다. 체중 기록이 하나도 없으면 온보딩 때 입력한 시작 체중과 recordedOn null을 돌려준다."
                            + " 오류: MEMBER_NOT_ONBOARDED(403) 온보딩 전 회원")
    @GetMapping("/latest")
    public ResponseEntity<ApiResponse<LatestWeightResponse>> latest(
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        LatestWeightResponse response =
                latestWeightService
                        .latest(member.memberId())
                        .map(LatestWeightResponse::from)
                        .orElseThrow(() -> new BusinessException(ErrorCode.MEMBER_NOT_ONBOARDED));
        return ResponseEntity.ok(ApiResponse.ok(response));
    }
}
