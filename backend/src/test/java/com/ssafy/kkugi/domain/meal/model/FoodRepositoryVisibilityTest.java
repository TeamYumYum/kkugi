package com.ssafy.kkugi.domain.meal.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.Query;

/**
 * 개인 음식이 다른 회원에게 나가지 않도록, 음식을 읽는 저장소 메서드는 모두 소유자 조건을 둔다(S15P31E101-656). DB는 행 단위로 접근을 막지 않으므로 이
 * 규칙은 쿼리에만 있다. 새 메서드를 더하면 소유자 조건을 넣거나, 소유자를 따로 확인하는 이유와 함께 아래 예외 목록에 올린다.
 */
class FoodRepositoryVisibilityTest {

    /** 소유자 조건 없이 읽어도 되는 메서드와 그 이유. */
    private static final Map<String, String> UNFILTERED =
            Map.of(
                    "save", "쓰기다",
                    "forgetOwner", "탈퇴 회원의 개인 음식만 갱신하는 쓰기다",
                    "findById", "개인 음식 숨기기에서만 쓰고 Food.hideBy가 소유자를 확인한다",
                    "findBySourceId", "개인 음식 생성 재시도 판별에서만 쓰고 MemberFoodService가 소유자를 확인한다");

    @Test
    void 음식을_읽는_메서드는_모두_소유자_조건을_둔다() {
        List<String> missing =
                Arrays.stream(FoodRepository.class.getDeclaredMethods())
                        .filter(method -> !UNFILTERED.containsKey(method.getName()))
                        .filter(method -> !filtersOwner(method))
                        .map(Method::getName)
                        .toList();

        assertThat(missing).as("소유자 조건이 없는 음식 조회").isEmpty();
    }

    @Test
    void 예외_목록에는_실제로_있는_메서드만_둔다() {
        List<String> declared =
                Arrays.stream(FoodRepository.class.getDeclaredMethods())
                        .map(Method::getName)
                        .toList();

        assertThat(declared).containsAll(UNFILTERED.keySet());
    }

    private static boolean filtersOwner(Method method) {
        Query query = method.getAnnotation(Query.class);
        return query != null && query.value().contains("ownerMemberId");
    }
}
