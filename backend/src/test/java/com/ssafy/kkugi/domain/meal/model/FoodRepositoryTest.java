package com.ssafy.kkugi.domain.meal.model;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;

// 음식 검색 쿼리의 일치와 정렬(REQ-MEAL-06). H2에 음식을 직접 넣는다(테스트에서는 Flyway가 꺼져 있다).
// 검색어는 FoodSearchService가 만드는 것과 같은 모양(소문자, ! 이스케이프)으로 넘긴다.
// 정렬은 Jira S15P31E101-77의 기본값인 이름순이다. H2는 코드 포인트 순이고 운영 MySQL은 utf8mb4_0900_ai_ci 순이라
// 기호가 섞인 이름은 순서가 다를 수 있으므로 여기서는 한글 이름만 쓴다.
@SpringBootTest
@Transactional
class FoodRepositoryTest {

    @Autowired private FoodRepository foodRepository;
    @Autowired private EntityManager entityManager;

    @Test
    void 이름에_검색어가_들어_있는_제공_중인_음식만_찾는다() {
        save("김밥", true);
        save("참치김밥", true);
        save("김치", true);
        save("김밥말이", false);

        assertThat(search("김밥")).containsExactly("김밥", "참치김밥");
    }

    @Test
    void 검색어와_같거나_검색어로_시작하는_이름을_앞세우지_않고_이름순이다() {
        save("참치김밥", true);
        save("김밥말이", true);
        save("김밥", true);
        save("꼬마김밥", true);
        save("김밥구이", true);
        save("고추김밥", true);

        assertThat(search("김밥")).containsExactly("고추김밥", "김밥", "김밥구이", "김밥말이", "꼬마김밥", "참치김밥");
    }

    @Test
    void 이름이_같으면_ID순이다() {
        Food first = foodRepository.save(food("S-1", "김밥", true));
        Food second = foodRepository.save(food("S-2", "김밥", true));
        entityManager.flush();

        assertThat(foodRepository.search("%김밥%", PageRequest.of(0, 20)).getContent())
                .extracting(Food::getId)
                .containsExactly(first.getId(), second.getId());
    }

    @Test
    void 한_글자로_찾는다() {
        save("밥", true);
        save("김밥", true);
        save("국수", true);

        assertThat(search("밥")).containsExactly("김밥", "밥");
    }

    @Test
    void 퍼센트와_밑줄은_글자로_찾는다() {
        save("커피_라떼", true);
        save("커피라떼", true);
        save("100%주스", true);
        save("100주스", true);

        assertThat(search("!_")).containsExactly("커피_라떼");
        assertThat(search("!%")).containsExactly("100%주스");
    }

    @Test
    void 영문은_대소문자를_가리지_않는다() {
        save("BLT샌드위치", true);

        assertThat(search("blt")).containsExactly("BLT샌드위치");
    }

    @Test
    void 정해진_수만큼만_돌려준다() {
        for (int i = 0; i < 5; i++) {
            save("밥" + i, true);
        }
        entityManager.flush();

        assertThat(foodRepository.search("%밥%", PageRequest.of(0, 3)).getContent())
                .extracting(Food::getName)
                .containsExactly("밥0", "밥1", "밥2");
    }

    /** escaped는 이미 이스케이프한 소문자 검색어다. */
    private List<String> search(String escaped) {
        entityManager.flush();
        return foodRepository.search("%" + escaped + "%", PageRequest.of(0, 20)).stream()
                .map(Food::getName)
                .toList();
    }

    private void save(String name, boolean active) {
        foodRepository.save(food(name, active));
    }

    static Food food(String name, boolean active) {
        return food("S-" + name, name, active);
    }

    private static Food food(String sourceId, String name, boolean active) {
        return new Food(
                sourceId,
                name,
                new NutritionPer100g(
                        new BigDecimal("140"),
                        new BigDecimal("19.98"),
                        new BigDecimal("4.84"),
                        new BigDecimal("4.55")),
                230,
                active);
    }
}
