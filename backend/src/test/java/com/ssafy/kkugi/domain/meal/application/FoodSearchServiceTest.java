package com.ssafy.kkugi.domain.meal.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.meal.model.Food;
import com.ssafy.kkugi.domain.meal.model.FoodRepository;
import com.ssafy.kkugi.domain.meal.model.NutritionPer100g;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

// 음식 검색 유스케이스(REQ-MEAL-06, Q-MEAL-06). H2에 음식을 직접 넣는다(테스트에서는 Flyway가 꺼져 있다).
@SpringBootTest
@Transactional
class FoodSearchServiceTest {

    @Autowired private FoodSearchService foodSearchService;
    @Autowired private FoodRepository foodRepository;
    @Autowired private EntityManager entityManager;

    @Test
    void 최대_20개를_돌려준다() {
        IntStream.rangeClosed(1, 25).forEach(i -> save("김밥%02d".formatted(i)));

        assertThat(search("김밥"))
                .hasSize(20)
                .containsExactlyElementsOf(
                        IntStream.rangeClosed(1, 20).mapToObj("김밥%02d"::formatted).toList());
    }

    @Test
    void 검색어의_앞뒤_공백을_지운다() {
        save("참치김밥");
        save("김밥");

        assertThat(search("  김밥 ")).containsExactly("김밥", "참치김밥");
    }

    @Test
    void 조회_결과에_마지막_페이지와_전체_건수를_담는다() {
        IntStream.rangeClosed(1, 25).forEach(i -> save("김밥%02d".formatted(i)));
        entityManager.flush();

        FoodSearchResult result = foodSearchService.search("김밥", 1, 20);
        entityManager.clear();

        assertThat(result.page()).isEqualTo(1);
        assertThat(result.size()).isEqualTo(20);
        assertThat(result.totalElements()).isEqualTo(25);
        assertThat(result.items())
                .extracting(FoodSearchResult.Item::name)
                .containsExactly("김밥21", "김밥22", "김밥23", "김밥24", "김밥25");
        assertThat(result.items().getFirst().id()).isNotNull();
        assertThat(result.items().getFirst().nutritionPer100g())
                .isEqualTo(
                        new NutritionPer100g(
                                new BigDecimal("140"),
                                new BigDecimal("19.98"),
                                new BigDecimal("4.84"),
                                new BigDecimal("4.55")));

        FoodSearchResult empty = foodSearchService.search("김밥", 2, 20);
        assertThat(empty.items()).isEmpty();
        assertThat(empty.page()).isEqualTo(2);
        assertThat(empty.size()).isEqualTo(20);
        assertThat(empty.totalElements()).isEqualTo(25);
    }

    @Test
    void 결과가_없으면_빈_목록이다() {
        save("김밥");

        assertThat(search("없는음식")).isEmpty();
    }

    @Test
    void 퍼센트와_밑줄과_느낌표는_글자로_찾는다() {
        save("커피_라떼");
        save("커피라떼");
        save("100%주스");
        save("놀람!김밥");

        assertThat(search("_")).containsExactly("커피_라떼");
        assertThat(search("%")).containsExactly("100%주스");
        assertThat(search("!")).containsExactly("놀람!김밥");
    }

    @Test
    void 영문_검색어의_대소문자를_가리지_않는다() {
        save("BLT샌드위치");
        save("BLT");

        assertThat(search("blt")).containsExactly("BLT", "BLT샌드위치");
    }

    private List<String> search(String keyword) {
        entityManager.flush();
        return foodSearchService.search(keyword, 0, 20).items().stream()
                .map(FoodSearchResult.Item::name)
                .toList();
    }

    private void save(String name) {
        foodRepository.save(
                new Food(
                        "S-" + name,
                        name,
                        new NutritionPer100g(
                                new BigDecimal("140"),
                                new BigDecimal("19.98"),
                                new BigDecimal("4.84"),
                                new BigDecimal("4.55")),
                        230,
                        true));
    }
}
