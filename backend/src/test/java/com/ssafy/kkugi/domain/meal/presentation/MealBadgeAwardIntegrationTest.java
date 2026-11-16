package com.ssafy.kkugi.domain.meal.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.meal.application.MealClock;
import com.ssafy.kkugi.domain.meal.model.Food;
import com.ssafy.kkugi.domain.meal.model.FoodRepository;
import com.ssafy.kkugi.domain.meal.model.NutritionPer100g;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * 플랜 S15P31E101-589 T12·T13. 식사를 저장하면 뱃지가 실제로 생기는지 끝까지 본다.
 *
 * <p>{@code MealControllerTest}는 지급기를 가짜로 바꿔 응답에 값이 실리는지만 본다. 그래서 "기록을 저장하면 뱃지를 받는다"(REQ-GROWTH-08)
 * 자체는 아무도 확인하지 않았다(리뷰 R1 F3 · R2). 여기서는 지급기를 가짜로 바꾸지 않고 실제 DB에 행이 생기는 것까지 확인한다.
 *
 * <p>저장이 실제로 커밋되도록 테스트 메서드를 트랜잭션으로 감싸지 않고 앞뒤로 표를 비운다.
 */
@Sql("/growth/badge-definitions.sql")
@SpringBootTest
@AutoConfigureMockMvc
class MealBadgeAwardIntegrationTest {
    private static final long MEMBER = 589_001L;

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenService jwtTokenService;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private FoodRepository foods;
    @MockitoBean private MealClock mealClock;
    @MockitoBean private MemberOnboardingStatus onboardingStatus;

    @BeforeEach
    void setUp() {
        given(onboardingStatus.isOnboarded(anyLong())).willReturn(true);
        given(mealClock.now()).willReturn(LocalDateTime.of(2026, 10, 20, 13, 0));
    }

    @BeforeEach
    @AfterEach
    void clean() {
        jdbc.update("delete from member_badge where member_id = ?", MEMBER);
        jdbc.update("delete from growth_member_lock where member_id = ?", MEMBER);
        jdbc.update("delete from meal_item");
        jdbc.update("delete from meal");
        jdbc.update("delete from food");
    }

    /** 공용 시드는 스트릭 뱃지만 담는다. 첫 기록 뱃지는 이 테스트가 직접 넣는다. */
    @BeforeEach
    void seedFirstRecordBadges() {
        jdbc.update(
                "insert into badge (code, name, description, category, condition_kind, threshold,"
                        + " created_at, updated_at)"
                        + " select 'DIET_FIRST_RECORD', '첫 식사', '첫 식사를 기록했어요', 'DIET',"
                        + " 'FIRST_RECORD', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP"
                        + " where not exists (select 1 from badge where code ="
                        + " 'DIET_FIRST_RECORD')");
        jdbc.update(
                "insert into badge (code, name, description, category, condition_kind, threshold,"
                        + " created_at, updated_at)"
                        + " select 'WORKOUT_FIRST_RECORD', '첫 운동', '첫 운동을 완료하고 기록했어요',"
                        + " 'WORKOUT', 'FIRST_RECORD', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP"
                        + " where not exists (select 1 from badge where code ="
                        + " 'WORKOUT_FIRST_RECORD')");
    }

    // T12. 첫 식사를 저장하면 응답에 식단 첫 기록 뱃지가 오고 member_badge에 행이 실제로 생긴다
    @Test
    void firstMealAwardsDietBadgeAndPersistsIt() throws Exception {
        long rice = rice();

        save(body(UUID.randomUUID().toString(), rice))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.newBadges.length()").value(1))
                .andExpect(jsonPath("$.data.newBadges[0].code").value("DIET_FIRST_RECORD"))
                .andExpect(jsonPath("$.data.newBadges[0].earnedAt").isNotEmpty());

        assertThat(awardedCodes()).containsExactly("DIET_FIRST_RECORD");
    }

