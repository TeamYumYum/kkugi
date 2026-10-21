package com.ssafy.kkugi.domain.meal.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ssafy.kkugi.domain.meal.application.MealClock;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTestSupport;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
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
 * 플랜 S15P31E101-151 T1~T15. 저장이 실제로 커밋되도록 테스트 메서드를 트랜잭션으로 감싸지 않고, 앞뒤로 Meal 테이블을 비운다. 그래서 재시도 응답은
 * DB에서 다시 읽은 값이다. 지금은 따로 적지 않으면 2026-10-20 13:00(한국 시간)이다.
 */
@SpringBootTest
@AutoConfigureMockMvc
class MealControllerTest {

    private static final long MEMBER = 1L;
    private static final long OTHER_MEMBER = 2L;
    private static final long NOT_ONBOARDED = 3L;
    private static final String U1 = "0b7e3c2a-5f1d-4c8e-9a6b-2d4f8e1c7a90";
    private static final String NAME_50 = "가".repeat(50);

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenService jwtTokenService;
    @Autowired private JdbcTemplate jdbcTemplate;
    @MockitoBean private MealClock mealClock;
    @MockitoBean private MemberOnboardingStatus onboardingStatus;

    @BeforeEach
    void setUp() {
        given(onboardingStatus.isOnboarded(anyLong()))
                .willAnswer(
                        invocation ->
                                !Long.valueOf(NOT_ONBOARDED).equals(invocation.getArgument(0)));
        now(20, 13, 0);
    }

    @BeforeEach
    @AfterEach
    void cleanMealTables() {
        jdbcTemplate.update("delete from meal_item");
        jdbcTemplate.update("delete from meal");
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

    // T13
    @ParameterizedTest
    @ValueSource(
            strings = {
                "[{\"foodName\":\"만두\",\"foodId\":1,\"grams\":300}]",
                "[{\"foodName\":\"만두\",\"nutrition\":{\"kcal\":500}}]",
                "TOP"
            })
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
                        "clientUuid", "clientRevision", "eatenAt", "mealType", "items");
        assertThat(texts(request.path("required")))
                .containsExactlyInAnyOrder(
                        "clientUuid", "clientRevision", "eatenAt", "mealType", "items");
        assertThat(request.path("properties").path("clientRevision").path("minimum").asInt())
                .isEqualTo(1);
        assertThat(texts(request.path("properties").path("mealType").path("enum")))
                .containsExactly("BREAKFAST", "LUNCH", "DINNER", "SNACK");
        JsonNode item = schemas.path("MealItemRequest");
        assertThat(names(item.path("properties"))).containsExactly("foodName");
        assertThat(texts(item.path("required"))).containsExactly("foodName");
        assertThat(request.has("additionalProperties")).isFalse();
        assertThat(item.has("additionalProperties")).isFalse();

        assertAllRequired(schemas.path("MealResponse"));
        assertAllRequired(schemas.path("MealItemResponse"));
        assertAllRequired(schemas.path("MealNutritionResponse"));
        for (String schema : List.of("MealResponse", "MealItemResponse", "MealNutritionResponse")) {
            JsonNode properties = schemas.path(schema).path("properties");
            for (String property : names(properties)) {
                assertThat(nullable(properties.path(property)))
                        .as(schema + "." + property)
                        .isEqualTo(property.equals("foodId"));
            }
        }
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
        return "{\"clientUuid\":\"%s\",\"clientRevision\":1,\"eatenAt\":\"2026-10-20T12:30:00+09:00\",\"mealType\":\"LUNCH\",\"items\":%s}"
                .formatted(uuid, items);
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

    private static List<String> names(JsonNode object) {
        List<String> names = new ArrayList<>();
        object.fieldNames().forEachRemaining(names::add);
        return names;
    }

    private static List<String> texts(JsonNode array) {
        List<String> texts = new ArrayList<>();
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
