package com.ssafy.kkugi.domain.meal.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.meal.model.Food;
import com.ssafy.kkugi.domain.meal.model.FoodRepository;
import com.ssafy.kkugi.domain.meal.model.NutritionPer100g;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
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
    void 정확_일치와_앞부분_일치와_부분_일치_순이다() {
        save("갓김치");
        save("김치볶음밥");
        save("김치");

        assertThat(search("김치")).containsExactly("김치", "김치볶음밥", "갓김치");
    }

    @Test
    void 이름의_세_등급_뒤에_업체명만_일치하는_음식이_온다() {
        save("상품", "김치업체");
        save("갓김치");
        save("김치볶음밥", "업체");
        save("김치", "업체");

        assertThat(search("김치")).containsExactly("김치 [업체]", "김치볶음밥 [업체]", "갓김치", "상품 [김치업체]");
    }

    @Test
    void 같은_등급은_업체_없음과_길이와_이름과_ID_순이다() {
        save("김치국", "업체");
        save("김치찌개");
        save("김치밥");
        save("김치국");
        Food first = foodRepository.save(food("동명1", "김치국", null));
        Food second = foodRepository.save(food("동명2", "김치국", null));
        entityManager.flush();

        FoodSearchResult result = foodSearchService.search(1L, "김치", 0, 20);
        assertThat(result.items())
                .extracting(FoodSearchResult.Item::name)
                .containsExactly("김치국", "김치국", "김치국", "김치밥", "김치찌개", "김치국 [업체]");
        assertThat(result.items().subList(1, 3))
                .extracting(FoodSearchResult.Item::id)
                .containsExactly(first.getId(), second.getId());
    }

    @Test
    void 이름과_검색어의_공백을_무시하고_정확_일치를_앞세운다() {
        save("돼지고기 김치찌개");
        save("김치찌개");
        save("김치찌개밥");

        assertThat(search("돼지고기김치찌개")).containsExactly("돼지고기 김치찌개");
        for (String keyword : List.of("김치 찌개", "김치\t찌개", "김치\n찌개", "김치\u00a0찌개", "김치\u3000찌개")) {
            assertThat(search(keyword)).containsExactly("김치찌개", "김치찌개밥", "돼지고기 김치찌개");
        }
        save("김치 찌개");
        assertThat(search("김치찌개")).containsExactly("김치찌개", "김치 찌개", "김치찌개밥", "돼지고기 김치찌개");
    }

    @Test
    void 업체명의_공백과_대소문자를_무시한다() {
        save("죽", "본 죽");
        save("빵", "B LT");

        assertThat(search("본죽")).containsExactly("죽 [본 죽]");
        assertThat(search("b lt")).containsExactly("빵 [B LT]");
    }

    @Test
    void 두_페이지는_중복과_누락이_없고_반복_조회_순서와_전체_건수가_같다() {
        save("김치");
        save("김치찌개");
        save("갓김치");
        IntStream.range(0, 22).forEach(i -> save("상품%02d".formatted(i), "김 치"));
        entityManager.flush();

        FoodSearchResult first = foodSearchService.search(1L, "김 치", 0, 20);
        FoodSearchResult second = foodSearchService.search(1L, "김 치", 1, 20);
        List<Long> ids =
                java.util.stream.Stream.concat(first.items().stream(), second.items().stream())
                        .map(FoodSearchResult.Item::id)
                        .toList();
        assertThat(first.items()).hasSize(20);
        assertThat(second.items()).hasSize(5);
        assertThat(first.totalElements()).isEqualTo(25);
        assertThat(second.totalElements()).isEqualTo(25);
        assertThat(ids).hasSize(25).doesNotHaveDuplicates();
        assertThat(first).isEqualTo(foodSearchService.search(1L, "김 치", 0, 20));
        assertThat(second).isEqualTo(foodSearchService.search(1L, "김 치", 1, 20));
    }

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

        FoodSearchResult result = foodSearchService.search(1L, "김밥", 1, 20);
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

        FoodSearchResult empty = foodSearchService.search(1L, "김밥", 2, 20);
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
    void 기호_검색어도_정확_일치와_앞부분_일치와_부분_일치_순이다() {
        for (String keyword : List.of("%", "_", "!")) {
            save("가" + keyword);
            save(keyword + "나");
            save(keyword);
            save("상품" + keyword, keyword);

            assertThat(search(keyword))
                    .containsExactly(
                            keyword,
                            keyword + "나",
                            "가" + keyword,
                            "상품" + keyword + " [" + keyword + "]");
        }
    }

    @Test
    void 영문_검색어의_대소문자를_가리지_않는다() {
        save("BLT샌드위치");
        save("BLT");

        assertThat(search("blt")).containsExactly("BLT", "BLT샌드위치");
    }

    // T9 (S15P31E101-656)
    @Test
    void 개인_음식은_만든_회원의_검색에만_나오고_표시된다() {
        save("만두");
        Food mine = memberFood(1L, "할머니 손만두");
        memberFood(2L, "할머니 손만두");
        entityManager.flush();

        FoodSearchResult result = foodSearchService.search(1L, "만두", 0, 20);
        assertThat(result.items())
                .extracting(FoodSearchResult.Item::name, FoodSearchResult.Item::owned)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("만두", false),
                        org.assertj.core.groups.Tuple.tuple("할머니 손만두", true));
        assertThat(result.items().get(1).id()).isEqualTo(mine.getId());
        assertThat(result.items().get(1).servingGrams()).isEqualTo(200);
        assertThat(result.totalElements()).isEqualTo(2);

        assertThat(foodSearchService.search(3L, "손만두", 0, 20).items()).isEmpty();
    }

    // T10
    @Test
    void 숨긴_개인_음식은_검색에_나오지_않는다() {
        Food mine = memberFood(1L, "할머니 손만두");
        mine.hideBy(1L);

        assertThat(search("손만두")).isEmpty();
    }

    private Food memberFood(long owner, String name) {
        return foodRepository.save(
                Food.memberOwned(owner, UUID.randomUUID(), name, 200, 450, null, null, null));
    }

    private List<String> search(String keyword) {
        entityManager.flush();
        return foodSearchService.search(1L, keyword, 0, 20).items().stream()
                .map(FoodSearchResult.Item::name)
                .toList();
    }

    private void save(String name) {
        save(name, null);
    }

    private void save(String name, String brandName) {
        foodRepository.save(
                food("S-" + name + (brandName == null ? "" : brandName), name, brandName));
    }

    private Food food(String sourceId, String name, String brandName) {
        return new Food(
                sourceId,
                name,
                new NutritionPer100g(
                        new BigDecimal("140"),
                        new BigDecimal("19.98"),
                        new BigDecimal("4.84"),
                        new BigDecimal("4.55")),
                230,
                true,
                brandName);
    }
}
