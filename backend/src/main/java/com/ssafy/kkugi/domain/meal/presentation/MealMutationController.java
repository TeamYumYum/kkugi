package com.ssafy.kkugi.domain.meal.presentation;

import com.ssafy.kkugi.domain.meal.application.ChangedMeal;
import com.ssafy.kkugi.domain.meal.application.MealIdempotencyBegin;
import com.ssafy.kkugi.domain.meal.application.MealIdempotencyRequest;
import com.ssafy.kkugi.domain.meal.application.MealIdempotencyService;
import com.ssafy.kkugi.domain.meal.application.MealMutationService;
import com.ssafy.kkugi.domain.meal.presentation.dto.request.MealChangeRequest;
import com.ssafy.kkugi.domain.meal.presentation.dto.response.ChangedMealResponse;
import com.ssafy.kkugi.global.response.ApiResponse;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 오늘 식사의 수정·삭제(REQ-MEAL-09). 로그인한 회원 자신의 식사만 다룬다(REQ-NF-02). */
@Tag(name = "Meal")
@RestController
@RequestMapping("/api/v1/meals")
@RequiredArgsConstructor
public class MealMutationController {

    private final MealMutationService mealMutationService;
    private final MealIdempotencyService mealIdempotencyService;

    @Operation(
            operationId = "changeMeal",
            summary = "오늘 식사 수정",
            description =
                    "한국 시간으로 오늘 먹은 자기 식사의 시각, 식사 구분, 음식 전체를 바꾼다. 항목 목록은 보낸 것으로 통째로 바뀐다."
                            + " 음식 목록의 음식은 foodId와 grams를, 직접 입력한 음식은 foodName만 보낸다. 같은 음식 ID의 양을 바꾸면 원래 이름과 영양을 유지한다."
                            + " 새 음식 ID는 현재 제공 중인 목록에서 읽는다. 같은 본문을 다시 보내도 결과가 같다. 정의하지 않은 필드는 무시한다."
                            + " 사진 식사는 기존 사진 연결을 유지한다. 후보에서 온 항목에는 candidateRegionNo와 candidateRank를 함께 다시 보내며, 응답에 사진과 원본 인식 및 수정 여부가 들어 있다."
                            + " 오류: MEAL_EATEN_AT_OUT_OF_RANGE(400) 한국 시간 오늘 0시부터 지금까지가 아님,"
                            + " MEAL_ITEM_REQUIRED(400) 음식이 없음, INVALID_INPUT(400) 필수 값 누락이나 형식 오류, If-Match가 없거나 정수가 아님, 이름이 공백"
                            + " 제거 뒤 1-50자가 아님, 음식 필드 조합·ID·양 오류, 제공하지 않는 새 음식 ID,"
                            + " eatenAt이 1000-01-01부터 9999-12-30까지의 시각이 아님,"
                            + " NOT_FOUND(404) 없는 식사이거나 다른 회원의 식사,"
                            + " MEAL_PAST_DAY_LOCKED(409) 지난 날짜의 식사, MEAL_ALREADY_DELETED(409) 지운 식사,"
                            + " CONFLICT(409) 같은 식사의 다른 변경과 겹쳐 적용하지 못함(바뀐 것은 없으며 다시 보낸다),"
                            + " MEAL_VERSION_CONFLICT(409) 다른 요청이 이미 이 식사를 바꿈(본문에 현재 상태),"
                            + " MEMBER_NOT_ONBOARDED(403) 온보딩 전 회원, UNAUTHORIZED(401) 로그인하지 않음."
                            + " If-Match에는 마지막으로 본 식사 version을 보낸다. 버전이 같아야 적용되고, 다르면 바꾸지 않는다."
                            + " Idempotency-Key는 선택이다. 같은 키로 성공한 요청을 다시 보내면 처음 성공 응답을 그대로 주고 내용을 다시 쓰지 않는다."
                            + " 오류 추가: IDEMPOTENCY_KEY_CONFLICT(409) 같은 키로 다른 본문, IDEMPOTENCY_KEY_IN_PROGRESS(409) 같은 키가 아직 처리 중")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "고쳤다. 본문은 고친 뒤의 식사다")
    @PatchMapping("/{mealId}")
    public ResponseEntity<ApiResponse<ChangedMealResponse>> change(
            @Parameter(description = "식사 ID", example = "42") @PathVariable long mealId,
            @Parameter(
                            description = "마지막으로 본 식사 버전. 정수 또는 RFC 9110 ETag 따옴표(\"3\")",
                            required = true,
                            example = "0")
                    @RequestHeader("If-Match")
                    String ifMatch,
            @Valid @RequestBody MealChangeRequest request,
            @Parameter(description = "같은 요청을 다시 보낼 때 쓰는 키. 없으면 매번 새로 적용한다", required = false)
                    @RequestHeader(value = "Idempotency-Key", required = false)
                    String idempotencyKey,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        long expectedVersion = MealIfMatch.parse(ifMatch);
        MealIdempotencyRequest idempotency =
                idempotencyOf(
                        idempotencyKey,
                        "PATCH",
                        mealId,
                        expectedVersion,
                        writeFingerprint(request));
        if (idempotency != null) {
            MealIdempotencyBegin<ChangedMeal> begun =
                    mealIdempotencyService.beginChange(member.memberId(), idempotency);
            if (begun.replayed()) {
                return ResponseEntity.ok(ApiResponse.ok(ChangedMealResponse.from(begun.replay())));
            }
            idempotency = begun.lease();
        }
        try {
            ChangedMealResponse response =
                    ChangedMealResponse.from(
                            mealMutationService.change(
                                    request.toCommand(member.memberId(), mealId, expectedVersion),
                                    idempotency));
            return ResponseEntity.ok(ApiResponse.ok(response));
        } catch (RuntimeException e) {
            mealIdempotencyService.abort(member.memberId(), idempotency);
            throw e;
        }
    }

    @Operation(
            operationId = "deleteMeal",
            summary = "오늘 식사 삭제",
            description =
                    "한국 시간으로 오늘 먹은 자기 식사를 지운다. 지운 식사는 목록과 하루 합계에서 빠진다. 이미 지운 식사를 다시 지우면"
                            + " 버전과 관계없이 그대로 두고 200이다. If-Match에는 마지막으로 본 식사 version을 보낸다."
                            + " 오류: INVALID_INPUT(400) 식사 ID 형식 오류나 If-Match가 없거나 정수가 아님, NOT_FOUND(404) 없는 식사이거나"
                            + " 다른 회원의 식사, MEAL_PAST_DAY_LOCKED(409) 지난 날짜의 식사,"
                            + " MEAL_VERSION_CONFLICT(409) 다른 요청이 이미 이 식사를 바꿈(본문에 현재 상태),"
                            + " CONFLICT(409) 같은 식사의 다른 변경과 겹쳐 적용하지 못함(바뀐 것은 없으며 다시 보낸다),"
                            + " MEMBER_NOT_ONBOARDED(403) 온보딩 전 회원, UNAUTHORIZED(401) 로그인하지 않음."
                            + " Idempotency-Key는 선택이다. 같은 키로 성공한 삭제를 다시 보내면 처음과 같이 200이고 이미 지운 상태를 유지한다."
                            + " 오류 추가: IDEMPOTENCY_KEY_CONFLICT(409) 같은 키로 다른 본문, IDEMPOTENCY_KEY_IN_PROGRESS(409) 같은 키가 아직 처리 중")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(
            responseCode = "200",
            description = "지웠거나 이미 지운 식사다. data는 null이다")
    @DeleteMapping("/{mealId}")
    public ResponseEntity<ApiResponse<Void>> delete(
            @Parameter(description = "식사 ID", example = "42") @PathVariable long mealId,
            @Parameter(
                            description = "마지막으로 본 식사 버전. 정수 또는 RFC 9110 ETag 따옴표(\"3\")",
                            required = true,
                            example = "0")
                    @RequestHeader("If-Match")
                    String ifMatch,
            @Parameter(description = "같은 요청을 다시 보낼 때 쓰는 키. 없으면 매번 새로 적용한다", required = false)
                    @RequestHeader(value = "Idempotency-Key", required = false)
                    String idempotencyKey,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        long expectedVersion = MealIfMatch.parse(ifMatch);
        MealIdempotencyRequest idempotency =
                idempotencyOf(idempotencyKey, "DELETE", mealId, expectedVersion, "");
        if (idempotency != null) {
            MealIdempotencyBegin<Boolean> begun =
                    mealIdempotencyService.beginDelete(member.memberId(), idempotency);
            if (begun.replayed()) {
                return ResponseEntity.ok(ApiResponse.ok(null));
            }
            idempotency = begun.lease();
        }
        try {
            mealMutationService.delete(member.memberId(), mealId, expectedVersion, idempotency);
            return ResponseEntity.ok(ApiResponse.ok(null));
        } catch (RuntimeException e) {
            mealIdempotencyService.abort(member.memberId(), idempotency);
            throw e;
        }
    }

    private MealIdempotencyRequest idempotencyOf(
            String rawKey, String method, long mealId, long expectedVersion, String body) {
        String key = MealIdempotencyService.requireKey(rawKey);
        if (key == null) {
            return null;
        }
        return new MealIdempotencyRequest(
                key,
                MealIdempotencyService.fingerprint(
                        method, Long.toString(mealId), Long.toString(expectedVersion), body));
    }

    private String writeFingerprint(MealChangeRequest request) {
        return request.eatenAt() + "|" + request.mealType() + "|" + request.items();
    }
}
