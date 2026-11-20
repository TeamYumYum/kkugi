package com.ssafy.kkugi.domain.meal.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ssafy.kkugi.domain.growth.application.FirstRecordBadgeAwarder;
import com.ssafy.kkugi.domain.growth.application.FirstRecordBadgeQuery;
import com.ssafy.kkugi.domain.growth.application.GrowthBadge;
import com.ssafy.kkugi.domain.meal.application.MealClock;
import com.ssafy.kkugi.domain.meal.model.Food;
import com.ssafy.kkugi.domain.meal.model.FoodRepository;
import com.ssafy.kkugi.domain.meal.model.NutritionPer100g;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTestSupport;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.hamcrest.CustomMatcher;
import org.hamcrest.Matcher;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * 플랜 S15P31E101-151 T1~T15와 플랜 S15P31E101-589 T5-T7·T11. 저장이 실제로 커밋되도록 테스트 메서드를 트랜잭션으로 감싸지 않고, 앞뒤로
 * Meal 테이블을 비운다. 그래서 재시도 응답은 DB에서 다시 읽은 값이다. 지금은 따로 적지 않으면 2026-10-20 13:00(한국 시간)이다.
 */
@SpringBootTest
@AutoConfigureMockMvc
class MealControllerTest {

    private static final long MEMBER = 1L;
    private static final long OTHER_MEMBER = 2L;
    private static final long NOT_ONBOARDED = 3L;
    private static final String U1 = "0b7e3c2a-5f1d-4c8e-9a6b-2d4f8e1c7a90";
    private static final String NAME_50 = "가".repeat(50);

    @Test
    void 카드에서_기록하면_표시를_저장한다() throws Exception {
        String original = body(U1, 1, "2026-10-20T11:00:00+09:00", "LUNCH", "만두");
        save(MEMBER, withCardFlag(original, true)).andExpect(status().isCreated());
        assertThat(cardFlag()).isTrue();
    }

    @Test
    void 카드_표시를_생략하면_false로_저장한다() throws Exception {
        save(MEMBER, body(U1, 1, "2026-10-20T11:00:00+09:00", "LUNCH", "만두"))
                .andExpect(status().isCreated());
        assertThat(cardFlag()).isFalse();
    }

    @Test
    void 재전송과_높은_순번도_처음_카드_표시를_유지한다() throws Exception {
        String original = body(U1, 1, "2026-10-20T11:00:00+09:00", "LUNCH", "만두");
        save(MEMBER, withCardFlag(original, true)).andExpect(status().isCreated());
        save(MEMBER, withCardFlag(original, false)).andExpect(status().isOk());
        assertThat(cardFlag()).isTrue();
        save(MEMBER, withCardFlag(body(U1, 2, "2026-10-20T12:00:00+09:00", "LUNCH", "김밥"), false))
                .andExpect(status().isOk());
        assertThat(cardFlag()).isTrue();
    }

    private static String withCardFlag(String body, boolean flag) throws Exception {
        var mapper = new ObjectMapper();
        var json = (com.fasterxml.jackson.databind.node.ObjectNode) mapper.readTree(body);
        json.put("fromLastMealCard", flag);
        return mapper.writeValueAsString(json);
    }

    private boolean cardFlag() {
        return jdbcTemplate.queryForObject(
                "select from_last_meal_card from meal where client_uuid = ?", Boolean.class, U1);
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenService jwtTokenService;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private FoodRepository foodRepository;
    @MockitoBean private MealClock mealClock;
    @MockitoBean private MemberOnboardingStatus onboardingStatus;
    @MockitoBean private FirstRecordBadgeAwarder badgeAwarder;
    @MockitoBean private FirstRecordBadgeQuery badgeQuery;

    @BeforeEach
    void setUp() {
        given(onboardingStatus.isOnboarded(anyLong()))
                .willAnswer(
                        invocation ->
                                !Long.valueOf(NOT_ONBOARDED).equals(invocation.getArgument(0)));
        now(20, 13, 0);
    }

    /**
     * 지급기와 획득 조회는 저장 경로 밖의 규칙이므로 여기서는 고정한다. 응답의 newBadges는 지급기의 반환값이 아니라 조회 결과다(플랜 S15P31E101-790
     * D5). 실제 지급과 조회는 MealBadgeAwardIntegrationTest가 본다.
     */
    @BeforeEach
    void stubBadgeAwarder() {
        given(badgeAwarder.award(anyLong(), anyString())).willReturn(List.of());
        given(badgeQuery.earnedSince(anyLong(), anyString(), any())).willReturn(List.of());
    }

    @BeforeEach
    @AfterEach
    void cleanMealTables() {
        jdbcTemplate.update("delete from meal_item");
        jdbcTemplate.update("delete from meal");
        jdbcTemplate.update("delete from food");
    }

    // T1
    @Test
    void 목록에_없는_음식으로_오늘_식사를_만든다() throws Exception {
        String body = body(U1, 1, "2026-10-20T12:30:00+09:00", "LUNCH", "만두", "  떡볶이  ", NAME_50);

        MvcResult created =
                save(MEMBER, body)
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.success").value(true))
                        .andExpect(jsonPath("$.error").doesNotExist())
                        .andExpect(jsonPath("$.data.clientUuid").value(U1))
                        .andExpect(jsonPath("$.data.clientRevision").value(1))
                        .andExpect(jsonPath("$.data.eatenAt").value("2026-10-20T12:30:00+09:00"))
                        .andExpect(jsonPath("$.data.mealType").value("LUNCH"))
                        .andExpect(jsonPath("$.data.items.length()").value(3))
                        .andExpect(jsonPath("$.data.items[0].foodName").value("만두"))
                        .andExpect(jsonPath("$.data.items[1].foodName").value("떡볶이"))
                        .andExpect(jsonPath("$.data.items[2].foodName").value(NAME_50))
                        .andExpect(jsonPath("$.data.items[0].foodId").isEmpty())
                        .andExpect(jsonPath("$.data.items[0].grams").value(0))
                        .andExpect(jsonPath("$.data.items[0].listed").value(false))
                        .andExpect(jsonPath("$.data.items[0].nutrition.kcal").value(zero()))
                        .andExpect(
                                jsonPath("$.data.items[0].nutrition.carbohydrateG").value(zero()))
                        .andExpect(jsonPath("$.data.items[0].nutrition.proteinG").value(zero()))
                        .andExpect(jsonPath("$.data.items[0].nutrition.fatG").value(zero()))
                        .andExpect(jsonPath("$.data.totalNutrition.kcal").value(zero()))
                        .andExpect(jsonPath("$.data.totalNutrition.fatG").value(zero()))
                        .andReturn();
        long id =
                new ObjectMapper()
                        .readTree(created.getResponse().getContentAsString())
                        .path("data")
                        .path("id")
                        .asLong();
        assertThat(created.getResponse().getHeader(HttpHeaders.LOCATION))
                .isEqualTo("/api/v1/meals/" + id);

        assertThat(mealCount(U1)).isEqualTo(1);
        Map<String, Object> meal =
                jdbcTemplate.queryForMap(
                        "select member_id, client_revision from meal where client_uuid = ?", U1);
        assertThat(((Number) meal.get("member_id")).longValue()).isEqualTo(MEMBER);
        assertThat(((Number) meal.get("client_revision")).intValue()).isEqualTo(1);
        List<Map<String, Object>> items =
                jdbcTemplate.queryForList(
                        "select grams, kcal_per_100g, carbohydrate_g_per_100g, protein_g_per_100g,"
                                + " fat_g_per_100g from meal_item order by item_order");
        assertThat(items).hasSize(3);
        for (Map<String, Object> item : items) {
            assertThat(item.values()).allSatisfy(value -> assertThat(isZero(value)).isTrue());
        }
    }

    // T2
    @ParameterizedTest
    @ValueSource(strings = {"same", "sameInstantOtherOffset"})
    void 같은_순번과_같은_내용은_첫_결과를_200으로_돌려준다(String retry) throws Exception {
        String first = body(U1, 1, "2026-10-20T12:30:00.1234567+09:00", "LUNCH", "만두");
        String again =
                retry.equals("same")
                        ? first
                        : body(U1, 1, "2026-10-20T03:30:00.1234567Z", "LUNCH", " 만두 ");
        long id = createdId(save(MEMBER, first));

        save(MEMBER, again)
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist(HttpHeaders.LOCATION))
                .andExpect(jsonPath("$.data.id").value(id))
                .andExpect(jsonPath("$.data.clientRevision").value(1))
                .andExpect(jsonPath("$.data.eatenAt").value("2026-10-20T12:30:00.123456+09:00"))
                .andExpect(jsonPath("$.data.items[0].foodName").value("만두"));

        assertThat(mealCount(U1)).isEqualTo(1);
        assertThat(itemNames(U1)).containsExactly("만두");
        assertThat(revision(U1)).isEqualTo(1);
    }

