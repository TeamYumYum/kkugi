package com.ssafy.kkugi.domain.meal.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.global.error.GlobalExceptionHandler;
import com.ssafy.kkugi.global.response.ApiResponse;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.ResponseEntity;

class MealExceptionTest {

    // 플랜 S15P31E101-151 T18. 공통 ErrorCode에서 옮긴 넷은 코드와 상태가 그대로이고, 새 둘은 409다
    @ParameterizedTest
    @MethodSource("failures")
    void mealFailuresKeepPublicResponse(
            MealException failure, String code, int status, String message) {
        ResponseEntity<ApiResponse<Void>> response =
                new GlobalExceptionHandler().handleMeal(failure);

        assertThat(response.getStatusCode().value()).isEqualTo(status);
        assertThat(response.getBody().success()).isFalse();
        assertThat(response.getBody().data()).isNull();
        assertThat(response.getBody().error().code()).isEqualTo(code);
        assertThat(response.getBody().error().message()).isEqualTo(message);
    }

    static Stream<Arguments> failures() {
        return Stream.of(
                Arguments.of(
                        new MealException.EatenAtOutOfRange(),
                        "MEAL_EATEN_AT_OUT_OF_RANGE",
                        400,
                        "식사한 시각은 오늘 0시부터 지금까지만 정할 수 있다"),
                Arguments.of(
                        new MealException.ItemRequired(),
                        "MEAL_ITEM_REQUIRED",
                        400,
                        "식사에는 음식이 하나 이상 있어야 한다"),
                Arguments.of(
                        new MealException.PastDayLocked(),
                        "MEAL_PAST_DAY_LOCKED",
                        409,
                        "지난 날짜의 식사는 고치거나 지울 수 없다"),
                Arguments.of(
                        new MealException.AlreadyDeleted(),
                        "MEAL_ALREADY_DELETED",
                        409,
                        "이미 지운 식사다"),
                Arguments.of(
                        new MealException.ClientUuidConflict(),
                        "MEAL_CLIENT_UUID_CONFLICT",
                        409,
                        "다른 회원이 이미 쓴 식사 UUID다"),
                Arguments.of(
                        new MealException.ClientRevisionConflict(),
                        "MEAL_CLIENT_REVISION_CONFLICT",
                        409,
                        "같은 저장 순번으로 다른 내용을 보냈다"));
    }
}
