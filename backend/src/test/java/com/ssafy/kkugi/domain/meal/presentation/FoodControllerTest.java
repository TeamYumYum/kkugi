package com.ssafy.kkugi.domain.meal.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.meal.model.Food;
import com.ssafy.kkugi.domain.meal.model.FoodRepository;
import com.ssafy.kkugi.domain.meal.model.NutritionPer100g;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// GET /api/v1/foods의 응답 형식(API 규약 4장)과 잘못된 쿼리의 400(API 규약 3·5장).
// 공개 경로가 아니므로 로그인한 회원의 액세스 토큰을 붙여 부른다(API 규약 6장, 인증 설계 4장).
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class FoodControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private FoodRepository foodRepository;

    @Test
    void 동명_상품은_업체를_표시하고_업체명으로도_검색한다() throws Exception {
        NutritionPer100g nutrition =
                new NutritionPer100g(
                        new BigDecimal("140"), new BigDecimal("19.98"),
                        new BigDecimal("4.84"), new BigDecimal("4.55"));
        foodRepository.save(new Food("BRAND-A", "테스트음식", nutrition, null, true, "업체A"));
        foodRepository.save(new Food("BRAND-B", "테스트음식", nutrition, null, true, "업체B"));
        mockMvc.perform(authorized(get("/api/v1/foods").param("keyword", "테스트음식")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(2))
                .andExpect(jsonPath("$.data.items[0].name").value("테스트음식 [업체A]"))
                .andExpect(jsonPath("$.data.items[1].name").value("테스트음식 [업체B]"));
        mockMvc.perform(authorized(get("/api/v1/foods").param("keyword", "업체B")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].name").value("테스트음식 [업체B]"));
    }

    @Autowired private JwtTokenService jwtTokenService;
    @MockitoBean private MemberOnboardingStatus onboardingStatus;

    // 보호 API는 온보딩을 마친 회원만 부를 수 있다(REQ-MEMBER-07). 이 테스트의 회원은 DB에 없으므로 온보딩 완료로 둔다
    @BeforeEach
    void onboardedMember() {
        given(onboardingStatus.isOnboarded(anyLong())).willReturn(true);
    }

    @Test
    void 검색_결과를_규약_형식으로_돌려준다() throws Exception {
        save("참치김밥");
        save("김밥");

        mockMvc.perform(authorized(get("/api/v1/foods").param("keyword", "김밥")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.error").isEmpty())
                .andExpect(jsonPath("$.data.items.length()").value(2))
                .andExpect(jsonPath("$.data.items[0].id").isNumber())
                .andExpect(jsonPath("$.data.items[0].name").value("김밥"))
                .andExpect(jsonPath("$.data.items[0].nutritionPer100g.kcal").value(140))
                .andExpect(jsonPath("$.data.items[0].nutritionPer100g.carbohydrateG").value(19.98))
                .andExpect(jsonPath("$.data.items[0].nutritionPer100g.proteinG").value(4.84))
                .andExpect(jsonPath("$.data.items[0].nutritionPer100g.fatG").value(4.55))
                .andExpect(jsonPath("$.data.items[1].name").value("참치김밥"));
    }

    @Test
    void 결과가_없으면_빈_목록_200이다() throws Exception {
        save("김밥");

        mockMvc.perform(authorized(get("/api/v1/foods").param("keyword", "없는음식")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.items").isArray())
                .andExpect(jsonPath("$.data.items.length()").value(0));
    }

    @Test
    void 검색어가_없거나_비었거나_50자를_넘으면_400이다() throws Exception {
        expectInvalid(authorized(get("/api/v1/foods")));
        expectInvalid(authorized(get("/api/v1/foods").param("keyword", "")));
        expectInvalid(authorized(get("/api/v1/foods").param("keyword", "  ")));
        expectInvalid(authorized(get("/api/v1/foods").param("keyword", "가".repeat(51))));

        mockMvc.perform(authorized(get("/api/v1/foods").param("keyword", "가".repeat(50))))
                .andExpect(status().isOk());
        mockMvc.perform(
                        authorized(
                                get("/api/v1/foods").param("keyword", " " + "가".repeat(50) + " ")))
                .andExpect(status().isOk());
    }

    @Test
    void 유니코드_공백뿐인_검색어는_400이다() throws Exception {
        expectInvalid(authorized(get(java.net.URI.create("/api/v1/foods?keyword=%C2%A0"))));
    }

    @Test
    void 토큰이_없으면_401이다() throws Exception {
        mockMvc.perform(get("/api/v1/foods").param("keyword", "김밥"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
    }

    @Test
    void 온보딩_전_회원은_403이다() throws Exception {
        given(onboardingStatus.isOnboarded(anyLong())).willReturn(false);

        mockMvc.perform(authorized(get("/api/v1/foods").param("keyword", "김밥")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("MEMBER_NOT_ONBOARDED"));
    }

    @Test
    void pagingReturnsDistinctPagesAndTotalCount() throws Exception {
        IntStream.rangeClosed(1, 25).forEach(i -> save("Food%02d".formatted(i)));

        mockMvc.perform(
                        authorized(
                                get("/api/v1/foods").param("keyword", "Food").param("page", "1")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page").value(1))
                .andExpect(jsonPath("$.data.size").value(20))
                .andExpect(jsonPath("$.data.totalElements").value(25))
                .andExpect(jsonPath("$.data.items.length()").value(5))
                .andExpect(jsonPath("$.data.items[0].name").value("Food21"))
                .andExpect(jsonPath("$.data.items[4].name").value("Food25"));

        mockMvc.perform(
                        authorized(
                                get("/api/v1/foods").param("keyword", "Food").param("page", "2")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(0))
                .andExpect(jsonPath("$.data.totalElements").value(25));
    }

    @Test
    void invalidPagingValuesReturn400() throws Exception {
        expectInvalid(
                authorized(get("/api/v1/foods").param("keyword", "Food").param("page", "-1")));
        expectInvalid(
                authorized(get("/api/v1/foods").param("keyword", "Food").param("page", "10001")));
        expectInvalid(authorized(get("/api/v1/foods").param("keyword", "Food").param("size", "0")));
        expectInvalid(
                authorized(get("/api/v1/foods").param("keyword", "Food").param("size", "21")));
    }

    @Test
    void API_문서에_음식_검색_계약이_나온다() throws Exception {
        String body =
                mockMvc.perform(get("/v3/api-docs"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString(StandardCharsets.UTF_8);
        JsonNode root = JsonMapper.builder().build().readTree(body);
        JsonNode operation = root.path("paths").path("/api/v1/foods").path("get");
        assertThat(operation.path("description").asText())
                .contains("INVALID_INPUT", "MEMBER_NOT_ONBOARDED");
        // 운동 검색의 operationId(search)를 바꾸지 않는다. 겹치면 springdoc이 한쪽 이름에 번호를 붙인다
        assertThat(operation.path("operationId").asText()).isEqualTo("searchFoods");
        assertThat(root.at("/paths/~1api~1v1~1exercises/get/operationId").asText())
                .isEqualTo("search");

        JsonNode parameters = operation.path("parameters");
        assertThat(parameters.size()).isEqualTo(3);
        assertThat(parameters.get(0).path("name").asText()).isEqualTo("keyword");
        assertThat(parameters.get(0).path("in").asText()).isEqualTo("query");
        assertThat(parameters.get(0).path("required").asBoolean()).isTrue();
        assertThat(parameters.get(0).at("/schema/minLength").asInt()).isEqualTo(1);
        assertThat(parameters.get(0).at("/schema/maxLength").asInt()).isEqualTo(50);
        assertThat(parameters.get(1).path("name").asText()).isEqualTo("page");
        assertThat(parameters.get(2).path("name").asText()).isEqualTo("size");

        JsonNode schemas = root.path("components").path("schemas");
        assertRequiredAndNotNullable(
                schemas.path("FoodSearchResponse"), "items", "page", "size", "totalElements");
        assertThat(strings(schemas.path("FoodResponse").path("required")))
                .containsExactlyInAnyOrder(
                        "id", "name", "nutritionPer100g", "servingGrams", "owned");
        // OpenAPI 3.1은 nullable 대신 type 배열에 null을 넣는다
        assertThat(strings(schemas.at("/FoodResponse/properties/servingGrams/type")))
                .containsExactlyInAnyOrder("integer", "null");
        assertThat(schemas.at("/FoodResponse/properties/owned/nullable").asBoolean()).isFalse();
        assertThat(root.at("/paths/~1api~1v1~1foods/post/operationId").asText())
                .isEqualTo("createMemberFood");
        assertThat(root.at("/paths/~1api~1v1~1foods~1{foodId}/delete/operationId").asText())
                .isEqualTo("hideMemberFood");
        assertRequiredAndNotNullable(
                schemas.path("FoodNutritionResponse"), "kcal", "carbohydrateG", "proteinG", "fatG");
    }

    // ---- 개인 음식(S15P31E101-656) ----

    private static final String CLIENT = "7a1e9c3b-2d4f-4b6a-8c0e-1f3a5b7d9e20";

    private static String createBody(String clientUuid, String kcal) {
        return """
                {"clientUuid":"%s","name":"  할머니 손만두 ","servingGrams":200,"kcal":%s,"carbohydrateG":55.5}
                """
                .formatted(clientUuid, kcal);
    }

    private MockHttpServletRequestBuilder createRequest(long memberId, String body) {
        return authorized(
                post("/api/v1/foods").contentType(MediaType.APPLICATION_JSON).content(body),
                memberId);
    }

    // T18
    @Test
    void 개인_음식을_만들면_201이고_같은_UUID를_다시_보내면_200이다() throws Exception {
        String body =
                mockMvc.perform(createRequest(1L, createBody(CLIENT, "450")))
                        .andExpect(status().isCreated())
                        .andExpect(
                                org.springframework.test.web.servlet.result.MockMvcResultMatchers
                                        .header()
                                        .string(
                                                HttpHeaders.LOCATION,
                                                org.hamcrest.Matchers.matchesPattern(
                                                        "/api/v1/foods/[0-9]+")))
                        .andExpect(jsonPath("$.data.name").value("할머니 손만두"))
                        .andExpect(jsonPath("$.data.owned").value(true))
                        .andExpect(jsonPath("$.data.servingGrams").value(200))
                        .andExpect(jsonPath("$.data.nutritionPer100g.kcal").value(225))
                        .andExpect(jsonPath("$.data.nutritionPer100g.carbohydrateG").value(27.75))
                        .andReturn()
                        .getResponse()
                        .getContentAsString(StandardCharsets.UTF_8);
        long id = JsonMapper.builder().build().readTree(body).at("/data/id").asLong();

        mockMvc.perform(createRequest(1L, createBody(CLIENT, "450")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(id));
        mockMvc.perform(createRequest(2L, createBody(CLIENT, "450")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("CONFLICT"));
        expectInvalid(createRequest(1L, createBody(UUID.randomUUID().toString(), "null")));
        expectInvalid(createRequest(1L, createBody(UUID.randomUUID().toString(), "2000")));
    }

    // T19
    @Test
    void 자기_개인_음식은_숨기고_남의_음식은_404다() throws Exception {
        long id = memberFood(1L);

        mockMvc.perform(authorized(delete("/api/v1/foods/" + id), 2L))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"));
        mockMvc.perform(authorized(delete("/api/v1/foods/" + id), 1L)).andExpect(status().isOk());
        mockMvc.perform(authorized(delete("/api/v1/foods/" + id), 1L)).andExpect(status().isOk());
        assertThat(foodRepository.findById(id).orElseThrow().isActive()).isFalse();
    }

    // T20
    @Test
    void 검색_응답에_기준_중량과_개인_음식_표시가_있다() throws Exception {
        save("만두");
        memberFood(1L);

        mockMvc.perform(authorized(get("/api/v1/foods").param("keyword", "만두"), 1L))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(2))
                .andExpect(jsonPath("$.data.items[0].owned").value(false))
                .andExpect(jsonPath("$.data.items[0].servingGrams").value(230))
                .andExpect(jsonPath("$.data.items[1].owned").value(true))
                .andExpect(jsonPath("$.data.items[1].servingGrams").value(200));
        mockMvc.perform(authorized(get("/api/v1/foods").param("keyword", "만두"), 2L))
                .andExpect(jsonPath("$.data.items.length()").value(1));
    }

    private long memberFood(long owner) {
        return foodRepository
                .save(
                        Food.memberOwned(
                                owner, UUID.randomUUID(), "할머니 손만두", 200, 450, null, null, null))
                .getId();
    }

    private static void assertRequiredAndNotNullable(JsonNode schema, String... fields) {
        assertThat(strings(schema.path("required"))).containsExactlyInAnyOrder(fields);
        assertThat(schema.path("properties").properties())
                .extracting(Map.Entry::getKey)
                .containsExactlyInAnyOrder(fields);
        for (String field : fields) {
            assertThat(schema.path("properties").path(field).path("nullable").asBoolean())
                    .as(field)
                    .isFalse();
        }
    }

    private static List<String> strings(JsonNode array) {
        return StreamSupport.stream(array.spliterator(), false).map(JsonNode::asText).toList();
    }

    private void expectInvalid(MockHttpServletRequestBuilder request) throws Exception {
        mockMvc.perform(request)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
    }

    private MockHttpServletRequestBuilder authorized(MockHttpServletRequestBuilder request) {
        return authorized(request, 1L);
    }

    private MockHttpServletRequestBuilder authorized(
            MockHttpServletRequestBuilder request, long memberId) {
        String token =
                jwtTokenService.createAccessToken(
                        new AuthenticatedMember(memberId, MemberRole.USER),
                        UUID.randomUUID().toString());
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }

    private void save(String name) {
        foodRepository.save(
                new Food(
                        "S-" + name,
                        name,
                        new NutritionPer100g(
                                new BigDecimal("140"),
                                new BigDecimal("19.98"),
                                new BigDecimal("4.84"),
                                new BigDecimal("4.55")),
                        230,
                        true));
    }
}
