package com.ssafy.kkugi.domain.meal.presentation;

import com.ssafy.kkugi.domain.growth.application.FirstRecordBadgeAwarder;
import com.ssafy.kkugi.domain.growth.application.FirstRecordBadgeQuery;
import com.ssafy.kkugi.domain.growth.application.GrowthBadge;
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
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 식사 기록(REQ-MEAL-06·07·13). 로그인한 회원 자신의 식사만 다룬다(REQ-NF-02). */
@Slf4j
@Tag(name = "Meal")
@RestController
@RequestMapping("/api/v1/meals")
@RequiredArgsConstructor
public class MealController {

    private final MealCommandService mealCommandService;
    private final FirstRecordBadgeAwarder firstRecordBadgeAwarder;
    private final FirstRecordBadgeQuery firstRecordBadgeQuery;

    @Operation(
            operationId = "saveMeal",
            summary = "식사 저장(사진, 음식 목록, 직접 입력)",
            description =
                    "오늘 먹은 식사를 저장한다. 항목은 음식 목록의 음식(foodId와 grams)이나 목록에 없는 음식(foodName, 양과"
                            + " 영양 0)이고, 영양은 서버가 음식 목록으로 계산한다. 사진으로 기록하면 photoRecognitionId와 항목의"
                            + " candidateRegionNo와 candidateRank를 함께 보낸다. 영역의 1순위를 2·3순위나 다른 음식으로 바꾸거나 빼거나"
                            + " 후보에 없는 음식을 더할 수 있고, 응답의 photo.corrected가 그 결과다(양만 바꾸면 false). 원본 인식 결과는 바뀌지 않는다. 새 clientUuid면"
                            + " 만들고 201이다. 같은 회원의 같은 clientUuid면 clientRevision으로 처리하고 200이다. 높은 순번은"
                            + " 오늘 식사를 그 내용으로 고치고, 같은 순번의 같은 내용과 늦게 온 낮은 순번은 현재 식사를 그대로"
                            + " 돌려준다. newBadges는 이 기록으로 받은 첫 기록 뱃지 목록이다. 새 저장과 재전송 모두 같은 목록을 돌려주고, 받은 것이 없으면"
                            + " 빈 목록이다. 누적 뱃지는 담지 않고 푸시로 알린다. clientUuid는 만들 때의 사진 인식에 묶인다. 정의하지 않은 필드는 무시한다. 오류:"
                            + " MEAL_EATEN_AT_OUT_OF_RANGE(400) 한국 시간 오늘 0시부터 지금까지가 아님, MEAL_ITEM_REQUIRED(400)"
                            + " 음식이 없음, INVALID_INPUT(400) 필수 값 누락이나 형식 오류, 영역 번호나 순번이 1 미만, 둘 중 하나만 보냄, 이름이 공백 제거 뒤"
                            + " 1-50자가 아님, 없거나 제공하지 않는 foodId, foodId에 grams가 없거나 1-5000이 아님, 회원의 사진"
                            + " 인식이 아님, 사진 인식에 없는 (candidateRegionNo, candidateRank)나 한 영역에서 항목 둘, MEAL_PAST_DAY_LOCKED(409) 높은"
                            + " 순번으로 지난 날짜의 식사를 고침, MEAL_CLIENT_UUID_CONFLICT(409) 다른 회원이 쓴 clientUuid,"
                            + " MEAL_CLIENT_REVISION_CONFLICT(409) 같은 순번에 다른 내용, MEAL_PHOTO_RECOGNITION_CONFLICT(409)"
                            + " 다른 식사가 이미 쓴 사진 인식이거나 같은 clientUuid에 다른 사진 인식,"
                            + " MEAL_ALREADY_DELETED(409) 이미 지운 식사는 저장 순번과 관계없이 재전송을 거절한다,"
                            + " MEMBER_NOT_ONBOARDED(403) 온보딩 전 회원")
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
        // 새 저장과 재전송 모두 같은 목록을 돌려준다. 응답을 받지 못한 앱이 다시 보내도 첫 기록 뱃지를 알 수 있다(플랜 D5)
        List<GrowthBadge> newBadges = firstRecordBadges(member.memberId(), result.createdAt());
        ApiResponse<MealResponse> body =
                ApiResponse.ok(MealResponse.from(result.meal(), newBadges));
        if (result.created()) {
            return ResponseEntity.created(URI.create("/api/v1/meals/" + result.meal().id()))
                    .body(body);
        }
        return ResponseEntity.ok(body);
    }

    /**
     * 이 식사로 받은 첫 기록 뱃지를 돌려준다. 저장 트랜잭션이 끝난 뒤에 부르고 여기서 트랜잭션을 열지 않는다. 지급기는 트랜잭션 밖 호출을 전제한다(ADR-0008).
     *
     * <p>먼저 첫 기록 지급을 시도한다. 지급기는 지급한 뱃지를 돌려주지 않고, 응답은 획득 사실을 조회해 만든다. 그래서 Growth 이벤트 핸들러가 먼저 지급했어도
     * 응답이 같다(S15P31E101-790 플랜 D5). 누적 뱃지는 Growth 이벤트 핸들러가 지급하고 푸시로 알린다(플랜 D6).
     *
     * <p>지급 시도나 조회가 실패해도 저장 응답은 정상으로 나간다. 식사는 이미 커밋됐으므로 뱃지 때문에 저장이 실패한 것처럼 보이면 안 된다(플랜 D2). 지급기는
     * 미지급 조회나 지급 저장에 실패하면 예외를 던진다. 그때는 조회하지 않고 빈 목록을 돌려준다. 조회하면 Growth 이벤트 핸들러와의 순서에 따라 응답이 달라지기
     * 때문이다. 놓친 지급은 Growth 이벤트 핸들러가 다시 전달받아 준다.
     */
    private List<GrowthBadge> firstRecordBadges(Long memberId, LocalDateTime mealCreatedAt) {
        try {
            firstRecordBadgeAwarder.award(memberId, "DIET");
        } catch (RuntimeException e) {
            log.error("식사를 저장한 뒤 첫 기록 뱃지 지급에 실패했다. 식사는 저장되어 있다. memberId={}", memberId, e);
            return List.of();
        }
        try {
            return firstRecordBadgeQuery.earnedSince(memberId, "DIET", mealCreatedAt);
        } catch (RuntimeException e) {
            log.error("식사를 저장한 뒤 첫 기록 뱃지 조회에 실패했다. 식사는 저장되어 있다. memberId={}", memberId, e);
            return List.of();
        }
    }
}
