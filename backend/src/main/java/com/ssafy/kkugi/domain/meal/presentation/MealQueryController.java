package com.ssafy.kkugi.domain.meal.presentation;

import com.ssafy.kkugi.domain.meal.application.MealQueryService;
import com.ssafy.kkugi.domain.meal.presentation.dto.request.DailyMealsRequest;
import com.ssafy.kkugi.domain.meal.presentation.dto.response.DailyMealsResponse;
import com.ssafy.kkugi.domain.meal.presentation.dto.response.MealDetailResponse;
import com.ssafy.kkugi.global.response.ApiResponse;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 식사 조회(REQ-MEAL-08). 로그인한 회원 자신의 식사만 다룬다(REQ-NF-02). */
@Tag(name = "Meal")
@RestController
@RequestMapping("/api/v1/meals")
@RequiredArgsConstructor
public class MealQueryController {

    private final MealQueryService mealQueryService;

    @Operation(
            operationId = "getMeal",
            summary = "식사 상세",
            description =
                    "자기 식사 하나를 돌려준다. 식사 저장 응답의 Location이 이 주소다. 오류: NOT_FOUND(404) 없는 식사,"
                            + " 지운 식사, 다른 회원의 식사(존재를 드러내지 않는다), INVALID_INPUT(400) 식사 ID가 숫자가 아님,"
                            + " UNAUTHORIZED(401) 토큰 없음·무효, MEMBER_NOT_ONBOARDED(403) 온보딩 전 회원")
    @GetMapping("/{mealId}")
    public ResponseEntity<ApiResponse<MealDetailResponse>> get(
            @Parameter(description = "식사 ID", example = "42") @PathVariable long mealId,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        MealDetailResponse response =
                MealDetailResponse.from(mealQueryService.getMeal(member.memberId(), mealId));
        return ResponseEntity.ok(ApiResponse.ok(response));
    }

    @Operation(
            operationId = "listMealsByDate",
            summary = "날짜별 식사 목록과 하루 합계",
            description =
                    "식사한 시각의 한국 날짜가 date인 자기 식사를 시각 오름차순으로 돌려주고 하루 합계를 함께 담는다."
                            + " 지운 식사는 목록과 합계에서 빠진다. 기록이 없는 날은 빈 목록과 0 합계다. 조회할 수 있는 날짜는"
                            + " 1000-01-01부터 9999-12-30까지다. 오류: INVALID_INPUT(400) date가 없거나, 정확히 yyyy-MM-dd가"
                            + " 아니거나(뒤에 붙은 Z·+09:00 같은 오프셋 포함), 조회할 수 있는 범위 밖임,"
                            + " UNAUTHORIZED(401) 토큰 없음·무효, MEMBER_NOT_ONBOARDED(403) 온보딩 전 회원")
    @GetMapping
    public ResponseEntity<ApiResponse<DailyMealsResponse>> listByDate(
            @Valid @ParameterObject @ModelAttribute DailyMealsRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        DailyMealsResponse response =
                DailyMealsResponse.from(
                        mealQueryService.getDailyMeals(member.memberId(), request.date()));
        return ResponseEntity.ok(ApiResponse.ok(response));
    }
}
