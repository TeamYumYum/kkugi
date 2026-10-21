package com.ssafy.kkugi.domain.meal.presentation;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.meal.model.FoodAmount;
import com.ssafy.kkugi.domain.meal.model.Meal;
import com.ssafy.kkugi.domain.meal.model.MealItem;
import com.ssafy.kkugi.domain.meal.model.MealRepository;
import com.ssafy.kkugi.domain.meal.model.MealType;
import com.ssafy.kkugi.domain.meal.model.NutritionPer100g;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDateTime;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

// 플랜 T1~T10. 식사 조회 API의 응답 모양(API 규약 4장), 자기 식사만(REQ-NF-02), 한국 날짜 경계(REQ-NF-06), 오류(5장).
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class MealQueryControllerTest {

    private static final long MEMBER_A = 1L;
    private static final long MEMBER_B = 2L;
    private static final long NOT_ONBOARDED = 3L;

    @Autowired private MockMvc mockMvc;
    @Autowired private MealRepository mealRepository;
    @Autowired private EntityManager entityManager;
    @Autowired private JwtTokenService jwtTokenService;
    @MockitoBean private MemberOnboardingStatus onboardingStatus;

    // 보호 API는 온보딩을 마친 회원만 부를 수 있다(REQ-MEMBER-07). 이 테스트의 회원은 DB에 없으므로 상태를 대역으로 정한다
    @BeforeEach
    void onboardedMembers() {
        given(onboardingStatus.isOnboarded(anyLong())).willReturn(true);
        given(onboardingStatus.isOnboarded(NOT_ONBOARDED)).willReturn(false);
    }

    // T1
    @Test
    void 날짜를_고르면_그날_자기_식사와_하루_합계가_시각_순서로_나온다() throws Exception {
        Meal lunch = save(MEMBER_A, at(16, 12, 30), MealType.LUNCH, rice(210));
        Meal breakfast =
                save(MEMBER_A, at(16, 8, 0), MealType.BREAKFAST, rice(100), unlisted("할머니 손만두"));
        save(MEMBER_A, at(15, 12, 0), MealType.LUNCH, rice(300));
        save(MEMBER_B, at(16, 12, 0), MealType.LUNCH, rice(300));
        Meal deleted = save(MEMBER_A, at(16, 15, 0), MealType.SNACK, rice(300));
        deleted.delete(at(16, 15, 10));
        flush();

        // 밥 210g: 273kcal, 59.0, 5.3, 0.6. 밥 100g: 130kcal, 28.1, 2.5, 0.3
        mockMvc.perform(listByDate("2026-10-16", MEMBER_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.date").value("2026-10-16"))
                .andExpect(jsonPath("$.data.asOf").value(matchesPattern(".+T.+\\+09:00")))
                .andExpect(jsonPath("$.data.meals.length()").value(2))
                .andExpect(jsonPath("$.data.meals[0].id").value(breakfast.getId()))
                .andExpect(jsonPath("$.data.meals[0].mealType").value("BREAKFAST"))
                .andExpect(jsonPath("$.data.meals[0].items.length()").value(2))
                .andExpect(jsonPath("$.data.meals[0].totalNutrition.kcal").value(130))
                .andExpect(jsonPath("$.data.meals[1].id").value(lunch.getId()))
                .andExpect(jsonPath("$.data.meals[1].eatenAt").value("2026-10-16T12:30:00+09:00"))
                .andExpect(jsonPath("$.data.meals[1].items[0].nutrition.kcal").value(273))
                .andExpect(jsonPath("$.data.totalNutrition.kcal").value(403))
                .andExpect(jsonPath("$.data.totalNutrition.carbohydrateG").value(87.1))
                .andExpect(jsonPath("$.data.totalNutrition.proteinG").value(7.8))
                .andExpect(jsonPath("$.data.totalNutrition.fatG").value(0.9));
    }

    // T1(D5). 같은 시각이면 먼저 저장한 식사(작은 ID)가 앞이다
    @Test
    void 같은_시각의_식사는_식사_ID_오름차순이다() throws Exception {
        Meal first = save(MEMBER_A, at(16, 12, 0), MealType.LUNCH, rice(100));
        Meal second = save(MEMBER_A, at(16, 12, 0), MealType.SNACK, rice(100));
        Meal earlier =
                save(
                        MEMBER_A,
                        LocalDateTime.of(2026, 10, 16, 11, 59, 59, 999_999_000),
                        MealType.SNACK,
                        rice(100));
        flush();

        mockMvc.perform(listByDate("2026-10-16", MEMBER_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.meals.length()").value(3))
                .andExpect(jsonPath("$.data.meals[0].id").value(earlier.getId()))
                .andExpect(jsonPath("$.data.meals[1].id").value(first.getId()))
                .andExpect(jsonPath("$.data.meals[2].id").value(second.getId()));
    }

    // T2
    @Test
    void 한국_날짜_0시는_그날이고_다음_날_0시는_다음_날이다() throws Exception {
        Meal midnight = save(MEMBER_A, at(16, 0, 0), MealType.SNACK, rice(100));
        Meal lastMoment =
                save(
                        MEMBER_A,
                        LocalDateTime.of(2026, 10, 16, 23, 59, 59, 999_999_000),
                        MealType.SNACK,
                        rice(100));
        save(MEMBER_A, at(17, 0, 0), MealType.SNACK, rice(100));
        flush();

        mockMvc.perform(listByDate("2026-10-16", MEMBER_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.meals.length()").value(2))
                .andExpect(jsonPath("$.data.meals[0].id").value(midnight.getId()))
                .andExpect(jsonPath("$.data.meals[1].id").value(lastMoment.getId()));
    }

    // T3
    @Test
    void 기록이_없는_날은_빈_목록과_0_합계다() throws Exception {
        mockMvc.perform(listByDate("2026-10-16", MEMBER_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.date").value("2026-10-16"))
                .andExpect(jsonPath("$.data.meals.length()").value(0))
                .andExpect(jsonPath("$.data.totalNutrition.kcal").value(0))
                .andExpect(jsonPath("$.data.totalNutrition.carbohydrateG").value(0))
                .andExpect(jsonPath("$.data.totalNutrition.proteinG").value(0))
                .andExpect(jsonPath("$.data.totalNutrition.fatG").value(0));
    }

    // T4
    @ParameterizedTest
    @ValueSource(strings = {"2026-13-01", "2026-02-30", "20261016", "2026-10-16T00:00:00", ""})
    void 날짜_형식이_틀리면_400이다(String date) throws Exception {
        mockMvc.perform(listByDate(date, MEMBER_A))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.message").value(not(containsString("java"))));
    }

    // T4. 오프셋을 버리고 한국 날짜로 조회하지 않는다
    @ParameterizedTest
    @ValueSource(strings = {"2026-10-16Z", "2026-10-16+09:00", "2026-10-16-05:00"})
    void 날짜_뒤에_오프셋이_붙으면_400이다(String date) throws Exception {
        mockMvc.perform(listByDate(date, MEMBER_A))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.message").value("date: 형식이 올바르지 않다"));
    }

    // T4. MySQL DATETIME에 담기지 않는 날짜가 500이 되지 않는다
    @ParameterizedTest
    @ValueSource(
            strings = {
                "0999-12-31",
                "9999-12-31",
                "+10000-01-01",
                "+999999999-12-31",
                "-999999999-01-01"
            })
    void 조회할_수_있는_범위_밖의_날짜는_400이다(String date) throws Exception {
        mockMvc.perform(listByDate(date, MEMBER_A))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.message").value(not(containsString("java"))));
    }

    // T4
    @ParameterizedTest
    @ValueSource(strings = {"1000-01-01", "9999-12-30"})
    void 조회할_수_있는_범위의_끝_날짜는_200이다(String date) throws Exception {
        mockMvc.perform(listByDate(date, MEMBER_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.date").value(date))
                .andExpect(jsonPath("$.data.meals.length()").value(0));
    }

    // T4
    @Test
    void 날짜가_없으면_400이다() throws Exception {
        mockMvc.perform(authorized(get("/api/v1/meals"), MEMBER_A))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
    }

    // T5
    @Test
    void 자기_식사의_상세가_나온다() throws Exception {
        Meal meal = save(MEMBER_A, at(16, 12, 30), MealType.LUNCH, rice(210), unlisted("할머니 손만두"));
        String clientUuid = meal.getClientUuid();
        flush();

        mockMvc.perform(detail(meal.getId(), MEMBER_A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value(meal.getId()))
                .andExpect(jsonPath("$.data.clientUuid").value(clientUuid))
                .andExpect(jsonPath("$.data.eatenAt").value("2026-10-16T12:30:00+09:00"))
                .andExpect(jsonPath("$.data.mealType").value("LUNCH"))
                .andExpect(jsonPath("$.data.items.length()").value(2))
                .andExpect(jsonPath("$.data.items[0].foodId").value(7))
                .andExpect(jsonPath("$.data.items[0].foodName").value("쌀밥"))
                .andExpect(jsonPath("$.data.items[0].grams").value(210))
                .andExpect(jsonPath("$.data.items[0].listed").value(true))
                .andExpect(jsonPath("$.data.items[0].nutrition.kcal").value(273))
                .andExpect(jsonPath("$.data.items[0].nutrition.carbohydrateG").value(59.0))
                .andExpect(jsonPath("$.data.items[0].nutrition.proteinG").value(5.3))
                .andExpect(jsonPath("$.data.items[0].nutrition.fatG").value(0.6))
                .andExpect(jsonPath("$.data.items[1].foodId").value(nullValue()))
                .andExpect(jsonPath("$.data.items[1].foodName").value("할머니 손만두"))
                .andExpect(jsonPath("$.data.items[1].grams").value(0))
                .andExpect(jsonPath("$.data.items[1].listed").value(false))
                .andExpect(jsonPath("$.data.items[1].nutrition.kcal").value(0))
                .andExpect(jsonPath("$.data.totalNutrition.kcal").value(273))
                .andExpect(jsonPath("$.data.totalNutrition.proteinG").value(5.3));
    }

    // T6
    @Test
    void 다른_회원의_식사_지운_식사_없는_식사는_모두_404다() throws Exception {
        Meal others = save(MEMBER_B, at(16, 12, 0), MealType.LUNCH, rice(210));
        Meal deleted = save(MEMBER_A, at(16, 13, 0), MealType.LUNCH, rice(210));
        deleted.delete(at(16, 13, 10));
        flush();

        for (long mealId : new long[] {others.getId(), deleted.getId(), Long.MAX_VALUE}) {
            mockMvc.perform(detail(mealId, MEMBER_A))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.success").value(false))
                    .andExpect(jsonPath("$.data").value(nullValue()))
                    .andExpect(jsonPath("$.error.code").value("NOT_FOUND"));
        }
    }

    // T7
    @Test
    void 식사_ID가_숫자가_아니면_400이다() throws Exception {
        mockMvc.perform(authorized(get("/api/v1/meals/abc"), MEMBER_A))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
    }

    // T8
    @Test
    void 로그인하지_않으면_401이다() throws Exception {
        mockMvc.perform(get("/api/v1/meals").param("date", "2026-10-16"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/meals/1")).andExpect(status().isUnauthorized());
    }

    // T9
    @Test
    void 온보딩_전_회원은_403이다() throws Exception {
        mockMvc.perform(listByDate("2026-10-16", NOT_ONBOARDED))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("MEMBER_NOT_ONBOARDED"));
        mockMvc.perform(detail(1L, NOT_ONBOARDED))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("MEMBER_NOT_ONBOARDED"));
    }

    // T10
    @Test
    void API_문서에_두_조회가_있다() throws Exception {
        String list = "$.paths['/api/v1/meals'].get";
        String detail = "$.paths['/api/v1/meals/{mealId}'].get";
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(list + ".operationId").value("listMealsByDate"))
                .andExpect(jsonPath(list + ".parameters[?(@.name == 'date')].required").value(true))
                .andExpect(jsonPath(detail + ".operationId").value("getMeal"))
                .andExpect(
                        jsonPath(list + ".description").value(containsString("UNAUTHORIZED(401)")))
                .andExpect(
                        jsonPath(detail + ".description")
                                .value(containsString("UNAUTHORIZED(401)")))
                .andExpect(
                        jsonPath("$.components.schemas.DailyMealsResponse.required")
                                .value(hasItem("asOf")))
                .andExpect(
                        jsonPath(
                                        "$.components.schemas.MealDetailItemResponse.properties.foodId.type")
                                .value(hasItem("null")));
    }

    private MockHttpServletRequestBuilder listByDate(String date, long memberId) {
        return authorized(get("/api/v1/meals").param("date", date), memberId);
    }

    private MockHttpServletRequestBuilder detail(long mealId, long memberId) {
        return authorized(get("/api/v1/meals/" + mealId), memberId);
    }

    private MockHttpServletRequestBuilder authorized(
            MockHttpServletRequestBuilder request, long memberId) {
        String token =
                jwtTokenService.createAccessToken(
                        new AuthenticatedMember(memberId, MemberRole.USER),
                        UUID.randomUUID().toString());
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }

    // 조회용 식사는 첫 저장 순번 1로 만든다.
    private Meal save(long memberId, LocalDateTime eatenAt, MealType type, MealItem... items) {
        return mealRepository.save(
                Meal.record(
                        UUID.randomUUID().toString(),
                        memberId,
                        1,
                        eatenAt,
                        type,
                        List.of(items),
                        eatenAt));
    }

    private void flush() {
        entityManager.flush();
        entityManager.clear();
    }

    private static MealItem rice(int grams) {
        return MealItem.ofFood(
                7L,
                "쌀밥",
                new NutritionPer100g(
                        new BigDecimal("130"),
                        new BigDecimal("28.1"),
                        new BigDecimal("2.5"),
                        new BigDecimal("0.3")),
                new FoodAmount(grams));
    }

    private static MealItem unlisted(String name) {
        return MealItem.unlisted(name);
    }

    private static LocalDateTime at(int day, int hour, int minute) {
        return LocalDateTime.of(2026, 10, day, hour, minute);
    }
}
