package com.ssafy.kkugi.domain.meal.presentation;

import com.ssafy.kkugi.domain.meal.application.FoodSearchService;
import com.ssafy.kkugi.domain.meal.presentation.dto.request.FoodSearchRequest;
import com.ssafy.kkugi.domain.meal.presentation.dto.response.FoodSearchResponse;
import com.ssafy.kkugi.global.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Meal")
@RestController
@RequestMapping("/api/v1/foods")
@RequiredArgsConstructor
public class FoodController {

    private final FoodSearchService foodSearchService;

    /**
     * 음식 검색(REQ-MEAL-06). 찾는 음식이 없으면 빈 목록이고, 회원은 이름만 직접 입력해 기록한다.
     *
     * <p>메서드 이름이 OpenAPI operationId가 된다. 운동 검색의 {@code search}와 겹치면 springdoc이 한쪽에 번호를 붙여 생성 클라이언트
     * 이름이 바뀌므로 다른 이름을 쓴다.
     */
    @Operation(
            summary = "음식 검색",
            description =
                    "이름이나 업체명에 검색어가 들어 있는 음식 목록을 공백과 대소문자를 무시하고 찾는다."
                            + " 이름의 정확 일치, 앞부분 일치, 부분 일치, 업체명만 일치 순으로 페이지 조회한다."
                            + " 한 페이지는 최대 20개이며 결과가 없으면 빈 배열이다."
                            + " 오류: INVALID_INPUT(400) keyword가 없거나 공백뿐이거나 50자 초과,"
                            + " MEMBER_NOT_ONBOARDED(403) 온보딩 전 회원")
    @GetMapping
    public ResponseEntity<ApiResponse<FoodSearchResponse>> searchFoods(
            @Valid @ParameterObject @ModelAttribute FoodSearchRequest request) {
        FoodSearchResponse response =
                FoodSearchResponse.from(
                        foodSearchService.search(
                                request.keyword(), request.page(), request.size()));
        return ResponseEntity.ok(ApiResponse.ok(response));
    }
}
