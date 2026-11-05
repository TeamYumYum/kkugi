package com.ssafy.kkugi.domain.growth.presentation;

import com.ssafy.kkugi.domain.growth.application.BadgeAwarder;
import com.ssafy.kkugi.domain.growth.application.GrowthQueryService;
import com.ssafy.kkugi.domain.growth.presentation.dto.response.GrowthSummaryResponse;
import com.ssafy.kkugi.global.response.ApiResponse;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 성장 조회. HTTP 경계만 맡고 변환만 한다(ADR-0021). 회원은 토큰에서만 얻는다(API 규약 2·6장). */
@Tag(name = "Growth", description = "꾸기와 식단·운동 스트릭. 상세는 docs/design/models/growth.md")
@RestController
@RequestMapping("/api/v1/growth")
@RequiredArgsConstructor
public class GrowthController {

    private final GrowthQueryService growthQueryService;
    private final BadgeAwarder badgeAwarder;

    @Operation(
            summary = "내 성장 결과 조회",
            description =
                    "꾸기를 받았는지, 식단·운동 스트릭, 이번 주(한국 시간 월요일부터 오늘까지) 하루 판정 결과를 돌려준다."
                            + " today와 저장된 뱃지 정의·획득 시각(+09:00), 최근 최대 31일의 식단·주간 판정 path를 함께 반환한다."
                            + " 판정 없음과 미달성은 구분한다. 스트릭 판정은 조회가 만들지 않는다. 다만 첫 기록 뱃지는 이 조회에서 지급한다(S15P31E101-454). 운동 날짜는 Workout, 목표 도달 날짜는 Coaching 조회를 사용한다."
                            + " 꾸기를 받기 전이면 started=false와 0을 돌려준다. 오류: UNAUTHORIZED 401(토큰 없음·무효),"
                            + " MEMBER_NOT_ONBOARDED 403(온보딩 전 회원)")
    @GetMapping("/me")
    public ResponseEntity<ApiResponse<GrowthSummaryResponse>> me(
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        // 지급기를 조회 트랜잭션 밖에서 먼저 부른다. 안에서 부르면 한 요청이 연결을 둘 이상 쥔다(리뷰 R1 F1 · R2 F1)
        badgeAwarder.awardIfEligible(member.memberId());
        GrowthSummaryResponse response =
                GrowthSummaryResponse.from(growthQueryService.summary(member.memberId()));
        return ResponseEntity.ok(ApiResponse.ok(response));
    }
}
