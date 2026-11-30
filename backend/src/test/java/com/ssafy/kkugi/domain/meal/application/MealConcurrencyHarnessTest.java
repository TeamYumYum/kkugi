package com.ssafy.kkugi.domain.meal.application;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 두 기기의 수정·삭제·재시도를 수천 번 무작위로 돌려, 인정된 수정이 조용히 덮어쓰이지 않고, 지운 식사가 되살아나지 않으며, 같은 식사가 합계에 두 번 들어가지 않는지
 * 확인한다. {@code ./gradlew test}에 포함된다.
 */
@SpringBootTest
@Import(MealConcurrencyScenarioRunner.class)
class MealConcurrencyHarnessTest {

    static final long MEMBER = 979_208L;
    static final int SCENARIOS = 2_000;

    @Autowired private MealConcurrencyScenarioRunner runner;
    @Autowired private JdbcTemplate jdbc;

    @AfterEach
    void cleanUp() {
        jdbc.update(
                "delete from meal_item where meal_id in (select id from meal where member_id = ?)",
                MEMBER);
        jdbc.update("delete from meal where member_id = ?", MEMBER);
        jdbc.update("delete from meal_idempotency_key where member_id = ?", MEMBER);
    }

    @Test
    void 두_기기의_수정_삭제_재시도가_불변조건을_지킨다() {
        runner.run(MEMBER, SCENARIOS);
    }
}
