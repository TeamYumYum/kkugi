package com.ssafy.kkugi.domain.meal.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.meal.application.MealPhotoStorage;
import com.ssafy.kkugi.domain.meal.model.Food;
import com.ssafy.kkugi.domain.meal.model.FoodRepository;
import com.ssafy.kkugi.domain.meal.model.Meal;
import com.ssafy.kkugi.domain.meal.model.MealItem;
import com.ssafy.kkugi.domain.meal.model.MealPhoto;
import com.ssafy.kkugi.domain.meal.model.MealPhotoRecognitionRepository;
import com.ssafy.kkugi.domain.meal.model.MealRepository;
import com.ssafy.kkugi.domain.meal.model.MealType;
import com.ssafy.kkugi.domain.meal.model.NutritionPer100g;
import com.ssafy.kkugi.domain.meal.model.PhotoFixtures;
import com.ssafy.kkugi.domain.meal.model.RecognitionCandidate;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * 잃어버린 성공 응답을 같은 Idempotency-Key로 다시 보내도 처음 성공 값을 그대로 돌려주고, 이미 적용된 식사나 그 뒤의 다른 수정을 덮어쓰지 않는지 본다. 쓰기
 * 트랜잭션이 커밋되어야 하므로 테스트 메서드를 트랜잭션으로 감싸지 않는다.
 */
