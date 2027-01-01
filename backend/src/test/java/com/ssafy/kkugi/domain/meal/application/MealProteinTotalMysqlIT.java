package com.ssafy.kkugi.domain.meal.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.meal.model.FoodAmount;
import com.ssafy.kkugi.domain.meal.model.Meal;
import com.ssafy.kkugi.domain.meal.model.MealItem;
import com.ssafy.kkugi.domain.meal.model.MealRepository;
import com.ssafy.kkugi.domain.meal.model.MealType;
import com.ssafy.kkugi.domain.meal.model.NutritionPer100g;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

/**
 * 누적 단백질의 DB 집계가 화면 합계와 같은지 운영과 같은 MySQL 8.4에서 본다. 반올림과 소수 계산은 DB마다 다를 수 있어 H2 테스트만으로는 확인할 수 없다.
 *
 * <p>Docker가 필요하므로 {@code ./gradlew mysqlTest}로 돌린다.
 */
@Tag("mysql")
@Testcontainers
@SpringBootTest
@TestPropertySource(
        properties = {"spring.flyway.enabled=true", "spring.jpa.hibernate.ddl-auto=none"})
class MealProteinTotalMysqlIT {

    @Container @ServiceConnection
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4");

    private static final long MEMBER = 20_270_101L;
    private static final LocalDateTime AT = LocalDateTime.of(2026, 12, 1, 12, 0);
    private static final int MEALS = 200;

    @Autowired private MealQueryService service;
    @Autowired private MealRepository meals;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlatformTransactionManager transactionManager;

    @Test
    void DB_집계는_식사를_읽어_더한_합계와_같다() {
        long foodId = jdbc.queryForObject("select min(id) from food", Long.class);
        Random random = new Random(20270101L);
        BigDecimal expected = BigDecimal.ZERO;
        int halfUp = 0;
        for (int n = 0; n < MEALS; n++) {
            List<MealItem> items = new ArrayList<>(List.of(MealItem.unlisted("집밥")));
            for (int i = 0; i < 3; i++) {
                // 0.01 단위 단백질과 50g 배수에서는 반올림 경계(x.x5)가 자주 나온다
                BigDecimal protein = BigDecimal.valueOf(random.nextInt(10_000), 2);
                int grams = i == 0 ? 50 * (1 + random.nextInt(8)) : 1 + random.nextInt(5_000);
                BigDecimal exact = protein.multiply(BigDecimal.valueOf(grams)).movePointLeft(2);
                if (exact.remainder(new BigDecimal("0.1")).compareTo(new BigDecimal("0.05")) == 0) {
                    halfUp++;
                }
                items.add(
                        MealItem.ofFood(
                                foodId,
                                "음식",
                                new NutritionPer100g(
                                        BigDecimal.TEN, BigDecimal.ZERO, protein, BigDecimal.ZERO),
                                new FoodAmount(grams)));
            }
            Meal meal =
                    Meal.record(
                            UUID.randomUUID().toString(),
                            MEMBER,
                            1,
                            AT,
                            MealType.LUNCH,
                            items,
                            null,
                            AT,
                            false);
            expected = expected.add(meal.totalNutrition().proteinG());
            new TransactionTemplate(transactionManager)
                    .executeWithoutResult(status -> meals.saveAndFlush(meal));
        }
        assertThat(halfUp).as("반올림 경계에 걸린 항목 수").isGreaterThan(10);

        assertThat(service.totalProteinG(MEMBER)).isEqualByComparingTo(expected);
    }
}
