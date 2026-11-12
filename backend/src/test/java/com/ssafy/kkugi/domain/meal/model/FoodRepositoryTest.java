package com.ssafy.kkugi.domain.meal.model;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;

// 음식 검색 쿼리의 일치와 정렬(REQ-MEAL-06). H2에 음식을 직접 넣는다(테스트에서는 Flyway가 꺼져 있다).
// 검색어는 FoodSearchService가 만드는 것과 같은 모양(소문자, ! 이스케이프)으로 넘긴다.
// 같은 등급과 길이의 이름은 H2의 코드 포인트 순이고 운영 MySQL은 utf8mb4_0900_ai_ci 순이라
// 기호가 섞인 이름은 순서가 다를 수 있으므로 여기서는 한글 이름만 쓴다.
@SpringBootTest
@Transactional
class FoodRepositoryTest {

    @Autowired private FoodRepository foodRepository;
    @Autowired private EntityManager entityManager;

    @Test
    void 공백을_지운_이름이_키와_같은_제공_중인_음식만_찾는다() {
        save("김치 찌개", true);
        save("김치찌개", true);
        save("돼지고기 김치찌개", true);
        save("치즈 케이크", false);
        save("김치\t찌개", true);
        entityManager.flush();

        assertThat(foodRepository.findActiveByNameWithoutSpacesIn(List.of("김치찌개", "치즈케이크")))
                .extracting(Food::getName)
                .containsExactlyInAnyOrder("김치 찌개", "김치찌개");
    }

    @Test
    void 이름에_검색어가_들어_있는_제공_중인_음식만_찾는다() {
        save("김밥", true);
        save("참치김밥", true);
        save("김치", true);
        save("김밥말이", false);

        assertThat(search("김밥")).containsExactly("김밥", "참치김밥");
    }

    @Test
    void 검색어와_같거나_검색어로_시작하는_이름을_앞세운다() {
        save("참치김밥", true);
        save("김밥말이", true);
        save("김밥", true);
        save("꼬마김밥", true);
        save("김밥구이", true);
        save("고추김밥", true);

        assertThat(search("김밥")).containsExactly("김밥", "김밥구이", "김밥말이", "고추김밥", "꼬마김밥", "참치김밥");
    }

    @Test
    void 이름이_같으면_ID순이다() {
        Food first = foodRepository.save(food("S-1", "김밥", true));
        Food second = foodRepository.save(food("S-2", "김밥", true));
        entityManager.flush();

        assertThat(
                        foodRepository
                                .search(1L, "김밥", "김밥%", "%김밥%", PageRequest.of(0, 20))
                                .getContent())
                .extracting(Food::getId)
                .containsExactly(first.getId(), second.getId());
    }

    @Test
    void 한_글자로_찾는다() {
        save("밥", true);
        save("김밥", true);
        save("국수", true);

        assertThat(search("밥")).containsExactly("밥", "김밥");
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

        assertThat(foodRepository.search(1L, "밥", "밥%", "%밥%", PageRequest.of(0, 3)).getContent())
                .extracting(Food::getName)
                .containsExactly("밥0", "밥1", "밥2");
    }

    @Test
    void 국가표준은_두_추천_후보에서_제외하고_식약처와_출처_미지정은_남긴다() {
        Food fct = foodRepository.save(food("FCT-TEST", "합성식품", true));
        Food mfds = foodRepository.save(food("MFDS-TEST", "합성음식", true));
        Food legacy = foodRepository.save(food("LEGACY-TEST", "기존음식", true));
        entityManager.flush();
        setSource(fct, "RDA_FCT");
        setSource(mfds, "MFDS_FOOD");

        assertThat(foodRepository.findNutritionCandidates(0, 1, 0, 50, PageRequest.of(0, 2)))
                .extracting(Food::getId)
                .containsExactly(mfds.getId(), legacy.getId());
        assertThat(
                        foodRepository.findBalancedCandidates(
                                new BigDecimal("0.4"),
                                new BigDecimal("0.3"),
                                new BigDecimal("0.3"),
                                50,
                                PageRequest.of(0, 2)))
                .extracting(Food::getId)
                .containsExactly(mfds.getId(), legacy.getId());
    }

    @Test
    void 국가표준도_검색과_사진_이름_매칭에서_계속_찾는다() {
        Food fct = foodRepository.save(food("FCT-SEARCH", "합성닭가슴살", true));
        entityManager.flush();
        setSource(fct, "RDA_FCT");
        assertThat(foodRepository.search(1L, "닭가슴살", "닭가슴살%", "%닭가슴살%", PageRequest.of(0, 20)))
                .extracting(Food::getId)
                .containsExactly(fct.getId());
        assertThat(foodRepository.findByActiveTrueAndNameIn(List.of(fct.getName())))
                .extracting(Food::getId)
                .containsExactly(fct.getId());
    }