    // T13. 같은 clientUuid로 다시 보내면 빈 목록이고 행이 늘지 않는다
    @Test
    void resubmitAwardsNothingAndDoesNotAddRows() throws Exception {
        long rice = rice();
        String uuid = UUID.randomUUID().toString();
        save(body(uuid, rice)).andExpect(status().isCreated());

        save(body(uuid, rice))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.newBadges.length()").value(0));

        assertThat(awardedCodes()).containsExactly("DIET_FIRST_RECORD");
    }

    // T14. 이미 받은 회원이 또 저장하면 빈 목록이고 행이 늘지 않는다
    @Test
    void secondMealAwardsNothing() throws Exception {
        long rice = rice();
        save(body(UUID.randomUUID().toString(), rice)).andExpect(status().isCreated());

        save(body(UUID.randomUUID().toString(), rice))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.newBadges.length()").value(0));

        assertThat(awardedCodes()).containsExactly("DIET_FIRST_RECORD");
    }

    // S15P31E101-743. 단백질 누적이 단계를 넘는 식사를 저장하면 같은 응답에 누적 뱃지도 온다. 지급기를 가짜로 바꾸지 않고 끝까지 본다.
    // 저장 호출이 트랜잭션 안으로 들어가면 누적 지급이 예외를 삼켜 조용히 빠지므로, 그 회귀도 여기서 잡힌다(리뷰 R1 F1 · R2 F1)
    @Test
    void mealCrossingProteinStepAlsoReturnsCumulativeBadge() throws Exception {
        // 쌀밥 200g의 단백질은 5g이다. 이 테스트만의 5g 단계를 두고 끝나면 지운다
        jdbc.update(
                "insert into badge (code, name, description, category, condition_kind, threshold,"
                        + " created_at, updated_at) values ('DIET_PROTEIN_T743', '단백질 시험',"
                        + " '단백질을 누적 5g 기록했어요', 'DIET', 'PROTEIN_G', 5, CURRENT_TIMESTAMP,"
                        + " CURRENT_TIMESTAMP)");
        try {
            long rice = rice();

            save(body(UUID.randomUUID().toString(), rice))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.newBadges.length()").value(2))
                    .andExpect(jsonPath("$.data.newBadges[0].code").value("DIET_FIRST_RECORD"))
                    .andExpect(jsonPath("$.data.newBadges[1].code").value("DIET_PROTEIN_T743"));
            assertThat(awardedCodes()).containsExactly("DIET_FIRST_RECORD", "DIET_PROTEIN_T743");

            // 이미 받은 단계는 다음 저장에서 다시 주지 않는다
            save(body(UUID.randomUUID().toString(), rice))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.newBadges.length()").value(0));
        } finally {
            jdbc.update(
                    "delete from member_badge where badge_id in (select id from badge where code ="
                            + " 'DIET_PROTEIN_T743')");
            jdbc.update("delete from badge where code = 'DIET_PROTEIN_T743'");
        }
    }

    private java.util.List<String> awardedCodes() {
        return jdbc.queryForList(
                "select b.code from member_badge mb join badge b on b.id = mb.badge_id"
                        + " where mb.member_id = ? order by b.code",
                String.class,
                MEMBER);
    }

    private ResultActions save(String body) throws Exception {
        return mockMvc.perform(
                post("/api/v1/meals")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .header(
                                HttpHeaders.AUTHORIZATION,
                                "Bearer "
                                        + jwtTokenService.createAccessToken(
                                                new AuthenticatedMember(MEMBER, MemberRole.USER),
                                                UUID.randomUUID().toString())));
    }

    private static String body(String uuid, long foodId) {
        return "{\"clientUuid\":\"%s\",\"clientRevision\":1,".formatted(uuid)
                + "\"eatenAt\":\"2026-10-20T12:30:00+09:00\",\"mealType\":\"LUNCH\","
                + "\"items\":[{\"foodId\":%d,\"grams\":200}]}".formatted(foodId);
    }

    private long rice() {
        return foods.save(
                        new Food(
                                "T589-RICE",
                                "쌀밥",
                                new NutritionPer100g(
                                        new BigDecimal("130"),
                                        new BigDecimal("28.1"),
                                        new BigDecimal("2.5"),
                                        new BigDecimal("0.3")),
                                100,
                                true))
                .getId();
    }
}