@SpringBootTest
@AutoConfigureMockMvc
class MealIdempotencyCommitTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final long MEMBER = 979_108L;
    private static final String FOOD_SOURCE = "T979108-";

    @Autowired private MockMvc mockMvc;
    @Autowired private MealRepository mealRepository;
    @Autowired private FoodRepository foodRepository;
    @Autowired private MealPhotoRecognitionRepository recognitionRepository;
    @Autowired private JwtTokenService jwtTokenService;
    @Autowired private JdbcTemplate jdbc;
    @MockitoBean private MemberOnboardingStatus onboardingStatus;
    @MockitoSpyBean private MealPhotoStorage photoStorage;

    @BeforeEach
    void setUp() {
        given(onboardingStatus.isOnboarded(anyLong())).willReturn(true);
    }

    @AfterEach
    void cleanUp() {
        jdbc.update(
                "delete from meal_item where meal_id in (select id from meal where member_id = ?)",
                MEMBER);
        jdbc.update("delete from meal where member_id = ?", MEMBER);
        jdbc.update("delete from meal_idempotency_key where member_id = ?", MEMBER);
        jdbc.update(
                "delete from meal_photo_recognition_candidate where recognition_id in"
                        + " (select id from meal_photo_recognition where member_id = ?)",
                MEMBER);
        java.util.List<Long> photoIds =
                jdbc.queryForList(
                        "select photo_id from meal_photo_recognition where member_id = ?",
                        Long.class,
                        MEMBER);
        jdbc.update("delete from meal_photo_recognition where member_id = ?", MEMBER);
        if (!photoIds.isEmpty()) {
            jdbc.update(
                    "delete from meal_photo where id in ("
                            + String.join(",", photoIds.stream().map(id -> "?").toList())
                            + ")",
                    photoIds.toArray());
        }
        jdbc.update("delete from food where source_id like ?", FOOD_SOURCE + "%");
    }

    @Test
    void 잃어버린_성공_응답을_같은_키로_다시_보내도_덮어쓰지_않는다() throws Exception {
        long mealId = saveToday("떡볶이");
        String key = "lost-response-" + UUID.randomUUID();
        String firstBody = body("SNACK", "김밥");

        MvcResult first =
                mockMvc.perform(patchMeal(mealId, firstBody, version(mealId), key))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.items[0].foodName").value("김밥"))
                        .andReturn();
        long afterFirst = version(mealId);
        assertThat(afterFirst).isEqualTo(1L);
        String firstJson = first.getResponse().getContentAsString();

        MvcResult replay =
                mockMvc.perform(patchMeal(mealId, firstBody, 0L, key))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.items[0].foodName").value("김밥"))
                        .andExpect(jsonPath("$.data.version").value(1))
                        .andReturn();

        assertThat(replay.getResponse().getContentAsString()).isEqualTo(firstJson);
        assertThat(replay.getResponse().getContentAsString()).doesNotContain("photoUrl");
        assertThat(version(mealId)).isEqualTo(afterFirst);
        assertThat(foodNames(mealId)).containsExactly("김밥");
        verify(photoStorage, never()).readUrl(anyString());
    }

    @Test
    void 같은_키의_재시도는_그_사이_다른_수정을_덮어쓰지_않는다() throws Exception {
        long mealId = saveToday("떡볶이");
        String key = "stale-retry-" + UUID.randomUUID();
        String firstBody = body("SNACK", "김밥");

        mockMvc.perform(patchMeal(mealId, firstBody, version(mealId), key))
                .andExpect(status().isOk());
        long afterFirst = version(mealId);

        mockMvc.perform(patchMeal(mealId, body("DINNER", "라면"), afterFirst, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].foodName").value("라면"));
        long afterSecond = version(mealId);
        assertThat(foodNames(mealId)).containsExactly("라면");

        mockMvc.perform(patchMeal(mealId, firstBody, 0L, key))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].foodName").value("김밥"))
                .andExpect(jsonPath("$.data.version").value((int) afterFirst));

        assertThat(version(mealId)).isEqualTo(afterSecond);
        assertThat(foodNames(mealId)).containsExactly("라면");
        assertThat(isDeleted(mealId)).isFalse();
    }

    @Test
    void 같은_키로_다른_본문을_보내면_거절하고_바꾸지_않는다() throws Exception {
        long mealId = saveToday("떡볶이");
        String key = "conflict-" + UUID.randomUUID();
        mockMvc.perform(patchMeal(mealId, body("SNACK", "김밥"), version(mealId), key))
                .andExpect(status().isOk());

        mockMvc.perform(patchMeal(mealId, body("SNACK", "라면"), 0L, key))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("IDEMPOTENCY_KEY_CONFLICT"));

        assertThat(foodNames(mealId)).containsExactly("김밥");
    }

    @Test
    void 지운_식사를_같은_키로_다시_지우면_그대로_둔다() throws Exception {
        long mealId = saveToday("떡볶이");
        String key = "delete-" + UUID.randomUUID();
        mockMvc.perform(deleteMeal(mealId, version(mealId), key)).andExpect(status().isOk());
        LocalDateTime deletedAt = deletedAt(mealId);

        mockMvc.perform(deleteMeal(mealId, 0L, key))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isEmpty());

        assertThat(isDeleted(mealId)).isTrue();
        assertThat(deletedAt(mealId)).isEqualTo(deletedAt);
    }

    @Test
    void 사진_식사의_성공_응답을_같은_키로_다시_보내면_사진이_그대로다() throws Exception {
        PhotoMeal meal = savePhotoMeal();
        String key = "photo-replay-" + UUID.randomUUID();

        MvcResult first =
                mockMvc.perform(
                                patchMeal(
                                        meal.mealId(),
                                        meal.patchBody(),
                                        version(meal.mealId()),
                                        key))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.items[0].foodName").value("김밥"))
                        .andExpect(
                                jsonPath("$.data.photo.recognitionId").value(meal.recognitionId()))
                        .andExpect(jsonPath("$.data.photo.photoUrl").isNotEmpty())
                        .andExpect(jsonPath("$.data.photo.regions.length()").value(2))
                        .andExpect(
                                jsonPath("$.data.photo.regions[1].candidates[0].foodName")
                                        .value("돼지고기김치찌개"))
                        .andReturn();
        String firstJson = first.getResponse().getContentAsString();

        MvcResult replay =
                mockMvc.perform(patchMeal(meal.mealId(), meal.patchBody(), 0L, key))
                        .andExpect(status().isOk())
                        .andExpect(
                                jsonPath("$.data.photo.recognitionId").value(meal.recognitionId()))
                        .andExpect(jsonPath("$.data.photo.photoUrl").isNotEmpty())
                        .andExpect(jsonPath("$.data.items[0].foodName").value("김밥"))
                        .andReturn();

        assertThat(replay.getResponse().getContentAsString()).isEqualTo(firstJson);
        assertThat(version(meal.mealId())).isEqualTo(1L);
    }

    @Test
    void 사진_주소가_만료된_뒤_같은_키로_다시_보내면_새로_서명한_주소를_준다() throws Exception {
        PhotoMeal meal = savePhotoMeal();
        String key = "photo-expired-" + UUID.randomUUID();
        String expiredUrl =
                "https://kkugi-storage.s3/meal-photos/a.jpg?X-Amz-Date=20261125T000000Z";
        String freshUrl = "https://kkugi-storage.s3/meal-photos/a.jpg?X-Amz-Date=20261125T030000Z";
        doReturn(expiredUrl).when(photoStorage).readUrl(anyString());

        mockMvc.perform(patchMeal(meal.mealId(), meal.patchBody(), version(meal.mealId()), key))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.photo.photoUrl").value(expiredUrl));
        String stored =
                jdbc.queryForObject(
                        "select response_body from meal_idempotency_key"
                                + " where member_id = ? and idempotency_key = ?",
                        String.class,
                        MEMBER,
                        key);
        assertThat(stored).doesNotContain("X-Amz-Date").doesNotContain("photoUrl");

        // 유효 시간이 지나 저장소가 다른 서명을 준다
        doReturn(freshUrl).when(photoStorage).readUrl(anyString());
        mockMvc.perform(patchMeal(meal.mealId(), meal.patchBody(), 0L, key))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.photo.recognitionId").value(meal.recognitionId()))
                .andExpect(jsonPath("$.data.photo.photoUrl").value(freshUrl))
                .andExpect(jsonPath("$.data.photo.regions.length()").value(2))
                .andExpect(jsonPath("$.data.items[0].foodName").value("김밥"))
                .andExpect(jsonPath("$.data.version").value(1));

        assertThat(version(meal.mealId())).isEqualTo(1L);
        assertThat(foodNames(meal.mealId())).containsExactly("김밥");
    }

    private record PhotoMeal(long mealId, long recognitionId, String patchBody) {}

    /** 쌀밥과 목록에 없는 찌개를 인식한 사진으로 오늘 식사를 저장하고, 찌개 자리를 김밥으로 고치는 본문을 함께 돌려준다. */
    private PhotoMeal savePhotoMeal() throws Exception {
        Food rice =
                foodRepository.save(
                        new Food(
                                FOOD_SOURCE + "쌀밥",
                                "쌀밥",
                                new NutritionPer100g(
                                        new BigDecimal("130"),
                                        new BigDecimal("28.1"),
                                        new BigDecimal("2.5"),
                                        new BigDecimal("0.3")),
                                210,
                                true));
        long recognitionId =
                recognitionRepository
                        .save(
                                PhotoFixtures.separateFoods(
                                        MEMBER,
                                        MealPhoto.of(PhotoFixtures.jpeg()),
                                        PhotoFixtures.model(),
                                        List.of(
                                                RecognitionCandidate.listed(
                                                        1, "01", new BigDecimal("0.8"), rice),
                                                PhotoFixtures.unlisted(2, "돼지고기김치찌개"))))
                        .getId();
        String today =
                LocalDateTime.now(SEOUL)
                        .toLocalDate()
                        .atStartOfDay()
                        .atZone(SEOUL)
                        .toOffsetDateTime()
                        .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
        String saveBody =
                ("{\"clientUuid\":\"%s\",\"clientRevision\":1,\"eatenAt\":\"%s\","
                                + "\"mealType\":\"LUNCH\",\"photoRecognitionId\":%d,"
                                + "\"items\":[{\"candidateRegionNo\":1,\"candidateRank\":1,"
                                + "\"foodId\":%d,\"grams\":210},"
                                + "{\"candidateRegionNo\":2,\"candidateRank\":1,"
                                + "\"foodName\":\"돼지고기김치찌개\"}]}")
                        .formatted(UUID.randomUUID(), today, recognitionId, rice.getId());
        mockMvc.perform(
                        authorized(
                                post("/api/v1/meals")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(saveBody)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.photo.recognitionId").value(recognitionId));
        long mealId =
                jdbc.queryForObject("select id from meal where member_id = ?", Long.class, MEMBER);
        String patchBody =
                ("{\"eatenAt\":\"%s\",\"mealType\":\"LUNCH\","
                                + "\"items\":[{\"candidateRegionNo\":2,\"candidateRank\":1,"
                                + "\"foodName\":\"김밥\"}]}")
                        .formatted(today);
        return new PhotoMeal(mealId, recognitionId, patchBody);
    }

    private long saveToday(String foodName) {
        LocalDateTime now = LocalDateTime.now(SEOUL);
        return mealRepository
                .save(
                        Meal.record(
                                UUID.randomUUID().toString(),
                                MEMBER,
                                1,
                                now.toLocalDate().atStartOfDay(),
                                MealType.LUNCH,
                                List.of(MealItem.unlisted(foodName)),
                                now))
                .getId();
    }

    private long version(long mealId) {
        return jdbc.queryForObject("select version from meal where id = ?", Long.class, mealId);
    }

    private boolean isDeleted(long mealId) {
        return jdbc.queryForObject(
                        "select count(*) from meal where id = ? and deleted_at is not null",
                        Integer.class,
                        mealId)
                == 1;
    }

    private LocalDateTime deletedAt(long mealId) {
        return jdbc.queryForObject(
                "select deleted_at from meal where id = ?", LocalDateTime.class, mealId);
    }

    private List<String> foodNames(long mealId) {
        return jdbc.queryForList(
                "select food_name from meal_item where meal_id = ? order by item_order",
                String.class,
                mealId);
    }

    private MockHttpServletRequestBuilder patchMeal(
            long mealId, String body, long expectedVersion, String idempotencyKey) {
        MockHttpServletRequestBuilder request =
                authorized(
                        patch("/api/v1/meals/" + mealId)
                                .header(HttpHeaders.IF_MATCH, Long.toString(expectedVersion))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body));
        if (idempotencyKey != null) {
            request.header("Idempotency-Key", idempotencyKey);
        }
        return request;
    }

    private MockHttpServletRequestBuilder deleteMeal(
            long mealId, long expectedVersion, String idempotencyKey) {
        MockHttpServletRequestBuilder request =
                authorized(
                        delete("/api/v1/meals/" + mealId)
                                .header(HttpHeaders.IF_MATCH, Long.toString(expectedVersion)));
        if (idempotencyKey != null) {
            request.header("Idempotency-Key", idempotencyKey);
        }
        return request;
    }

    private MockHttpServletRequestBuilder authorized(MockHttpServletRequestBuilder request) {
        String token =
                jwtTokenService.createAccessToken(
                        new AuthenticatedMember(MEMBER, MemberRole.USER),
                        UUID.randomUUID().toString());
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }

    private String body(String mealType, String... foodNames) {
        String eatenAt =
                LocalDateTime.now(SEOUL)
                        .toLocalDate()
                        .atStartOfDay()
                        .atZone(SEOUL)
                        .toOffsetDateTime()
                        .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
        String items =
                String.join(
                        ",",
                        Arrays.stream(foodNames)
                                .map(name -> "{\"foodName\":\"" + name + "\"}")
                                .toList());
        return "{\"eatenAt\":\""
                + eatenAt
                + "\",\"mealType\":\""
                + mealType
                + "\",\"items\":["
                + items
                + "]}";
    }
}