    // ---- 개인 음식(S15P31E101-656) ----

    /** 100g당 영양이 공용 음식보다 훨씬 좋아 추천 정렬에서 맨 앞에 올 개인 음식. */
    private Food memberFood(long owner, String name) {
        return foodRepository.save(
                Food.memberOwned(
                        owner,
                        UUID.randomUUID(),
                        name,
                        100,
                        100,
                        new BigDecimal("0"),
                        new BigDecimal("25"),
                        new BigDecimal("0")));
    }

    // T13의 조회 조건
    @Test
    void 식사에_쓸_수_있는_음식은_공용과_자기_개인_음식이다() {
        Food catalog = foodRepository.save(food("CAT-USABLE", "공용밥", true));
        Food mine = memberFood(1L, "내만두");
        Food others = memberFood(2L, "남의만두");
        Food hidden = memberFood(1L, "숨긴만두");
        hidden.hideBy(1L);
        entityManager.flush();

        assertThat(
                        foodRepository.findUsableByIdIn(
                                List.of(
                                        catalog.getId(),
                                        mine.getId(),
                                        others.getId(),
                                        hidden.getId()),
                                1L))
                .extracting(Food::getId)
                .containsExactlyInAnyOrder(catalog.getId(), mine.getId());
    }

    // T11
    @Test
    void 사진_이름_매칭은_개인_음식을_쓰지_않는다() {
        memberFood(1L, "할머니 손만두");
        entityManager.flush();

        assertThat(foodRepository.findByActiveTrueAndNameIn(List.of("할머니 손만두"))).isEmpty();
        assertThat(foodRepository.findActiveByNameWithoutSpacesIn(List.of("할머니손만두"))).isEmpty();
    }

    // T16
    @Test
    void 마지막_끼니_추천_후보에_개인_음식이_나오지_않는다() {
        Food legacy = foodRepository.save(food("LEGACY-REC", "기존음식", true));
        memberFood(1L, "단백질만두");
        entityManager.flush();

        assertThat(foodRepository.findNutritionCandidates(0, 1, 0, 50, PageRequest.of(0, 5)))
                .extracting(Food::getId)
                .containsExactly(legacy.getId());
        assertThat(
                        foodRepository.findBalancedCandidates(
                                BigDecimal.ZERO,
                                BigDecimal.ONE,
                                BigDecimal.ZERO,
                                50,
                                PageRequest.of(0, 5)))
                .extracting(Food::getId)
                .containsExactly(legacy.getId());
    }

    // 리뷰 뒤 보강. Coaching이 쓰는 ID 조회와 역할 표의 원본 코드 조회도 공용 음식만 돌려준다
    @Test
    void 공용_전용_조회는_개인_음식을_돌려주지_않는다() {
        Food catalog = foodRepository.save(food("CAT-PUBLIC", "공용밥", true));
        Food mine = memberFood(1L, "내만두");
        entityManager.flush();

        assertThat(foodRepository.findByIdInAndActiveTrue(List.of(catalog.getId(), mine.getId())))
                .extracting(Food::getId)
                .containsExactly(catalog.getId());
        assertThat(
                        foodRepository.findBySourceIdInAndActiveTrue(
                                List.of(catalog.getSourceId(), mine.getSourceId())))
                .extracting(Food::getId)
                .containsExactly(catalog.getId());
    }

    // T9의 조회 조건
    @Test
    void 검색은_공용과_검색한_회원의_개인_음식만_찾는다() {
        Food catalog = foodRepository.save(food("CAT-MANDU", "만두", true));
        Food mine = memberFood(1L, "할머니 손만두");
        memberFood(2L, "할머니 손만두");
        entityManager.flush();

        assertThat(foodRepository.search(1L, "만두", "만두%", "%만두%", PageRequest.of(0, 20)))
                .extracting(Food::getId)
                .containsExactly(catalog.getId(), mine.getId());
    }

    private void setSource(Food food, String source) {
        entityManager
                .createNativeQuery("UPDATE food SET catalog_source=:source WHERE id=:id")
                .setParameter("source", source)
                .setParameter("id", food.getId())
                .executeUpdate();
    }

    /** escaped는 이미 이스케이프한 소문자 검색어다. */
    private List<String> search(String escaped) {
        entityManager.flush();
        String keyword = escaped.replace("!_", "_").replace("!%", "%").replace("!!", "!");
        return foodRepository
                .search(1L, keyword, escaped + "%", "%" + escaped + "%", PageRequest.of(0, 20))
                .stream()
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
