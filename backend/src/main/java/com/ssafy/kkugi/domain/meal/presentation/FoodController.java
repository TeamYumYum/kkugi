package com.ssafy.kkugi.domain.meal.presentation;

import com.ssafy.kkugi.domain.meal.application.FoodSearchService;
import com.ssafy.kkugi.domain.meal.application.MemberFoodService;
import com.ssafy.kkugi.domain.meal.presentation.dto.request.FoodSearchRequest;
import com.ssafy.kkugi.domain.meal.presentation.dto.request.MemberFoodCreateRequest;
import com.ssafy.kkugi.domain.meal.presentation.dto.response.FoodResponse;
import com.ssafy.kkugi.domain.meal.presentation.dto.response.FoodSearchResponse;
import com.ssafy.kkugi.global.response.ApiResponse;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Meal")
@RestController
@RequestMapping("/api/v1/foods")
@RequiredArgsConstructor
public class FoodController {

    private final FoodSearchService foodSearchService;
    private final MemberFoodService memberFoodService;

    /**
     * 음식 검색(REQ-MEAL-06). 공용 음식과 요청한 회원의 개인 음식을 찾는다. 찾는 음식이 없으면 빈 목록이고, 회원은 이름만 직접 입력하거나 개인 음식을
     * 만든다.
     *
     * <p>메서드 이름이 OpenAPI operationId가 된다. 운동 검색의 {@code search}와 겹치면 springdoc이 한쪽에 번호를 붙여 생성 클라이언트
     * 이름이 바뀌므로 다른 이름을 쓴다.
     */
    @Operation(
            summary = "음식 검색",
            description =
                    "이름이나 업체명에 검색어가 들어 있는 음식 목록을 공백과 대소문자를 무시하고 찾는다."
                            + " 공용 음식과 요청한 회원의 개인 음식(owned=true)만 나온다."
                            + " 이름의 정확 일치, 앞부분 일치, 부분 일치, 업체명만 일치 순으로 페이지 조회한다."
                            + " 한 페이지는 최대 20개이며 결과가 없으면 빈 배열이다."
                            + " 오류: INVALID_INPUT(400) keyword가 없거나 공백뿐이거나 50자 초과,"
                            + " MEMBER_NOT_ONBOARDED(403) 온보딩 전 회원")
    @GetMapping
    public ResponseEntity<ApiResponse<FoodSearchResponse>> searchFoods(
            @Valid @ParameterObject @ModelAttribute FoodSearchRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        FoodSearchResponse response =
                FoodSearchResponse.from(
                        foodSearchService.search(
                                member.memberId(),
                                request.keyword(),
                                request.page(),
                                request.size()));
        return ResponseEntity.ok(ApiResponse.ok(response));
    }

    @Operation(
            operationId = "createMemberFood",
            summary = "개인 음식 만들기",
            description =
                    "음식 목록에 없는 음식을 만든 회원만 보는 개인 음식으로 만든다(S15P31E101-656). 영양은 1회 섭취량 기준으로 받고"
                            + " 서버가 100g당 영양으로 바꾼다. 칼로리는 필수이고 탄수화물·단백질·지방은 없으면 0이다. 새 clientUuid면"
                            + " 201이다. 같은 회원의 같은 clientUuid면 이미 만든 음식을 200으로 돌려준다(내용은 비교하지 않는다)."
                            + " 오류: INVALID_INPUT(400) 필수 값 누락, 이름이 공백 제거 뒤 1-50자가 아님, servingGrams가 1-5000이"
                            + " 아님, 음수 영양, 100g당 900kcal 초과, 탄·단·지 합이 servingGrams 초과, CONFLICT(409) 다른 회원이"
                            + " 쓴 clientUuid, MEMBER_NOT_ONBOARDED(403) 온보딩 전 회원")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "201",
            description = "새로 만들었다. Location 헤더에 음식 주소가 있다")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "같은 clientUuid로 이미 만든 음식이다")
    @PostMapping
    public ResponseEntity<ApiResponse<FoodResponse>> createMemberFood(
            @Valid @RequestBody MemberFoodCreateRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        MemberFoodService.Created result =
                memberFoodService.create(
                        member.memberId(),
                        request.clientUuid(),
                        request.name(),
                        request.servingGrams(),
                        request.kcal(),
                        request.carbohydrateG(),
                        request.proteinG(),
                        request.fatG());
        ApiResponse<FoodResponse> body = ApiResponse.ok(FoodResponse.from(result.food()));
        if (result.created()) {
            return ResponseEntity.created(URI.create("/api/v1/foods/" + result.food().id()))
                    .body(body);
        }
        return ResponseEntity.ok(body);
    }

    @Operation(
            operationId = "hideMemberFood",
            summary = "개인 음식 숨기기",
            description =
                    "자기 개인 음식을 검색과 새 식사에서 뺀다. 이미 기록한 식사는 그대로다. 이미 숨긴 음식을 다시 숨기면 그대로 두고"
                            + " 200이다. 되돌리지 않는다. 오류: INVALID_INPUT(400) 음식 ID 형식 오류, NOT_FOUND(404) 없는 음식이거나"
                            + " 공용 음식이거나 다른 회원의 음식, MEMBER_NOT_ONBOARDED(403) 온보딩 전 회원")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "숨겼거나 이미 숨긴 음식이다. data는 null이다")
    @DeleteMapping("/{foodId}")
    public ResponseEntity<ApiResponse<Void>> hideMemberFood(
            @Parameter(description = "음식 ID", example = "42") @PathVariable long foodId,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        memberFoodService.hide(member.memberId(), foodId);
        return ResponseEntity.ok(ApiResponse.ok(null));
    }
}