    // T3
    @Test
    void 자정이_지난_같은_순번_재시도도_기존_식사를_돌려준다() throws Exception {
        now(20, 23, 50);
        String body = body(U1, 1, "2026-10-20T23:40:00+09:00", "SNACK", "라면");
        long id = createdId(save(MEMBER, body));

        now(21, 0, 5);
        save(MEMBER, body).andExpect(status().isOk()).andExpect(jsonPath("$.data.id").value(id));
    }

    // T4
    @ParameterizedTest
    @ValueSource(strings = {"name", "mealType", "eatenAt"})
    void 같은_순번에_다른_내용이면_409이고_바꾸지_않는다(String changed) throws Exception {
        save(MEMBER, body(U1, 2, "2026-10-20T12:30:00+09:00", "LUNCH", "만두"))
                .andExpect(status().isCreated());
        String different =
                switch (changed) {
                    case "name" -> body(U1, 2, "2026-10-20T12:30:00+09:00", "LUNCH", "김밥");
                    case "mealType" -> body(U1, 2, "2026-10-20T12:30:00+09:00", "DINNER", "만두");
                    default -> body(U1, 2, "2026-10-20T12:00:00+09:00", "LUNCH", "만두");
                };

        assertError(save(MEMBER, different), 409, "MEAL_CLIENT_REVISION_CONFLICT");

        assertThat(itemNames(U1)).containsExactly("만두");
        assertThat(revision(U1)).isEqualTo(2);
        assertThat(mealType(U1)).isEqualTo("LUNCH");
    }

    // T5
    @Test
    void 높은_순번은_고치고_늦게_온_낮은_순번은_적용하지_않는다() throws Exception {
        long id = createdId(save(MEMBER, body(U1, 1, "2026-10-20T12:30:00+09:00", "LUNCH", "만두")));

        save(MEMBER, body(U1, 3, "2026-10-20T12:45:00+09:00", "DINNER", "김밥"))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist(HttpHeaders.LOCATION))
                .andExpect(jsonPath("$.data.id").value(id))
                .andExpect(jsonPath("$.data.clientRevision").value(3))
                .andExpect(jsonPath("$.data.mealType").value("DINNER"))
                .andExpect(jsonPath("$.data.eatenAt").value("2026-10-20T12:45:00+09:00"))
                .andExpect(jsonPath("$.data.items[0].foodName").value("김밥"));
        save(MEMBER, body(U1, 2, "2026-10-20T12:50:00+09:00", "LUNCH", "라면"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.clientRevision").value(3))
                .andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].foodName").value("김밥"));

        assertThat(mealCount(U1)).isEqualTo(1);
        assertThat(itemNames(U1)).containsExactly("김밥");
        assertThat(revision(U1)).isEqualTo(3);
    }

