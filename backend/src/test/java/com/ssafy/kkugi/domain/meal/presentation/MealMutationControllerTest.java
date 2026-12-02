package com.ssafy.kkugi.domain.meal.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.meal.model.Food;
import com.ssafy.kkugi.domain.meal.model.FoodAmount;
import com.ssafy.kkugi.domain.meal.model.FoodRepository;
import com.ssafy.kkugi.domain.meal.model.Meal;
import com.ssafy.kkugi.domain.meal.model.MealItem;
import com.ssafy.kkugi.domain.meal.model.MealRepository;
import com.ssafy.kkugi.domain.meal.model.MealType;
import com.ssafy.kkugi.domain.meal.model.Nutrition;
import com.ssafy.kkugi.domain.meal.model.NutritionPer100g;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

// 플랜 T1~T15. 오늘 식사 수정·삭제 API의 응답 형식(API 규약 4장), 오류(5장), 자기 식사만(REQ-NF-02), 로그인 필수(6장).
// 서버는 실제 한국 시각으로 당일을 판단한다. 자정을 넘기는 순간의 경계는 MealMutationServiceTest가 고정 시계로 확인한다.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class MealMutationControllerTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final long MEMBER_A = 1L;
    private static final long MEMBER_B = 2L;

    @Autowired private MockMvc mockMvc;
    @Autowired private MealRepository mealRepository;
    @Autowired private FoodRepository foodRepository;
    @Autowired private EntityManager entityManager;
    @Autowired private JwtTokenService jwtTokenService;
    @MockitoBean private MemberOnboardingStatus onboardingStatus;

    private LocalDateTime now;

    // 보호 API는 온보딩을 마친 회원만 부를 수 있다(REQ-MEMBER-07). 이 테스트의 회원은 DB에 없으므로 온보딩 완료로 둔다
    @BeforeEach
    void setUp() {
        given(onboardingStatus.isOnboarded(anyLong())).willReturn(true);
        // DATETIME(6)에 맞춰 마이크로초까지만 쓴다
        now = LocalDateTime.now(SEOUL).truncatedTo(ChronoUnit.MICROS);
    }

    // T1
    @Test
    void 오늘_식사를_고친다() throws Exception {
        Meal meal = saveToday(MEMBER_A, rice(210));
        String eatenAt = offset(now.toLocalDate().atStartOfDay());

        mockMvc.perform(
                        patchMeal(
                                meal.getId(),
                                MEMBER_A,
                                body(eatenAt, "SNACK", "\"할머니 손만두\"", "\"  김치  \"")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value(meal.getId()))
                .andExpect(jsonPath("$.data.clientUuid").value(meal.getClientUuid()))
                .andExpect(jsonPath("$.data.version").value(1))
                .andExpect(jsonPath("$.data.eatenAt").value(eatenAt))
                .andExpect(jsonPath("$.data.mealType").value("SNACK"))
                .andExpect(jsonPath("$.data.items.length()").value(2))
                .andExpect(jsonPath("$.data.items[0].foodName").value("할머니 손만두"))
                .andExpect(jsonPath("$.data.items[0].foodId").isEmpty())
                .andExpect(jsonPath("$.data.items[0].listed").value(false))
                .andExpect(jsonPath("$.data.items[0].grams").value(0))
                .andExpect(jsonPath("$.data.items[1].foodName").value("김치"))
                .andExpect(jsonPath("$.data.totalNutrition.kcal").value(0));

        Meal found = reload(meal);
        assertThat(found.getMealType()).isEqualTo(MealType.SNACK);
        assertThat(found.getEatenAt()).isEqualTo(now.toLocalDate().atStartOfDay());
        assertThat(found.getItems())
                .containsExactly(MealItem.unlisted("할머니 손만두"), MealItem.unlisted("김치"));
    }

    @Test
    void 같은_음식_ID의_양만_바꾸면_저장된_이름과_영양을_유지한다() throws Exception {
        Meal meal = saveToday(MEMBER_A, rice(210));

        mockMvc.perform(
                        patchMeal(
                                meal.getId(),
                                MEMBER_A,
                                bodyItems(offset(now), "[{\"foodId\":7,\"grams\":100}]")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].foodName").value("쌀밥"))
                .andExpect(jsonPath("$.data.items[0].grams").value(100))
                .andExpect(jsonPath("$.data.totalNutrition.kcal").value(130));

        MealItem item = reload(meal).getItems().getFirst();
        assertThat(item.getFoodName()).isEqualTo("쌀밥");
        assertThat(item.getNutritionPer100g()).isEqualTo(rice(210).getNutritionPer100g());
    }

    @Test
    void 새_음식_ID는_현재_목록을_읽고_직접_입력과_섞어_저장한다() throws Exception {
        Food food =
                foodRepository.save(
                        new Food(
                                UUID.randomUUID().toString().substring(0, 30),
                                "현미밥",
                                per100g("150", "30", "3", "1"),
                                100,
                                true));
        Meal meal = saveToday(MEMBER_A, rice(210));

        mockMvc.perform(
                        patchMeal(
                                meal.getId(),
                                MEMBER_A,
                                bodyItems(
                                        offset(now),
                                        "[{\"foodId\":"
                                                + food.getId()
                                                + ",\"grams\":200},{\"foodName\":\"만두\"}]")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].foodName").value("현미밥"))
                .andExpect(jsonPath("$.data.items[0].grams").value(200))
                .andExpect(jsonPath("$.data.items[1].listed").value(false))
                .andExpect(jsonPath("$.data.totalNutrition.kcal").value(300));
    }

    @Test
    void 음식_항목의_잘못된_조합과_없는_ID를_거절한다() throws Exception {
        Meal meal = saveToday(MEMBER_A, rice(210));
        for (String item :
                List.of(
                        "{\"foodId\":7}",
                        "{\"foodId\":7,\"grams\":100,\"foodName\":\"쌀밥\"}",
                        "{\"foodId\":7,\"grams\":150.5}",
                        "{\"foodId\":999999,\"grams\":100}")) {
            mockMvc.perform(
                            patchMeal(
                                    meal.getId(),
                                    MEMBER_A,
                                    bodyItems(offset(now), "[" + item + "]")))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        }
        assertThat(reload(meal).getItems()).containsExactly(rice(210));
    }

    // T2
    @Test
    void 지난_날짜_식사는_고칠_수_없다() throws Exception {
        Meal meal = saveYesterday(MEMBER_A);

        mockMvc.perform(
                        patchMeal(
                                meal.getId(), MEMBER_A, body(offset(now), "SNACK", "\"할머니 손만두\"")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("MEAL_PAST_DAY_LOCKED"));

        assertThat(reload(meal).getItems()).containsExactly(rice(210));
    }

    @Test
    void 지난_날짜_식사는_목록_음식이_없어도_수정_잠금_오류를_준다() throws Exception {
        Meal meal = saveYesterday(MEMBER_A);

        mockMvc.perform(
                        patchMeal(
                                meal.getId(),
                                MEMBER_A,
                                bodyItems(offset(now), "[{\"foodId\":999999,\"grams\":100}]")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("MEAL_PAST_DAY_LOCKED"));
    }

    // T3, T4
    @ParameterizedTest
    @ValueSource(longs = {-1, 1})
    void 오늘_밖의_시각으로_옮길_수_없다(long days) throws Exception {
        Meal meal = saveToday(MEMBER_A, rice(210));
        // 하루 앞은 어제, 하루 뒤는 미래다
        String eatenAt = offset(now.plusDays(days));

        mockMvc.perform(patchMeal(meal.getId(), MEMBER_A, body(eatenAt, "LUNCH", "\"김밥\"")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("MEAL_EATEN_AT_OUT_OF_RANGE"));

        assertThat(reload(meal).getItems()).containsExactly(rice(210));
    }

    // T5
    @ParameterizedTest
    @ValueSource(strings = {"[]", "null"})
    void 음식이_없으면_고칠_수_없다(String items) throws Exception {
        Meal meal = saveToday(MEMBER_A, rice(210));

        mockMvc.perform(
                        patchMeal(
                                meal.getId(),
                                MEMBER_A,
                                "{\"eatenAt\":\""
                                        + offset(now)
                                        + "\",\"mealType\":\"LUNCH\",\"items\":"
                                        + items
                                        + "}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("MEAL_ITEM_REQUIRED"));
    }

    // T6
    @ParameterizedTest
    @ValueSource(
            strings = {
                "{\"mealType\":\"LUNCH\",\"items\":[{\"foodName\":\"김밥\"}]}",
                "{\"eatenAt\":\"%s\",\"items\":[{\"foodName\":\"김밥\"}]}",
                "{\"eatenAt\":\"%s\",\"mealType\":\"LATE_NIGHT\",\"items\":[{\"foodName\":\"김밥\"}]}",
                "{\"eatenAt\":\"%s\",\"mealType\":\"LUNCH\",\"items\":[{\"foodName\":\"   \"}]}",
                "{\"eatenAt\":\"%s\",\"mealType\":\"LUNCH\",\"items\":[{}]}",
                "{\"eatenAt\":\"%s\",\"mealType\":\"LUNCH\",\"items\":[null]}",
                "{\"eatenAt\":\"2026-10-20T12:30:00\",\"mealType\":\"LUNCH\",\"items\":[{\"foodName\":\"김밥\"}]}"
            })
    void 형식이_틀리면_고칠_수_없다(String template) throws Exception {
        Meal meal = saveToday(MEMBER_A, rice(210));

        mockMvc.perform(patchMeal(meal.getId(), MEMBER_A, template.formatted(offset(now))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));

        assertThat(reload(meal).getItems()).containsExactly(rice(210));
    }

    // T6
    @Test
    void 이름이_50자를_넘으면_고칠_수_없다() throws Exception {
        Meal meal = saveToday(MEMBER_A, rice(210));

        mockMvc.perform(
                        patchMeal(
                                meal.getId(),
                                MEMBER_A,
                                body(offset(now), "LUNCH", "\"" + "가".repeat(51) + "\"")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
    }

    // T19. 형식은 맞지만 시간대 변환이 넘치는 시각이 500이 되지 않는다
    @ParameterizedTest
    @ValueSource(
            strings = {
                "+999999999-12-31T23:59:59Z",
                "-999999999-01-01T00:00:00+18:00",
                "9999-12-31T00:00:00+09:00"
            })
    void 받을_수_있는_날짜_밖의_시각은_형식_오류다(String eatenAt) throws Exception {
        Meal meal = saveToday(MEMBER_A, rice(210));

        mockMvc.perform(patchMeal(meal.getId(), MEMBER_A, body(eatenAt, "LUNCH", "\"김밥\"")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(
                        jsonPath("$.error.message")
                                .value("eatenAt: 1000-01-01부터 9999-12-30까지의 시각이어야 한다"));

        assertThat(reload(meal).getItems()).containsExactly(rice(210));
    }

    // T6
    @Test
    void 식사_ID가_정수가_아니면_형식_오류다() throws Exception {
        mockMvc.perform(
                        authorized(
                                patch("/api/v1/meals/abc")
                                        .header(HttpHeaders.IF_MATCH, "0")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(body(offset(now), "LUNCH", "\"김밥\"")),
                                MEMBER_A))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        mockMvc.perform(
                        authorized(
                                delete("/api/v1/meals/abc").header(HttpHeaders.IF_MATCH, "0"),
                                MEMBER_A))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
    }

    // T7
    @Test
    void 다른_회원의_식사는_고칠_수_없고_있는지도_알_수_없다() throws Exception {
        Meal othersMeal = saveToday(MEMBER_B, rice(210));

        mockMvc.perform(
                        patchMeal(
                                othersMeal.getId(),
                                MEMBER_A,
                                body(offset(now), "SNACK", "\"할머니 손만두\"")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"));

        Meal found = reload(othersMeal);
        assertThat(found.getItems()).containsExactly(rice(210));
        assertThat(found.getMealType()).isEqualTo(MealType.LUNCH);
    }

    // T8
    @Test
    void 없는_식사는_고칠_수_없다() throws Exception {
        mockMvc.perform(patchMeal(999_999L, MEMBER_A, body(offset(now), "SNACK", "\"김밥\"")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"));
    }

    // T9
    @Test
    void 지운_식사는_고칠_수_없다() throws Exception {
        Meal meal = saveToday(MEMBER_A, rice(210));
        meal.delete(now);
        entityManager.flush();

        mockMvc.perform(patchMeal(meal.getId(), MEMBER_A, body(offset(now), "SNACK", "\"김밥\"")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("MEAL_ALREADY_DELETED"));
    }

    @Test
    void 지운_식사는_목록_음식이_없어도_삭제_오류를_준다() throws Exception {
        Meal meal = saveToday(MEMBER_A, rice(210));
        meal.delete(now);
        entityManager.flush();

        mockMvc.perform(
                        patchMeal(
                                meal.getId(),
                                MEMBER_A,
                                bodyItems(offset(now), "[{\"foodId\":999999,\"grams\":100}]")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("MEAL_ALREADY_DELETED"));
    }

    // T10
    @Test
    void 오늘_식사를_지운다() throws Exception {
        Meal meal = saveToday(MEMBER_A, rice(210));

        mockMvc.perform(deleteMeal(meal.getId(), MEMBER_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").isEmpty())
                .andExpect(jsonPath("$.error").isEmpty());

        Meal found = reload(meal);
        assertThat(found.isDeleted()).isTrue();
        assertThat(found.getDeletedAt()).isAfterOrEqualTo(now);
        assertThat(found.getItems()).containsExactly(rice(210));
    }

    // T11
    @Test
    void 지운_식사를_다시_지우면_그대로_둔다() throws Exception {
        Meal meal = saveToday(MEMBER_A, rice(210));
        mockMvc.perform(deleteMeal(meal.getId(), MEMBER_A)).andExpect(status().isOk());
        LocalDateTime deletedAt = reload(meal).getDeletedAt();

        mockMvc.perform(deleteMeal(meal.getId(), MEMBER_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isEmpty());

        assertThat(reload(meal).getDeletedAt()).isEqualTo(deletedAt);
    }

    // T12
    @Test
    void 지난_날짜_식사는_지울_수_없다() throws Exception {
        Meal meal = saveYesterday(MEMBER_A);

        mockMvc.perform(deleteMeal(meal.getId(), MEMBER_A))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("MEAL_PAST_DAY_LOCKED"));

        assertThat(reload(meal).isDeleted()).isFalse();
    }

    // T13
    @Test
    void 다른_회원의_식사와_없는_식사는_지울_수_없다() throws Exception {
        Meal othersMeal = saveToday(MEMBER_B, rice(210));

        mockMvc.perform(deleteMeal(othersMeal.getId(), MEMBER_A))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"));
        mockMvc.perform(deleteMeal(999_999L, MEMBER_A))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"));

        assertThat(reload(othersMeal).isDeleted()).isFalse();
    }

    // T14
    @Test
    void 고치고_지운_결과가_그날_남은_식사의_합에_반영된다() throws Exception {
        Meal kept = saveToday(MEMBER_A, rice(210));
        Meal removed = saveToday(MEMBER_A, food(400, 100));
        saveToday(MEMBER_B, food(500, 100));
        assertThat(todayTotalKcal(MEMBER_A)).isEqualByComparingTo("673");

        mockMvc.perform(deleteMeal(removed.getId(), MEMBER_A)).andExpect(status().isOk());
        assertThat(todayTotalKcal(MEMBER_A)).isEqualByComparingTo("273");

        mockMvc.perform(
                        patchMeal(
                                kept.getId(), MEMBER_A, body(offset(now), "LUNCH", "\"할머니 손만두\"")))
                .andExpect(status().isOk());
        assertThat(todayTotalKcal(MEMBER_A)).isEqualByComparingTo("0");
        assertThat(todayMeals(MEMBER_A)).extracting(Meal::getId).containsExactly(kept.getId());
        assertThat(todayTotalKcal(MEMBER_B)).isEqualByComparingTo("500");
    }

    // T15
    @Test
    void 로그인하지_않으면_고치거나_지울_수_없다() throws Exception {
        Meal meal = saveToday(MEMBER_A, rice(210));

        mockMvc.perform(
                        patch("/api/v1/meals/" + meal.getId())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body(offset(now), "SNACK", "\"김밥\"")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
        mockMvc.perform(delete("/api/v1/meals/" + meal.getId()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));

        assertThat(reload(meal).isDeleted()).isFalse();
    }

    private Meal saveToday(long memberId, MealItem item) {
        // 오늘 0시에 먹은 식사로 둔다. 테스트 중 시각이 흘러도 오늘 0시부터 지금까지 안에 있다
        LocalDateTime eatenAt = now.toLocalDate().atStartOfDay();
        Meal meal =
                mealRepository.save(
                        Meal.record(
                                UUID.randomUUID().toString(),
                                memberId,
                                1,
                                eatenAt,
                                MealType.LUNCH,
                                List.of(item),
                                now));
        entityManager.flush();
        return meal;
    }

    private Meal saveYesterday(long memberId) {
        LocalDateTime eatenAt = now.toLocalDate().minusDays(1).atTime(12, 0);
        Meal meal =
                mealRepository.save(
                        Meal.record(
                                UUID.randomUUID().toString(),
                                memberId,
                                1,
                                eatenAt,
                                MealType.LUNCH,
                                List.of(rice(210)),
                                eatenAt.plusHours(1)));
        entityManager.flush();
        return meal;
    }

    private Meal reload(Meal meal) {
        entityManager.flush();
        entityManager.clear();
        return entityManager.find(Meal.class, meal.getId());
    }

    /** 그날 지우지 않은 식사. 하루 합계의 입력이다(docs/design/models/meal.md 1.1). */
    private List<Meal> todayMeals(long memberId) {
        entityManager.flush();
        entityManager.clear();
        LocalDate today = now.toLocalDate();
        return entityManager
                .createQuery(
                        "select m from Meal m where m.memberId = :memberId and m.deletedAt is null"
                                + " and m.eatenAt >= :from and m.eatenAt < :to order by m.id",
                        Meal.class)
                .setParameter("memberId", memberId)
                .setParameter("from", today.atStartOfDay())
                .setParameter("to", today.plusDays(1).atStartOfDay())
                .getResultList();
    }

    private BigDecimal todayTotalKcal(long memberId) {
        return todayMeals(memberId).stream()
                .map(Meal::totalNutrition)
                .reduce(Nutrition.ZERO, Nutrition::plus)
                .kcal();
    }

    private MockHttpServletRequestBuilder patchMeal(long mealId, long memberId, String body) {
        return authorized(
                patch("/api/v1/meals/" + mealId)
                        .header(HttpHeaders.IF_MATCH, Long.toString(currentVersion(mealId)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body),
                memberId);
    }

    private MockHttpServletRequestBuilder deleteMeal(long mealId, long memberId) {
        return authorized(
                delete("/api/v1/meals/" + mealId)
                        .header(HttpHeaders.IF_MATCH, Long.toString(currentVersion(mealId))),
                memberId);
    }

    private long currentVersion(long mealId) {
        Meal meal = entityManager.find(Meal.class, mealId);
        return meal == null || meal.getVersion() == null ? 0L : meal.getVersion();
    }

    private MockHttpServletRequestBuilder authorized(
            MockHttpServletRequestBuilder request, long memberId) {
        String token =
                jwtTokenService.createAccessToken(
                        new AuthenticatedMember(memberId, MemberRole.USER),
                        UUID.randomUUID().toString());
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }

    private static String body(String eatenAt, String mealType, String... foodNames) {
        String items =
                String.join(
                        ",",
                        Arrays.stream(foodNames)
                                .map(name -> "{\"foodName\":" + name + "}")
                                .toList());
        return "{\"eatenAt\":\""
                + eatenAt
                + "\",\"mealType\":\""
                + mealType
                + "\",\"items\":["
                + items
                + "]}";
    }

    private static String bodyItems(String eatenAt, String items) {
        return "{\"eatenAt\":\"" + eatenAt + "\",\"mealType\":\"LUNCH\",\"items\":" + items + "}";
    }

    private static String offset(LocalDateTime seoul) {
        return seoul.atZone(SEOUL)
                .toOffsetDateTime()
                .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }

    private static MealItem rice(int grams) {
        return MealItem.ofFood(
                7L, "쌀밥", per100g("130", "28.1", "2.5", "0.3"), new FoodAmount(grams));
    }

    private static MealItem food(int kcalPer100g, int grams) {
        return MealItem.ofFood(
                8L,
                "닭가슴살 도시락",
                per100g(String.valueOf(kcalPer100g), "0", "0", "0"),
                new FoodAmount(grams));
    }

    private static NutritionPer100g per100g(
            String kcal, String carbohydrate, String protein, String fat) {
        return new NutritionPer100g(
                new BigDecimal(kcal),
                new BigDecimal(carbohydrate),
                new BigDecimal(protein),
                new BigDecimal(fat));
    }
}
