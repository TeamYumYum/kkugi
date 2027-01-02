package com.ssafy.kkugi.domain.meal.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.meal.model.FoodAmount;
import com.ssafy.kkugi.domain.meal.model.Meal;
import com.ssafy.kkugi.domain.meal.model.MealItem;
import com.ssafy.kkugi.domain.meal.model.MealRepository;
import com.ssafy.kkugi.domain.meal.model.MealType;
import com.ssafy.kkugi.domain.meal.model.NutritionPer100g;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

/**
 * 여러 회원의 하루 섭취 집계가 회원별 조회와 같은지 운영과 같은 MySQL 8.4에서 본다. 반올림과 시각 비교는 DB마다 다를 수 있다.
 *
 * <p>Docker가 필요하므로 {@code ./gradlew mysqlTest}로 돌린다.
 */
@Tag("mysql")
@Testcontainers
@SpringBootTest
@TestPropertySource(
        properties = {"spring.flyway.enabled=true", "spring.jpa.hibernate.ddl-auto=none"})
class MealDailyIntakesMysqlIT {

    @Container @ServiceConnection
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4");

    private static final long FIRST = 20_270_102L;
    private static final int MEMBERS = 60;
    private static final LocalDate DAY = LocalDate.of(2026, 12, 1);

    @Autowired private MealQueryService service;
    @Autowired private MealRepository meals;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void 묶음_집계는_회원별_합계와_마지막_식사_시각과_같다() {
        long foodId = jdbc.queryForObject("select min(id) from food", Long.class);
        Random random = new Random(20270102L);
        List<Long> members = LongStream.range(FIRST, FIRST + MEMBERS).boxed().toList();
        int halfUp = 0;
        for (long member : members) {
            for (int count = random.nextInt(4); count > 0; count--) {
                List<MealItem> items = new ArrayList<>(List.of(MealItem.unlisted("집밥")));
                for (int i = 0; i < 2; i++) {
                    // 정수 칼로리와 50g 배수에서는 반올림 경계(x.5)가 자주 나온다
                    int kcal = random.nextInt(900);
                    int grams = 50 * (1 + random.nextInt(8));
                    if (kcal * grams % 100 == 50) halfUp++;
                    items.add(
                            MealItem.ofFood(
                                    foodId,
                                    "음식",
                                    new NutritionPer100g(
                                            BigDecimal.valueOf(kcal),
                                            BigDecimal.ZERO,
                                            BigDecimal.ZERO,
                                            BigDecimal.ZERO),
                                    new FoodAmount(grams)));
                }
                LocalDateTime eatenAt =
                        DAY.atStartOfDay().plusMinutes(random.nextInt(-240, 24 * 60 + 240));
                Meal meal =
                        Meal.record(
                                UUID.randomUUID().toString(),
                                member,
                                1,
                                eatenAt,
                                MealType.LUNCH,
                                items,
                                eatenAt);
                if (random.nextInt(4) == 0) meal.delete(eatenAt);
                meals.save(meal);
            }
        }
        assertThat(halfUp).as("반올림 경계에 걸린 항목 수").isGreaterThan(10);

        List<MemberDailyIntakeView> expected = new ArrayList<>();
        for (long member : members) {
            DailyNutritionView day = service.dailyNutritionTotals(member, DAY, DAY).getFirst();
            if (day.mealCount() == 0) continue;
            LocalDateTime last = service.getDailyMeals(member, DAY).meals().getLast().eatenAt();
            expected.add(new MemberDailyIntakeView(member, day.kcal(), last));
        }
        assertThat(expected).hasSizeBetween(20, MEMBERS - 5);

        assertThat(service.dailyIntakes(members, DAY))
                .containsExactlyInAnyOrderElementsOf(expected);
    }
}