    // T6
    @Test
    void 첫_요청의_순번이_1보다_커도_만든다() throws Exception {
        String u2 = UUID.randomUUID().toString();
        save(MEMBER, body(u2, 5, "2026-10-20T12:30:00+09:00", "LUNCH", "만두"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.clientRevision").value(5));

        save(MEMBER, body(u2, 4, "2026-10-20T12:00:00+09:00", "LUNCH", "김밥"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.clientRevision").value(5))
                .andExpect(jsonPath("$.data.items[0].foodName").value("만두"));
    }

    // T7
    @Test
    void 지난_날짜의_식사는_높은_순번으로도_고치지_않는다() throws Exception {
        now(20, 23, 50);
        save(MEMBER, body(U1, 1, "2026-10-20T23:40:00+09:00", "SNACK", "라면"))
                .andExpect(status().isCreated());

        now(21, 0, 5);
        assertError(
                save(MEMBER, body(U1, 2, "2026-10-21T00:01:00+09:00", "SNACK", "김밥")),
                409,
                "MEAL_PAST_DAY_LOCKED");

        assertThat(itemNames(U1)).containsExactly("라면");
        assertThat(revision(U1)).isEqualTo(1);
    }

    // T8
    @ParameterizedTest
    @ValueSource(ints = {1, 9})
    void 다른_회원이_쓴_UUID는_409이고_기존_식사는_그대로다(int revision) throws Exception {
        save(MEMBER, body(U1, 1, "2026-10-20T12:30:00+09:00", "LUNCH", "만두"))
                .andExpect(status().isCreated());
        String body =
                revision == 1
                        ? body(U1, 1, "2026-10-20T12:30:00+09:00", "LUNCH", "만두")
                        : body(U1, revision, "2026-10-20T12:40:00+09:00", "DINNER", "김밥");

        assertError(save(OTHER_MEMBER, body), 409, "MEAL_CLIENT_UUID_CONFLICT");

        assertThat(mealCount(U1)).isEqualTo(1);
        assertThat(
                        jdbcTemplate.queryForObject(
                                "select member_id from meal where client_uuid = ?", Long.class, U1))
                .isEqualTo(MEMBER);
        assertThat(itemNames(U1)).containsExactly("만두");
        assertThat(revision(U1)).isEqualTo(1);
    }

    // T9
    @ParameterizedTest
    @ValueSource(strings = {"none", "forged", "notOnboarded"})
    void 인증이_없거나_틀리거나_온보딩_전이면_거절한다(String auth) throws Exception {
        MockHttpServletRequestBuilder request =
                post("/api/v1/meals")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(U1, 1, "2026-10-20T12:30:00+09:00", "LUNCH", "만두"));
        switch (auth) {
            case "forged" ->
                    request.header(
                            HttpHeaders.AUTHORIZATION,
                            "Bearer "
                                    + JwtTestSupport.tokenService(
                                                    JwtTestSupport.OTHER_SECRET, Clock.systemUTC())
                                            .createAccessToken(
                                                    new AuthenticatedMember(
                                                            MEMBER, MemberRole.USER),
                                                    UUID.randomUUID().toString()));
            case "notOnboarded" -> request.header(HttpHeaders.AUTHORIZATION, bearer(NOT_ONBOARDED));
            default -> {}
        }

        ResultActions result = mockMvc.perform(request);

        if (auth.equals("notOnboarded")) {
            assertError(result, 403, "MEMBER_NOT_ONBOARDED");
        } else {
            assertError(result, 401, "UNAUTHORIZED");
        }
        assertThat(mealCount(U1)).isZero();
    }

    // T10
    @ParameterizedTest
    @ValueSource(
            strings = {
                "2026-10-20T13:00:01+09:00",
                "2026-10-19T23:59:59+09:00",
                "2026-10-19T14:59:59Z"
            })
    void 오늘_범위_밖의_시각은_400이다(String eatenAt) throws Exception {
        assertError(
                save(MEMBER, body(U1, 1, eatenAt, "LUNCH", "만두")),
                400,
                "MEAL_EATEN_AT_OUT_OF_RANGE");

        assertThat(mealCount(U1)).isZero();
    }

    // T10 (d), T6의 경계: 한국 시간 0시와 지금, 다른 오프셋의 0시는 저장된다
    @Test
    void 높은_순번의_미래_시각은_400이고_오늘_경계는_저장된다() throws Exception {
        save(MEMBER, body(U1, 1, "2026-10-20T12:30:00+09:00", "LUNCH", "만두"))
                .andExpect(status().isCreated());
        assertError(
                save(MEMBER, body(U1, 2, "2026-10-20T13:00:01+09:00", "LUNCH", "김밥")),
                400,
                "MEAL_EATEN_AT_OUT_OF_RANGE");
        assertThat(itemNames(U1)).containsExactly("만두");
        assertThat(revision(U1)).isEqualTo(1);

        for (String eatenAt :
                List.of(
                        "2026-10-20T00:00:00+09:00",
                        "2026-10-20T13:00:00+09:00",
                        "2026-10-19T15:00:00Z")) {
            save(MEMBER, body(UUID.randomUUID().toString(), 1, eatenAt, "SNACK", "사과"))
                    .andExpect(status().isCreated());
        }
        save(MEMBER, body(UUID.randomUUID().toString(), 1, "2026-10-19T15:00:00Z", "SNACK", "배"))
                .andExpect(jsonPath("$.data.eatenAt").value("2026-10-20T00:00:00+09:00"));
    }

    // T11
    @ParameterizedTest
    @ValueSource(strings = {"", ",\"items\":null", ",\"items\":[]"})
    void 음식이_없으면_400이다(String items) throws Exception {
        String body =
                "{\"clientUuid\":\"%s\",\"clientRevision\":1,\"eatenAt\":\"2026-10-20T12:30:00+09:00\",\"mealType\":\"LUNCH\"%s}"
                        .formatted(U1, items);

        assertError(save(MEMBER, body), 400, "MEAL_ITEM_REQUIRED");

        assertThat(mealCount(U1)).isZero();
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2})
    void 기존_식사의_순번과_관계없이_음식이_없으면_400이다(int revision) throws Exception {
        createdId(save(MEMBER, body(U1, 2, "2026-10-20T12:30:00+09:00", "LUNCH", "만두")));

        assertError(
                save(MEMBER, body(U1, revision, "2026-10-20T12:30:00+09:00", "LUNCH")),
                400,
                "MEAL_ITEM_REQUIRED");

        assertThat(mealCount(U1)).isEqualTo(1);
        assertThat(revision(U1)).isEqualTo(2);
    }

    // T12
    @ParameterizedTest
    @ValueSource(
            strings = {
                "[{\"foodName\":\"\"}]",
                "[{\"foodName\":\"   \"}]",
                "LONG",
                "[{\"foodName\":null}]",
                "[null]",
                "[{\"foodName\":\"만두\"},{\"foodName\":\"\"}]"
            })
    void 음식_이름이_틀리면_아무것도_저장하지_않는다(String items) throws Exception {
        String json = items.equals("LONG") ? "[{\"foodName\":\"" + "가".repeat(51) + "\"}]" : items;

        assertError(save(MEMBER, withItems(U1, json)), 400, "INVALID_INPUT");

        assertThat(mealCount(U1)).isZero();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "[{\"foodId\":7,\"grams\":0}]",
                "[{\"foodName\":\"   \"}]",
                "[{\"foodId\":7,\"grams\":150.5}]",
                "[{\"foodId\":7,\"grams\":100,\"foodName\":\"밥\"}]",
                "[null]"
            })
    void 낮거나_같은_순번도_잘못된_항목은_거절한다(String items) throws Exception {
        createdId(save(MEMBER, body(U1, 2, "2026-10-20T12:30:00+09:00", "LUNCH", "만두")));

        for (int revision : List.of(1, 2)) {
            assertError(save(MEMBER, withItems(U1, revision, items)), 400, "INVALID_INPUT");
        }

        assertThat(revision(U1)).isEqualTo(2);
        assertThat(mealCount(U1)).isEqualTo(1);
    }

    @Test
    void 이름의_앞뒤_공백을_제거한_뒤_길이를_검증한다() throws Exception {
        String name = "가".repeat(50);

        save(MEMBER, withItems(U1, "[{\"foodName\":\"  " + name + "  \"}]"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.items[0].foodName").value(name));
    }

    // T13
    @ParameterizedTest
    @ValueSource(strings = {"[{\"foodName\":\"만두\",\"nutrition\":{\"kcal\":500}}]", "TOP"})
    void 정의하지_않은_필드는_무시한다(String items) throws Exception {
        String body =
                items.equals("TOP")
                        ? "{\"memberId\":2,\"photoId\":\"p1\","
                                + withItems(U1, "[{\"foodName\":\"만두\"}]").substring(1)
                        : withItems(U1, items);

        save(MEMBER, body)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.items[0].foodName").value("만두"))
                .andExpect(jsonPath("$.data.items[0].foodId").isEmpty())
                .andExpect(jsonPath("$.data.items[0].grams").value(0))
                .andExpect(jsonPath("$.data.items[0].nutrition.kcal").value(zero()));

        assertThat(
                        jdbcTemplate.queryForObject(
                                "select member_id from meal where client_uuid = ?", Long.class, U1))
                .isEqualTo(MEMBER);
        assertThat(
                        jdbcTemplate.queryForObject(
                                "select count(*) from meal_item where food_id is null and grams = 0",
                                Integer.class))
                .isEqualTo(1);
    }

    // T14
    @ParameterizedTest
    @ValueSource(
            strings = {
                "{\"clientRevision\":1,\"eatenAt\":\"2026-10-20T12:30:00+09:00\",\"mealType\":\"LUNCH\",\"items\":[{\"foodName\":\"만두\"}]}",
                "{\"clientUuid\":\"abc\",\"clientRevision\":1,\"eatenAt\":\"2026-10-20T12:30:00+09:00\",\"mealType\":\"LUNCH\",\"items\":[{\"foodName\":\"만두\"}]}",
                "{\"clientUuid\":\"U1\",\"eatenAt\":\"2026-10-20T12:30:00+09:00\",\"mealType\":\"LUNCH\",\"items\":[{\"foodName\":\"만두\"}]}",
                "{\"clientUuid\":\"U1\",\"clientRevision\":0,\"eatenAt\":\"2026-10-20T12:30:00+09:00\",\"mealType\":\"LUNCH\",\"items\":[{\"foodName\":\"만두\"}]}",
                "{\"clientUuid\":\"U1\",\"clientRevision\":-1,\"eatenAt\":\"2026-10-20T12:30:00+09:00\",\"mealType\":\"LUNCH\",\"items\":[{\"foodName\":\"만두\"}]}",
                "{\"clientUuid\":\"U1\",\"clientRevision\":1,\"eatenAt\":\"2026-10-20T12:30:00+09:00\",\"items\":[{\"foodName\":\"만두\"}]}",
                "{\"clientUuid\":\"U1\",\"clientRevision\":1,\"eatenAt\":\"2026-10-20T12:30:00+09:00\",\"mealType\":\"BRUNCH\",\"items\":[{\"foodName\":\"만두\"}]}",
                "{\"clientUuid\":\"U1\",\"clientRevision\":1,\"eatenAt\":\"2026-10-20T12:30:00+09:00\",\"mealType\":\"lunch\",\"items\":[{\"foodName\":\"만두\"}]}",
                "{\"clientUuid\":\"U1\",\"clientRevision\":1,\"mealType\":\"LUNCH\",\"items\":[{\"foodName\":\"만두\"}]}",
                "{\"clientUuid\":\"U1\",\"clientRevision\":1,\"eatenAt\":\"2026-10-20T12:30:00\",\"mealType\":\"LUNCH\",\"items\":[{\"foodName\":\"만두\"}]}",
                "{\"clientUuid\":\"U1\",\"clientRevision\":1,\"eatenAt\":\"오늘 점심\",\"mealType\":\"LUNCH\",\"items\":[{\"foodName\":\"만두\"}]}",
                "not-json"
            })
    void 필수_값이_없거나_형식이_틀리면_400이다(String body) throws Exception {
        assertError(save(MEMBER, body.replace("\"U1\"", "\"" + U1 + "\"")), 400, "INVALID_INPUT");

        assertThat(jdbcTemplate.queryForObject("select count(*) from meal", Integer.class))
                .isZero();
    }

    // S15P31E101-179 C1
    @Test
    void 목록_음식과_직접_입력을_섞어_저장한다() throws Exception {
        long rice = rice();
        long kimbap = food("TEST-KIMBAP", "김밥", "140", "19.98", "4.84", "4.55", true);
        String items =
                "[{\"foodId\":%d,\"grams\":210},{\"foodName\":\"할머니 손만두\"},{\"foodId\":%d,\"grams\":230}]"
                        .formatted(rice, kimbap);

        MvcResult created =
                save(MEMBER, withItems(U1, 1, items))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.data.items.length()").value(3))
                        .andExpect(jsonPath("$.data.items[0].foodId").value(rice))
                        .andExpect(jsonPath("$.data.items[0].foodName").value("쌀밥"))
                        .andExpect(jsonPath("$.data.items[0].grams").value(210))
                        .andExpect(jsonPath("$.data.items[0].listed").value(true))
                        .andExpect(jsonPath("$.data.items[0].nutrition.kcal").value(number("273")))
                        .andExpect(
                                jsonPath("$.data.items[0].nutrition.carbohydrateG")
                                        .value(number("59.0")))
                        .andExpect(
                                jsonPath("$.data.items[0].nutrition.proteinG").value(number("5.3")))
                        .andExpect(jsonPath("$.data.items[0].nutrition.fatG").value(number("0.6")))
                        .andExpect(jsonPath("$.data.items[1].foodId").isEmpty())
                        .andExpect(jsonPath("$.data.items[1].listed").value(false))
                        .andExpect(jsonPath("$.data.items[1].nutrition.kcal").value(zero()))
                        .andExpect(jsonPath("$.data.items[2].foodName").value("김밥"))
                        .andExpect(jsonPath("$.data.items[2].nutrition.kcal").value(number("322")))
                        .andExpect(
                                jsonPath("$.data.items[2].nutrition.carbohydrateG")
                                        .value(number("46.0")))
                        .andExpect(
                                jsonPath("$.data.items[2].nutrition.proteinG")
                                        .value(number("11.1")))
                        .andExpect(jsonPath("$.data.items[2].nutrition.fatG").value(number("10.5")))
                        .andExpect(jsonPath("$.data.totalNutrition.kcal").value(number("595")))
                        .andExpect(
                                jsonPath("$.data.totalNutrition.carbohydrateG")
                                        .value(number("105.0")))
                        .andExpect(jsonPath("$.data.totalNutrition.proteinG").value(number("16.4")))
                        .andExpect(jsonPath("$.data.totalNutrition.fatG").value(number("11.1")))
                        .andReturn();
        long id =
                new ObjectMapper()
                        .readTree(created.getResponse().getContentAsString())
                        .path("data")
                        .path("id")
                        .asLong();
        assertThat(created.getResponse().getHeader(HttpHeaders.LOCATION))
                .isEqualTo("/api/v1/meals/" + id);

        List<Map<String, Object>> rows =
                jdbcTemplate.queryForList(
                        "select food_id, food_name, grams, kcal_per_100g, carbohydrate_g_per_100g,"
                                + " protein_g_per_100g, fat_g_per_100g from meal_item order by"
                                + " item_order");
        assertThat(rows).hasSize(3);
        assertThat(((Number) rows.get(0).get("food_id")).longValue()).isEqualTo(rice);
        assertThat(rows.get(0).get("food_name")).isEqualTo("쌀밥");
        assertThat(((Number) rows.get(0).get("grams")).intValue()).isEqualTo(210);
        assertThat(new BigDecimal(rows.get(0).get("kcal_per_100g").toString()))
                .isEqualByComparingTo("130");
        assertThat(new BigDecimal(rows.get(0).get("carbohydrate_g_per_100g").toString()))
                .isEqualByComparingTo("28.1");
        assertThat(rows.get(1).get("food_id")).isNull();
        assertThat(((Number) rows.get(2).get("food_id")).longValue()).isEqualTo(kimbap);
        assertThat(new BigDecimal(rows.get(2).get("fat_g_per_100g").toString()))
                .isEqualByComparingTo("4.55");
    }

    // S15P31E101-179 C2
    @Test
    void 합계는_화면에_보이는_항목_값의_합이다() throws Exception {
        long tiny = food("TEST-TINY", "작은 음식", "1.65", "0", "2.55", "0", true);
        String items =
                "[{\"foodId\":%1$d,\"grams\":30},{\"foodId\":%1$d,\"grams\":30},{\"foodId\":%1$d,\"grams\":33}]"
                        .formatted(tiny);

        String content =
                save(MEMBER, withItems(U1, 1, items))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.data.items[0].nutrition.kcal").value(zero()))
                        .andExpect(
                                jsonPath("$.data.items[0].nutrition.proteinG").value(number("0.8")))
                        .andExpect(jsonPath("$.data.items[2].nutrition.kcal").value(number("1")))
                        .andExpect(
                                jsonPath("$.data.items[2].nutrition.proteinG").value(number("0.8")))
                        // 정확한 합 1.5345kcal, 2.3715g을 반올림한 2kcal, 2.4g이 아니라 항목 표시값의 합이다
                        .andExpect(jsonPath("$.data.totalNutrition.kcal").value(number("1")))
                        .andExpect(jsonPath("$.data.totalNutrition.proteinG").value(number("2.4")))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();

        JsonNode data = new ObjectMapper().readTree(content).path("data");
        for (String nutrient : List.of("kcal", "carbohydrateG", "proteinG", "fatG")) {
            BigDecimal sum = BigDecimal.ZERO;
            for (JsonNode item : data.path("items")) {
                sum = sum.add(item.path("nutrition").path(nutrient).decimalValue());
            }
            assertThat(data.path("totalNutrition").path(nutrient).decimalValue())
                    .as(nutrient)
                    .isEqualByComparingTo(sum);
        }
    }

    // S15P31E101-179 C3
    @ParameterizedTest
    @CsvSource({"1, 1", "5000, 5000", "150.0, 150"})
    void 양은_1g_이상_5000g_이하의_정수다(String grams, int stored) throws Exception {
        long rice = rice();

        save(MEMBER, withItems(U1, 1, "[{\"foodId\":%d,\"grams\":%s}]".formatted(rice, grams)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.items[0].grams").value(stored));
    }

    // S15P31E101-179 C3
    @ParameterizedTest
    @ValueSource(strings = {"0", "5001", "-1", "150.5", "null", "3000000000", "MISSING"})
    void 범위_밖이거나_정수가_아닌_양은_400이다(String grams) throws Exception {
        long rice = rice();
        String item =
                grams.equals("MISSING")
                        ? "[{\"foodId\":%d}]".formatted(rice)
                        : "[{\"foodId\":%d,\"grams\":%s}]".formatted(rice, grams);

        assertError(save(MEMBER, withItems(U1, 1, item)), 400, "INVALID_INPUT");

        assertThat(mealCount(U1)).isZero();
    }

    // S15P31E101-179 C4
    @ParameterizedTest
    @ValueSource(strings = {"ABSENT", "INACTIVE", "0", "1.5", "MIXED"})
    void 제공되지_않는_음식_ID는_400이다(String foodId) throws Exception {
        long rice = rice();
        long inactive = food("TEST-OLD", "옛 음식", "100", "10", "10", "1", false);
        long absent = Math.max(rice, inactive) + 1000;
        String items =
                switch (foodId) {
                    case "ABSENT" -> "[{\"foodId\":%d,\"grams\":100}]".formatted(absent);
                    case "INACTIVE" -> "[{\"foodId\":%d,\"grams\":100}]".formatted(inactive);
                    case "MIXED" ->
                            "[{\"foodId\":%d,\"grams\":100},{\"foodId\":%d,\"grams\":100}]"
                                    .formatted(rice, absent);
                    default -> "[{\"foodId\":%s,\"grams\":100}]".formatted(foodId);
                };

        assertError(save(MEMBER, withItems(U1, 1, items)), 400, "INVALID_INPUT");

        assertThat(mealCount(U1)).isZero();
    }

    // S15P31E101-179 C5
    @ParameterizedTest
    @ValueSource(
            strings = {
                "[{\"foodId\":RICE,\"grams\":100,\"foodName\":\"쌀밥\"}]",
                "[{\"foodName\":\"만두\",\"grams\":100}]",
                "[{\"foodName\":\"만두\",\"grams\":0}]",
                "[{\"grams\":100}]",
                "[{}]"
            })
    void 항목_필드_조합이_틀리면_400이다(String items) throws Exception {
        long rice = rice();

        assertError(
                save(MEMBER, withItems(U1, 1, items.replace("RICE", String.valueOf(rice)))),
                400,
                "INVALID_INPUT");

        assertThat(mealCount(U1)).isZero();
    }

    // S15P31E101-179 C6
    @Test
    void 목록_음식의_같은_순번_재시도는_200이다() throws Exception {
        String body = withItems(U1, 1, "[{\"foodId\":%d,\"grams\":210}]".formatted(rice()));
        long id = createdId(save(MEMBER, body));

        save(MEMBER, body)
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist(HttpHeaders.LOCATION))
                .andExpect(jsonPath("$.data.id").value(id))
                .andExpect(jsonPath("$.data.items[0].nutrition.kcal").value(number("273")));

        assertThat(mealCount(U1)).isEqualTo(1);
    }

    // S15P31E101-179 C7
    @Test
    void 높은_순번으로_직접_입력을_목록_음식으로_바꾼다() throws Exception {
        long rice = rice();
        long id = createdId(save(MEMBER, withItems(U1, 1, "[{\"foodName\":\"만두\"}]")));

        save(MEMBER, withItems(U1, 2, "[{\"foodId\":%d,\"grams\":210}]".formatted(rice)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(id))
                .andExpect(jsonPath("$.data.clientRevision").value(2))
                .andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].listed").value(true))
                .andExpect(jsonPath("$.data.totalNutrition.kcal").value(number("273")));

        assertThat(jdbcTemplate.queryForObject("select food_id from meal_item", Long.class))
                .isEqualTo(rice);
    }

    // S15P31E101-179 C8. 같은 본문의 재시도는 현재 음식 목록과 관계없이 저장된 값을 돌려준다.
    @Test
    void 저장한_항목은_음식_목록이_바뀌어도_그대로다() throws Exception {
        long rice = rice();
        String items = "[{\"foodId\":%d,\"grams\":210}]".formatted(rice);
        createdId(save(MEMBER, withItems(U1, 2, items)));

        jdbcTemplate.update("update food set name = '현미밥', kcal_per_100g = 999 where id = ?", rice);

        save(MEMBER, withItems(U1, 1, items))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.clientRevision").value(2))
                .andExpect(jsonPath("$.data.items[0].foodName").value("쌀밥"))
                .andExpect(jsonPath("$.data.items[0].nutrition.kcal").value(number("273")));
        save(MEMBER, withItems(U1, 2, items))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].foodName").value("쌀밥"))
                .andExpect(jsonPath("$.data.items[0].nutrition.kcal").value(number("273")));

        jdbcTemplate.update("update food set is_active = false where id = ?", rice);
        save(MEMBER, withItems(U1, 2, items))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].foodName").value("쌀밥"))
                .andExpect(jsonPath("$.data.items[0].nutrition.kcal").value(number("273")));
        assertError(save(MEMBER, withItems(U1, 3, items)), 400, "INVALID_INPUT");

        Map<String, Object> row =
                jdbcTemplate.queryForMap("select food_name, kcal_per_100g from meal_item");
        assertThat(row.get("food_name")).isEqualTo("쌀밥");
        assertThat(new BigDecimal(row.get("kcal_per_100g").toString())).isEqualByComparingTo("130");
    }

    // S15P31E101-179 C9
    @Test
    void 폰이_보낸_영양은_무시하고_서버가_계산한다() throws Exception {
        String items =
                "[{\"foodId\":%d,\"grams\":210,\"nutrition\":{\"kcal\":9999}}]".formatted(rice());

        save(MEMBER, withItems(U1, 1, items))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.items[0].nutrition.kcal").value(number("273")))
                .andExpect(jsonPath("$.data.totalNutrition.kcal").value(number("273")));
    }

    // T15
    @Test
    void API_문서에_식사_저장_계약이_나온다() throws Exception {
        String json =
                mockMvc.perform(get("/v3/api-docs"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        JsonNode docs = new ObjectMapper().readTree(json);
        JsonNode operation = docs.path("paths").path("/api/v1/meals").path("post");
        JsonNode schemas = docs.path("components").path("schemas");

        assertThat(operation.path("operationId").asText()).isEqualTo("saveMeal");
        for (String code : List.of("200", "201")) {
            assertThat(
                            operation
                                    .path("responses")
                                    .path(code)
                                    .path("content")
                                    .path("*/*")
                                    .path("schema")
                                    .path("$ref")
                                    .asText())
                    .isEqualTo("#/components/schemas/ApiResponseMealResponse");
        }
        assertThat(
                        schemas.path("ApiResponseMealResponse")
                                .path("properties")
                                .path("data")
                                .path("$ref")
                                .asText())
                .isEqualTo("#/components/schemas/MealResponse");
        assertThat(operation.path("description").asText())
                .contains(
                        "MEAL_EATEN_AT_OUT_OF_RANGE(400)",
                        "MEAL_ITEM_REQUIRED(400)",
                        "INVALID_INPUT(400)",
                        "MEAL_PAST_DAY_LOCKED(409)",
                        "MEAL_CLIENT_UUID_CONFLICT(409)",
                        "MEAL_CLIENT_REVISION_CONFLICT(409)",
                        "MEMBER_NOT_ONBOARDED(403)");

        JsonNode request = schemas.path("MealSaveRequest");
        assertThat(names(request.path("properties")))
                .containsExactlyInAnyOrder(
                        "clientUuid",
                        "clientRevision",
                        "eatenAt",
                        "mealType",
                        "photoRecognitionId",
                        "fromLastMealCard",
                        "items");
        assertThat(texts(request.path("required")))
                .containsExactlyInAnyOrder(
                        "clientUuid", "clientRevision", "eatenAt", "mealType", "items");
        assertThat(request.path("properties").path("clientRevision").path("minimum").asInt())
                .isEqualTo(1);
        assertThat(
                        request.path("properties")
                                .path("fromLastMealCard")
                                .path("default")
                                .asBoolean(true))
                .isFalse();
        assertThat(texts(request.path("properties").path("mealType").path("enum")))
                .containsExactly("BREAKFAST", "LUNCH", "DINNER", "SNACK");
        JsonNode item = schemas.path("MealItemRequest");
        JsonNode itemProperties = item.path("properties");
        assertThat(names(itemProperties))
                .containsExactlyInAnyOrder(
                        "candidateRegionNo", "candidateRank", "foodId", "grams", "foodName");
        assertThat(item.has("required")).isFalse();
        assertThat(texts(itemProperties.path("foodId").path("type"))).contains("integer");
        assertThat(itemProperties.path("foodId").path("format").asText()).isEqualTo("int64");
        assertThat(texts(itemProperties.path("grams").path("type"))).contains("integer");
        assertThat(itemProperties.path("grams").path("format").asText()).isEqualTo("int32");
        assertThat(itemProperties.path("grams").path("minimum").asInt()).isEqualTo(1);
        assertThat(itemProperties.path("grams").path("maximum").asInt()).isEqualTo(5000);
        assertThat(operation.path("description").asText())
                .contains("foodId와 grams", "foodName")
                .doesNotContain("지원 전");
        assertThat(request.has("additionalProperties")).isFalse();
        assertThat(item.has("additionalProperties")).isFalse();

        assertThat(texts(schemas.path("MealResponse").path("required")))
                .containsExactlyInAnyOrderElementsOf(
                        names(schemas.path("MealResponse").path("properties")).stream()
                                .filter(name -> !name.equals("photo"))
                                .toList());
        assertAllRequired(schemas.path("MealItemResponse"));
        assertAllRequired(schemas.path("MealNutritionResponse"));
        for (String schema : List.of("MealResponse", "MealItemResponse", "MealNutritionResponse")) {
            JsonNode properties = schemas.path(schema).path("properties");
            for (String property : names(properties)) {
                if (property.equals("photo")) {
                    continue;
                }
                assertThat(nullable(properties.path(property)))
                        .as(schema + "." + property)
                        .isEqualTo(
                                property.equals("foodId")
                                        || property.equals("candidateRank")
                                        || property.equals("candidateRegionNo"));
            }
        }
    }

    // 589 T5. 응답의 newBadges는 식사의 생성 시각 이후에 받은 첫 기록 뱃지를 조회한 결과다(플랜 S15P31E101-790 D5)
    @Test
    void 첫_식사를_저장하면_새로_받은_뱃지를_응답에_담는다() throws Exception {
        // 지급기의 반환값은 응답에 쓰지 않는다. 지급기가 빈 목록을 돌려줘도 조회 결과가 응답에 담긴다
        given(badgeQuery.earnedSince(MEMBER, "DIET", LocalDateTime.of(2026, 10, 20, 13, 0)))
                .willReturn(List.of(dietFirstRecord()));

        save(MEMBER, body(U1, 1, "2026-10-20T12:30:00+09:00", "LUNCH", "만두"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.newBadges.length()").value(1))
                .andExpect(jsonPath("$.data.newBadges[0].code").value("DIET_FIRST_RECORD"))
                .andExpect(jsonPath("$.data.newBadges[0].name").value("식단 첫 기록"))
                .andExpect(jsonPath("$.data.newBadges[0].description").value("첫 식사를 저장했다"))
                .andExpect(jsonPath("$.data.newBadges[0].category").value("DIET"))
                .andExpect(jsonPath("$.data.newBadges[0].conditionKind").value("FIRST_RECORD"))
                .andExpect(jsonPath("$.data.newBadges[0].threshold").value(1))
                .andExpect(
                        jsonPath("$.data.newBadges[0].earnedAt")
                                .value("2026-10-20T13:00:00+09:00"));

        verify(badgeAwarder, times(1)).award(MEMBER, "DIET");
    }

    // 589 T6을 790 D5에 맞춰 바꿨다. 재전송에도 지급을 시도하고, 처음 저장한 시각을 기준으로 조회해 같은 목록을 돌려준다
    @Test
    void 같은_clientUuid로_다시_보내도_같은_첫_기록_뱃지를_돌려준다() throws Exception {
        String body = body(U1, 1, "2026-10-20T12:30:00+09:00", "LUNCH", "만두");
        given(badgeQuery.earnedSince(MEMBER, "DIET", LocalDateTime.of(2026, 10, 20, 13, 0)))
                .willReturn(List.of(dietFirstRecord()));
        save(MEMBER, body).andExpect(status().isCreated());

        // 재전송은 나중에 온다. 그래도 조회 기준은 처음 저장한 시각이다
        now(20, 13, 30);
        save(MEMBER, body)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.newBadges.length()").value(1))
                .andExpect(jsonPath("$.data.newBadges[0].code").value("DIET_FIRST_RECORD"));

        verify(badgeAwarder, times(2)).award(MEMBER, "DIET");
        verify(badgeQuery, times(2))
                .earnedSince(MEMBER, "DIET", LocalDateTime.of(2026, 10, 20, 13, 0));
    }

    // 790 D5. 높은 순번의 재전송도 재전송이다. 처음 저장한 시각을 기준으로 같은 목록을 돌려준다
    @Test
    void 높은_순번으로_다시_보내도_같은_첫_기록_뱃지를_돌려준다() throws Exception {
        given(badgeQuery.earnedSince(MEMBER, "DIET", LocalDateTime.of(2026, 10, 20, 13, 0)))
                .willReturn(List.of(dietFirstRecord()));
        save(MEMBER, body(U1, 1, "2026-10-20T12:30:00+09:00", "LUNCH", "만두"))
                .andExpect(status().isCreated());

        now(20, 13, 30);
        save(MEMBER, body(U1, 2, "2026-10-20T12:45:00+09:00", "DINNER", "김밥"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.clientRevision").value(2))
                .andExpect(jsonPath("$.data.newBadges.length()").value(1))
                .andExpect(jsonPath("$.data.newBadges[0].code").value("DIET_FIRST_RECORD"));
    }

    // 589 T7. 이 기록으로 받은 첫 기록 뱃지가 없으면 응답도 빈 목록이다.
    // 기본 스텁에 기대면 아무것도 막지 못하므로 이번 저장에 쓰는 값을 분명히 둔다(리뷰 R1 F10 · R2 F8).
    // "이미 받은 회원은 정말 못 받는가"는 가짜 조회로 확인할 수 없어
    // MealBadgeAwardIntegrationTest가 실제 DB로 본다.
    @Test
    void 이_기록으로_받은_뱃지가_없으면_응답도_빈_목록이다() throws Exception {
        given(badgeQuery.earnedSince(eq(MEMBER), anyString(), any())).willReturn(List.of());

        save(MEMBER, body(U1, 1, "2026-10-20T12:30:00+09:00", "LUNCH", "만두"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.newBadges").isArray())
                .andExpect(jsonPath("$.data.newBadges.length()").value(0));

        verify(badgeAwarder, times(1)).award(eq(MEMBER), anyString());
    }

    // 790 T7a(589 T11). 첫 기록 지급이 예외를 던지면 응답은 201이고 newBadges는 빈 목록이다. 이때 조회를 부르지 않는다
    @Test
    void 지급기가_실패해도_식사는_저장되고_응답은_정상이다() throws Exception {
        given(badgeAwarder.award(eq(MEMBER), anyString()))
                .willThrow(new IllegalStateException("지급 실패"));
        // 조회했다면 뱃지가 담겼을 상황이다. 그래도 빈 목록이어야 한다
        given(badgeQuery.earnedSince(eq(MEMBER), anyString(), any()))
                .willReturn(List.of(dietFirstRecord()));

        save(MEMBER, body(U1, 1, "2026-10-20T12:30:00+09:00", "LUNCH", "만두"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.clientUuid").value(U1))
                .andExpect(jsonPath("$.data.newBadges.length()").value(0));

        verify(badgeQuery, never()).earnedSince(anyLong(), anyString(), any());
        assertThat(
                        jdbcTemplate.queryForObject(
                                "select count(*) from meal where client_uuid = ?", Long.class, U1))
                .isEqualTo(1L);
    }

    // 지시서 바꿀 동작 5. 조회가 실패해도 응답은 201이고 newBadges는 빈 목록이다
    @Test
    void 조회가_실패해도_식사는_저장되고_응답은_정상이다() throws Exception {
        given(badgeQuery.earnedSince(eq(MEMBER), anyString(), any()))
                .willThrow(new IllegalStateException("조회 실패"));

        save(MEMBER, body(U1, 1, "2026-10-20T12:30:00+09:00", "LUNCH", "만두"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.newBadges.length()").value(0));

        assertThat(
                        jdbcTemplate.queryForObject(
                                "select count(*) from meal where client_uuid = ?", Long.class, U1))
                .isEqualTo(1L);
    }

    private static GrowthBadge dietFirstRecord() {
        return new GrowthBadge(
                "DIET_FIRST_RECORD",
                "식단 첫 기록",
                "첫 식사를 저장했다",
                "DIET",
                "FIRST_RECORD",
                1,
                OffsetDateTime.of(2026, 10, 20, 13, 0, 0, 0, ZoneOffset.ofHours(9)));
    }

    private ResultActions save(long memberId, String body) throws Exception {
        return mockMvc.perform(
                post("/api/v1/meals")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .header(HttpHeaders.AUTHORIZATION, bearer(memberId)));
    }

    private long createdId(ResultActions result) throws Exception {
        String content =
                result.andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        return new ObjectMapper().readTree(content).path("data").path("id").asLong();
    }

    private String bearer(long memberId) {
        return "Bearer "
                + jwtTokenService.createAccessToken(
                        new AuthenticatedMember(memberId, MemberRole.USER),
                        UUID.randomUUID().toString());
    }

    private void now(int day, int hour, int minute) {
        given(mealClock.now()).willReturn(LocalDateTime.of(2026, 10, day, hour, minute));
    }

    private static String body(
            String uuid, int revision, String eatenAt, String mealType, String... names) {
        StringBuilder items = new StringBuilder("[");
        for (int i = 0; i < names.length; i++) {
            items.append(i == 0 ? "" : ",")
                    .append("{\"foodName\":\"")
                    .append(names[i])
                    .append("\"}");
        }
        return "{\"clientUuid\":\"%s\",\"clientRevision\":%d,\"eatenAt\":\"%s\",\"mealType\":\"%s\",\"items\":%s]}"
                .formatted(uuid, revision, eatenAt, mealType, items);
    }

    private static String withItems(String uuid, String items) {
        return withItems(uuid, 1, items);
    }

    private static String withItems(String uuid, int revision, String items) {
        return "{\"clientUuid\":\"%s\",\"clientRevision\":%d,\"eatenAt\":\"2026-10-20T12:30:00+09:00\",\"mealType\":\"LUNCH\",\"items\":%s}"
                .formatted(uuid, revision, items);
    }

    /** 쌀밥. 100그램당 130kcal, 탄수화물 28.1, 단백질 2.5, 지방 0.3(모델 1.1의 예시). */
    private long rice() {
        return food("TEST-RICE", "쌀밥", "130", "28.1", "2.5", "0.3", true);
    }

    private long food(
            String sourceId,
            String name,
            String kcal,
            String carbohydrate,
            String protein,
            String fat,
            boolean active) {
        NutritionPer100g per100g =
                new NutritionPer100g(
                        new BigDecimal(kcal),
                        new BigDecimal(carbohydrate),
                        new BigDecimal(protein),
                        new BigDecimal(fat));
        return foodRepository.save(new Food(sourceId, name, per100g, 100, active)).getId();
    }

    private static void assertError(ResultActions result, int status, String code)
            throws Exception {
        result.andExpect(status().is(status))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.data").isEmpty())
                .andExpect(jsonPath("$.error.code").value(code));
    }

    private int mealCount(String uuid) {
        return jdbcTemplate.queryForObject(
                "select count(*) from meal where client_uuid = ?", Integer.class, uuid);
    }

    private int revision(String uuid) {
        return jdbcTemplate.queryForObject(
                "select client_revision from meal where client_uuid = ?", Integer.class, uuid);
    }

    private String mealType(String uuid) {
        return jdbcTemplate.queryForObject(
                "select meal_type from meal where client_uuid = ?", String.class, uuid);
    }

    private List<String> itemNames(String uuid) {
        return jdbcTemplate.queryForList(
                "select i.food_name from meal_item i join meal m on m.id = i.meal_id"
                        + " where m.client_uuid = ? order by i.item_order",
                String.class,
                uuid);
    }

    private static boolean isZero(Object value) {
        return value instanceof Number n && new BigDecimal(n.toString()).signum() == 0;
    }

    /** 영양 값의 소수 자릿수(0과 0.0)는 계약이 아니므로 숫자 값으로만 비교한다. */
    private static Matcher<Object> zero() {
        return new CustomMatcher<>("숫자 0") {
            @Override
            public boolean matches(Object item) {
                return isZero(item);
            }
        };
    }

    private static Matcher<Object> number(String expected) {
        return new CustomMatcher<>("숫자 " + expected) {
            @Override
            public boolean matches(Object item) {
                return item instanceof Number n
                        && new BigDecimal(n.toString()).compareTo(new BigDecimal(expected)) == 0;
            }
        };
    }

    private static List<String> names(JsonNode object) {
        List<String> names = new ArrayList<>();
        object.fieldNames().forEachRemaining(names::add);
        return names;
    }

    private static List<String> texts(JsonNode array) {
        List<String> texts = new ArrayList<>();
        if (array.isValueNode()) {
            texts.add(array.asText());
        }
        array.forEach(node -> texts.add(node.asText()));
        return texts;
    }

    private static void assertAllRequired(JsonNode schema) {
        assertThat(texts(schema.path("required")))
                .containsExactlyInAnyOrderElementsOf(names(schema.path("properties")));
    }

    /** OpenAPI 3.0의 {@code nullable: true}와 3.1의 {@code type: [..., "null"]}를 모두 받아들인다. */
    private static boolean nullable(JsonNode field) {
        if (field.path("nullable").asBoolean(false)) {
            return true;
        }
        for (JsonNode type : field.path("type")) {
            if ("null".equals(type.asText())) {
                return true;
            }
        }
        return false;
    }
}
