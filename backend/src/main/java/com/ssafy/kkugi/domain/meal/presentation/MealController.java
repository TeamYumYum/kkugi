package com.ssafy.kkugi.domain.meal.presentation;

import com.ssafy.kkugi.domain.meal.application.MealCommandService;
import com.ssafy.kkugi.domain.meal.application.MealSaveResult;
import com.ssafy.kkugi.domain.meal.presentation.dto.request.MealSaveRequest;
import com.ssafy.kkugi.domain.meal.presentation.dto.response.MealResponse;
import com.ssafy.kkugi.global.response.ApiResponse;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 식사 기록(REQ-MEAL-06·07·13). 로그인한 회원 자신의 식사만 다룬다(REQ-NF-02). */
@Tag(name = "Meal")
@RestController
@RequestMapping("/api/v1/meals")
@RequiredArgsConstructor
public class MealController {

    private final MealCommandService mealCommandService;

    @Operation(
            operationId = "saveMeal",
            summary = "식사 저장(사진, 음식 목록, 직접 입력)",
            description =
                    "오늘 먹은 식사를 저장한다. 항목은 음식 목록의 음식(foodId와 grams)이나 목록에 없는 음식(foodName, 양과"
                            + " 영양 0)이고, 영양은 서버가 음식 목록으로 계산한다. 사진으로 기록하면 photoRecognitionId와 항목의"
                            + " candidateRank를 보낸다. 인식 후보의 음식을 바꾸거나 빼거나 후보에 없는 음식을 더할 수 있고, 응답의"
                            + " photo.corrected가 그 결과다(양만 바꾸면 false). 원본 인식 결과는 바뀌지 않는다. 새 clientUuid면"
                            + " 만들고 201이다. 같은 회원의 같은 clientUuid면 clientRevision으로 처리하고 200이다. 높은 순번은"
                            + " 오늘 식사를 그 내용으로 고치고, 같은 순번의 같은 내용과 늦게 온 낮은 순번은 현재 식사를 그대로"
                            + " 돌려준다. clientUuid는 만들 때의 사진 인식에 묶인다. 정의하지 않은 필드는 무시한다. 오류:"
                            + " MEAL_EATEN_AT_OUT_OF_RANGE(400) 한국 시간 오늘 0시부터 지금까지가 아님, MEAL_ITEM_REQUIRED(400)"
                            + " 음식이 없음, INVALID_INPUT(400) 필수 값 누락이나 형식 오류, 순번이 1 미만, 이름이 공백 제거 뒤"
                            + " 1-50자가 아님, 없거나 제공하지 않는 foodId, foodId에 grams가 없거나 1-5000이 아님, 회원의 사진"
                            + " 인식이 아님, 사진 인식에 없는 candidateRank나 같은 순번 두 번, MEAL_PAST_DAY_LOCKED(409) 높은"
                            + " 순번으로 지난 날짜의 식사를 고침, MEAL_CLIENT_UUID_CONFLICT(409) 다른 회원이 쓴 clientUuid,"
                            + " MEAL_CLIENT_REVISION_CONFLICT(409) 같은 순번에 다른 내용, MEAL_PHOTO_RECOGNITION_CONFLICT(409)"
                            + " 다른 식사가 이미 쓴 사진 인식이거나 같은 clientUuid에 다른 사진 인식, MEMBER_NOT_ONBOARDED(403)"
                            + " 온보딩 전 회원")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "201",
            description = "새로 저장했다. Location 헤더에 식사 주소가 있다")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description =
                    "같은 clientUuid의 식사가 있었다. 본문은 처리 뒤 현재 식사이며, 요청 순번이 적용되었는지는 clientRevision으로 안다")
    @PostMapping
    public ResponseEntity<ApiResponse<MealResponse>> save(
            @Valid @RequestBody MealSaveRequest request,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        MealSaveResult result = mealCommandService.save(request.toCommand(member.memberId()));
        ApiResponse<MealResponse> body = ApiResponse.ok(MealResponse.from(result.meal()));
        if (result.created()) {
            return ResponseEntity.created(URI.create("/api/v1/meals/" + result.meal().id()))
                    .body(body);
        }
        return ResponseEntity.ok(body);
    }
}
