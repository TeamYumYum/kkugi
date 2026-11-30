package com.ssafy.kkugi.domain.meal.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ssafy.kkugi.domain.meal.application.MealClock;
import com.ssafy.kkugi.domain.meal.model.Food;
import com.ssafy.kkugi.domain.meal.model.FoodRepository;
import com.ssafy.kkugi.domain.meal.model.MealPhoto;
import com.ssafy.kkugi.domain.meal.model.MealPhotoRecognition;
import com.ssafy.kkugi.domain.meal.model.MealPhotoRecognitionRepository;
import com.ssafy.kkugi.domain.meal.model.NutritionPer100g;
import com.ssafy.kkugi.domain.meal.model.PhotoFixtures;
import com.ssafy.kkugi.domain.meal.model.RecognitionCandidate;
import com.ssafy.kkugi.domain.meal.model.RecognitionFailure;
import com.ssafy.kkugi.domain.meal.model.RecognitionRegion;
import com.ssafy.kkugi.domain.meal.model.RegionBox;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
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
import org.springframework.test.web.servlet.ResultActions;

/**
 * 플랜 S15P31E101-175 T6~T17, T20. 사진 인식 결과로 식사를 저장하고, 상세·목록·당일 수정에서 사진과 원본 인식이 남는지 확인한다. 저장이 실제로
 * 커밋되므로 테스트 메서드를 트랜잭션으로 감싸지 않고 앞뒤로 Meal 테이블과 이 테스트가 넣은 음식을 비운다. 지금은 따로 적지 않으면 2026-10-20 13:00(한국
 * 시간)이다.
 *
 * <p>후보 R은 [1: 쌀밥(음식 목록, 기준 중량 210g), 2: 돼지고기김치찌개(목록에 없음)]이다.
 */
@SpringBootTest
@AutoConfigureMockMvc
class MealPhotoSaveControllerTest {

    private static final long MEMBER = 1L;
    private static final long OTHER_MEMBER = 2L;
    private static final String U1 = "0b7e3c2a-5f1d-4c8e-9a6b-2d4f8e1c7a90";
    private static final String U2 = "7a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d";
    private static final String SOURCE_PREFIX = "T175-";
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    /** 테스트 설정의 로컬 사진 저장소가 주는 주소의 앞부분(src/test/resources/application.yml). */
    private static final String LOCAL_PHOTO_URL = "http://localhost/api/local-photos/meal-photos/";

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenService jwtTokenService;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private FoodRepository foodRepository;
    @Autowired private MealPhotoRecognitionRepository recognitionRepository;
    @MockitoBean private MealClock mealClock;
    @MockitoBean private MemberOnboardingStatus onboardingStatus;

    private Food rice;
    private Food stew;
    private Food brownRice;

    @BeforeEach
    void setUp() {
        given(onboardingStatus.isOnboarded(anyLong())).willReturn(true);
        given(mealClock.now()).willReturn(LocalDateTime.of(2026, 10, 20, 13, 0));
        rice = food("쌀밥", "130", "28.1", "2.5", "0.3", 210, true);
        stew = food("김치찌개", "60", "3.5", "4.2", "3.1", 300, true);
        brownRice = food("현미밥", "150", "32.4", "3.1", "1.1", 210, true);
    }

    @BeforeEach
    @AfterEach
    void cleanTables() {
        jdbcTemplate.update("delete from meal_item");
        jdbcTemplate.update("delete from meal");
        jdbcTemplate.update("delete from meal_photo_recognition_candidate");
        jdbcTemplate.update("delete from meal_photo_recognition");
        jdbcTemplate.update("delete from meal_photo");
        jdbcTemplate.update("delete from food where source_id like ?", SOURCE_PREFIX + "%");
    }

    // T6
    @Test
    void 인식_후보를_고르고_양만_바꾸면_수정_없음으로_저장한다() throws Exception {
        long recognitionId = recognized(MEMBER);
        String items =
                "[{\"candidateRegionNo\":1,\"candidateRank\":1,\"foodId\":%d,\"grams\":250},{\"candidateRegionNo\":2,\"candidateRank\":1,\"foodName\":\"돼지고기김치찌개\"}]"
                        .formatted(rice.getId());

        ResultActions result = save(MEMBER, body(U1, 1, recognitionId, items));

        long id = createdId(result);
        result.andExpect(header().string(HttpHeaders.LOCATION, "/api/v1/meals/" + id))
                .andExpect(jsonPath("$.data.items.length()").value(2))
                .andExpect(jsonPath("$.data.items[0].foodId").value(rice.getId()))
                .andExpect(jsonPath("$.data.items[0].foodName").value("쌀밥"))
                .andExpect(jsonPath("$.data.items[0].grams").value(250))
                .andExpect(jsonPath("$.data.items[0].listed").value(true))
                .andExpect(jsonPath("$.data.items[0].candidateRegionNo").value(1))
                .andExpect(jsonPath("$.data.items[0].nutrition.kcal").value(number("325")))
                .andExpect(
                        jsonPath("$.data.items[0].nutrition.carbohydrateG").value(number("70.3")))
                .andExpect(jsonPath("$.data.items[0].nutrition.proteinG").value(number("6.3")))
                .andExpect(jsonPath("$.data.items[0].nutrition.fatG").value(number("0.8")))
                .andExpect(jsonPath("$.data.items[1].foodId").value(nullValue()))
                .andExpect(jsonPath("$.data.items[1].listed").value(false))
                .andExpect(jsonPath("$.data.items[1].candidateRegionNo").value(2))
                .andExpect(jsonPath("$.data.totalNutrition.kcal").value(number("325")))
                .andExpect(jsonPath("$.data.photo.recognitionId").value(recognitionId))
                .andExpect(jsonPath("$.data.photo.status").value("RECOGNIZED"))
                .andExpect(jsonPath("$.data.photo.photoUrl").value(startsWith(LOCAL_PHOTO_URL)))
                .andExpect(jsonPath("$.data.photo.corrected").value(false))
                .andExpect(jsonPath("$.data.photo.regions.length()").value(2))
                .andExpect(jsonPath("$.data.photo.regions[0].candidates[0].rank").value(1))
                .andExpect(
                        jsonPath("$.data.photo.regions[0].candidates[0].foodId")
                                .value(rice.getId()))
                .andExpect(jsonPath("$.data.photo.regions[0].candidates[0].grams").value(210))
                .andExpect(
                        jsonPath("$.data.photo.regions[0].candidates[0].confidence").doesNotExist())
                .andExpect(
                        jsonPath("$.data.photo.regions[1].candidates[0].foodName")
                                .value("돼지고기김치찌개"));

        Map<String, Object> meal =
                jdbcTemplate.queryForMap(
                        "select photo_recognition_id, photo_candidate_count from meal where id = ?",
                        id);
        assertThat(((Number) meal.get("photo_recognition_id")).longValue())
                .isEqualTo(recognitionId);
        assertThat(((Number) meal.get("photo_candidate_count")).intValue()).isEqualTo(2);
        assertOriginalCandidates(recognitionId);
    }

    // T7
    @Test
    void 후보의_음식을_바꾸고_빼고_더하면_고친_식사다() throws Exception {
        long recognitionId = recognized(MEMBER);
        String items =
                "[{\"candidateRegionNo\":2,\"candidateRank\":1,\"foodId\":%d,\"grams\":300},{\"foodName\":\"김밥\"}]"
                        .formatted(stew.getId());

        ResultActions result = save(MEMBER, body(U1, 1, recognitionId, items));

        result.andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.photo.corrected").value(true))
                .andExpect(jsonPath("$.data.items[0].foodName").value("김치찌개"))
                .andExpect(jsonPath("$.data.items[0].candidateRegionNo").value(2))
                .andExpect(jsonPath("$.data.items[0].nutrition.kcal").value(number("180")))
                .andExpect(jsonPath("$.data.items[1].candidateRank").value(nullValue()))
                .andExpect(jsonPath("$.data.totalNutrition.kcal").value(number("180")))
                .andExpect(jsonPath("$.data.photo.regions[0].candidates[0].foodName").value("쌀밥"))
                .andExpect(
                        jsonPath("$.data.photo.regions[1].candidates[0].foodName")
                                .value("돼지고기김치찌개"))
                .andExpect(
                        jsonPath("$.data.photo.regions[1].candidates[0].foodId")
                                .value(nullValue()));
        assertOriginalCandidates(recognitionId);
    }

    // S15P31E101-661 T26. 영역 6개 x 후보 3개의 1순위를 그대로 저장하면 후보 수 18이고 고친 식사가 아니다
    @Test
    void savesItemsFromSixRegions() throws Exception {
        long recognitionId = detected(MEMBER, 6);
        String items =
                IntStream.rangeClosed(1, 6)
                        .mapToObj(
                                no ->
                                        "{\"candidateRegionNo\":%d,\"candidateRank\":1,\"foodName\":\"음식%d-1\"}"
                                                .formatted(no, no))
                        .collect(Collectors.joining(",", "[", "]"));

        ResultActions result = save(MEMBER, body(U1, 1, recognitionId, items));

        long id = createdId(result);
        result.andExpect(jsonPath("$.data.items.length()").value(6))
                .andExpect(jsonPath("$.data.photo.corrected").value(false))
                .andExpect(jsonPath("$.data.photo.regions.length()").value(6))
                .andExpect(jsonPath("$.data.photo.regions[5].box.x").value(number("0.8")));
        assertThat(
                        jdbcTemplate.queryForObject(
                                "select photo_candidate_count from meal where id = ?",
                                Integer.class,
                                id))
                .isEqualTo(18);
    }

    // S15P31E101-661 T27. 탐지한 영역 셋 가운데 둘만 저장하면 영역을 뺀 것이라 고친 식사다
    @Test
    void removingDetectedRegionMarksCorrected() throws Exception {
        long recognitionId = detected(MEMBER, 3);
        String items =
                "[{\"candidateRegionNo\":1,\"candidateRank\":1,\"foodName\":\"음식1-1\"},{\"candidateRegionNo\":3,\"candidateRank\":1,\"foodName\":\"음식3-1\"}]";

        save(MEMBER, body(U1, 1, recognitionId, items))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.items.length()").value(2))
                .andExpect(jsonPath("$.data.photo.corrected").value(true))
                .andExpect(jsonPath("$.data.photo.regions.length()").value(3));
    }

    // S15P31E101-660 T12·T13. 한 영역의 2순위를 고르면 고친 식사이고, 다시 1순위로 고치면 고치지 않은 식사다
    @Test
    void 한_영역에서_2순위를_고르면_고친_식사이고_1순위로_되돌리면_아니다() throws Exception {
        LocalDateTime now = LocalDateTime.now(SEOUL);
        given(mealClock.now()).willReturn(now);
        String today = LocalDate.now(SEOUL) + "T00:00:00+09:00";
        long recognitionId = alternatives(MEMBER);
        String rank2 = "[{\"candidateRegionNo\":1,\"candidateRank\":2,\"foodName\":\"돼지고기김치찌개\"}]";
        long id =
                createdId(
                        save(
                                        MEMBER,
                                        body(U1, 1, recognitionId, rank2)
                                                .replace("2026-10-20T12:30:00+09:00", today))
                                .andExpect(jsonPath("$.data.items[0].candidateRegionNo").value(1))
                                .andExpect(jsonPath("$.data.items[0].candidateRank").value(2))
                                .andExpect(jsonPath("$.data.photo.corrected").value(true))
                                .andExpect(jsonPath("$.data.photo.regions.length()").value(1))
                                .andExpect(
                                        jsonPath("$.data.photo.regions[0].candidates.length()")
                                                .value(2)));

        mockMvc.perform(
                        authorized(
                                        patch("/api/v1/meals/" + id)
                                                .header(HttpHeaders.IF_MATCH, "0"),
                                        MEMBER)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        ("{\"eatenAt\":\"%s\",\"mealType\":\"LUNCH\",\"items\":[{\"candidateRegionNo\":1,"
                                                        + "\"candidateRank\":1,\"foodId\":%d,\"grams\":300}]}")
                                                .formatted(today, rice.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].candidateRank").value(1))
                .andExpect(jsonPath("$.data.photo.corrected").value(false));
    }

    // S15P31E101-660 T9·T10·T11. 한 영역 두 항목, 없는 후보, 짝 없는 순번은 저장하지 않는다
    @ParameterizedTest
    @ValueSource(
            strings = {
                "[{\"candidateRegionNo\":1,\"candidateRank\":1,\"foodName\":\"김밥\"},{\"candidateRegionNo\":1,\"candidateRank\":2,\"foodName\":\"라면\"}]",
                "[{\"candidateRegionNo\":2,\"candidateRank\":1,\"foodName\":\"김밥\"}]",
                "[{\"candidateRegionNo\":1,\"candidateRank\":4,\"foodName\":\"김밥\"}]",
                "[{\"candidateRank\":1,\"foodName\":\"김밥\"}]",
                "[{\"candidateRegionNo\":1,\"foodName\":\"김밥\"}]"
            })
    void 영역_후보가_맞지_않으면_400이다(String items) throws Exception {
        long recognitionId = alternatives(MEMBER);

        assertError(save(MEMBER, body(U1, 1, recognitionId, items)), 400, "INVALID_INPUT");
        assertThat(mealCount()).isZero();
    }

    // T8
    @Test
    void 인식에_실패한_사진으로도_식사를_저장한다() throws Exception {
        long recognitionId = failed(MEMBER);
        String items = "[{\"foodId\":%d,\"grams\":210}]".formatted(rice.getId());

        save(MEMBER, body(U1, 1, recognitionId, items))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.items[0].nutrition.kcal").value(number("273")))
                .andExpect(jsonPath("$.data.photo.recognitionId").value(recognitionId))
                .andExpect(jsonPath("$.data.photo.status").value("FAILED"))
                .andExpect(jsonPath("$.data.photo.corrected").value(nullValue()))
                .andExpect(jsonPath("$.data.photo.regions.length()").value(0))
                .andExpect(jsonPath("$.data.photo.photoUrl").value(startsWith(LOCAL_PHOTO_URL)));
    }

    // T9
    @ParameterizedTest
    @ValueSource(strings = {"other", "missing"})
    void 자기_사진_인식이_아니면_400이다(String input) throws Exception {
        long recognitionId = input.equals("other") ? recognized(OTHER_MEMBER) : Long.MAX_VALUE;

        assertError(
                save(MEMBER, body(U1, 1, recognitionId, "[{\"foodName\":\"김밥\"}]")),
                400,
                "INVALID_INPUT");

        assertThat(mealCount()).isZero();
    }

    // T10
    @Test
    void 사진_인식_하나로는_식사를_하나만_만든다() throws Exception {
        long recognitionId = recognized(MEMBER);
        long otherRecognitionId = recognized(MEMBER);
        String items = "[{\"candidateRegionNo\":2,\"candidateRank\":1,\"foodName\":\"돼지고기김치찌개\"}]";
        long id = createdId(save(MEMBER, body(U1, 1, recognitionId, items)));

        assertError(
                save(MEMBER, body(U2, 1, recognitionId, items)),
                409,
                "MEAL_PHOTO_RECOGNITION_CONFLICT");
        save(MEMBER, body(U1, 1, recognitionId, items))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(id))
                .andExpect(jsonPath("$.data.photo.recognitionId").value(recognitionId));
        assertError(
                save(MEMBER, body(U1, 2, otherRecognitionId, "[{\"foodName\":\"라면\"}]")),
                409,
                "MEAL_PHOTO_RECOGNITION_CONFLICT");
        assertError(
                save(MEMBER, body(U1, 2, null, "[{\"foodName\":\"라면\"}]")),
                409,
                "MEAL_PHOTO_RECOGNITION_CONFLICT");

        assertThat(mealCount()).isEqualTo(1);
        assertThat(
                        jdbcTemplate.queryForObject(
                                "select client_revision from meal where id = ?", Integer.class, id))
                .isEqualTo(1);
    }

    // T11
    @Test
    void 지운_사진_식사의_사진_인식도_다시_쓰지_못한다() throws Exception {
        long recognitionId = recognized(MEMBER);
        String items = "[{\"candidateRegionNo\":2,\"candidateRank\":1,\"foodName\":\"돼지고기김치찌개\"}]";
        long id = createdId(save(MEMBER, body(U1, 1, recognitionId, items)));
        jdbcTemplate.update(
                "update meal set deleted_at = ? where id = ?",
                LocalDateTime.of(2026, 10, 20, 12, 50),
                id);

        assertError(
                save(MEMBER, body(U2, 1, recognitionId, items)),
                409,
                "MEAL_PHOTO_RECOGNITION_CONFLICT");
    }

    // T12
    @ParameterizedTest
    @ValueSource(
            strings = {
                "[{\"candidateRegionNo\":3,\"candidateRank\":1,\"foodName\":\"김밥\"}]",
                "[{\"candidateRegionNo\":1.5,\"candidateRank\":1,\"foodName\":\"김밥\"}]",
                "[{\"candidateRegionNo\":1,\"candidateRank\":1,\"foodName\":\"김밥\"},{\"candidateRegionNo\":1,\"candidateRank\":1,\"foodName\":\"라면\"}]",
                "NO_PHOTO",
                "[{\"foodId\":RICE}]",
                "[{\"foodId\":RICE,\"grams\":0}]",
                "[{\"foodId\":RICE,\"grams\":5001}]",
                "[{\"foodId\":999999,\"grams\":100}]",
                "[{\"foodId\":STOPPED,\"grams\":100}]",
                "[{\"grams\":100}]"
            })
    void 항목이_틀리면_아무것도_저장하지_않는다(String items) throws Exception {
        long recognitionId = recognized(MEMBER);
        Food stopped = food("단종음식", "100", "1", "1", "1", 100, false);
        String body =
                items.equals("NO_PHOTO")
                        ? body(
                                U1,
                                1,
                                null,
                                "[{\"candidateRegionNo\":1,\"candidateRank\":1,\"foodName\":\"김밥\"}]")
                        : body(
                                U1,
                                1,
                                recognitionId,
                                items.replace("RICE", rice.getId().toString())
                                        .replace("STOPPED", stopped.getId().toString()));

        assertError(save(MEMBER, body), 400, "INVALID_INPUT");

        assertThat(mealCount()).isZero();
    }

    @Test
    void 소수_사진_인식_ID를_정수로_잘라_연결하지_않는다() throws Exception {
        long recognitionId = recognized(MEMBER);
        String request =
                body(U1, 1, recognitionId, "[{\"foodName\":\"김밥\"}]")
                        .replace(
                                "\"photoRecognitionId\":" + recognitionId,
                                "\"photoRecognitionId\":" + recognitionId + ".5");

        assertError(save(MEMBER, request), 400, "INVALID_INPUT");
        assertThat(mealCount()).isZero();
    }

    // T13
    @Test
    void 같은_순번의_재시도는_후보_순번까지_같아야_한다() throws Exception {
        long recognitionId = recognized(MEMBER);
        String items = "[{\"candidateRegionNo\":2,\"candidateRank\":1,\"foodName\":\"돼지고기김치찌개\"}]";
        long id = createdId(save(MEMBER, body(U1, 1, recognitionId, items)));

        save(MEMBER, body(U1, 1, recognitionId, items))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(id));
        assertError(
                save(MEMBER, body(U1, 1, recognitionId, "[{\"foodName\":\"돼지고기김치찌개\"}]")),
                409,
                "MEAL_CLIENT_REVISION_CONFLICT");
    }

    // T14
    @Test
    void 높은_순번으로_고치면_수정_여부를_다시_계산하고_원본은_그대로다() throws Exception {
        long recognitionId = recognized(MEMBER);
        String original =
                "[{\"candidateRegionNo\":1,\"candidateRank\":1,\"foodId\":%d,\"grams\":210},{\"candidateRegionNo\":2,\"candidateRank\":1,\"foodName\":\"돼지고기김치찌개\"}]"
                        .formatted(rice.getId());
        long id = createdId(save(MEMBER, body(U1, 1, recognitionId, original)));
        String changed =
                "[{\"candidateRegionNo\":1,\"candidateRank\":1,\"foodId\":%d,\"grams\":210},{\"candidateRegionNo\":2,\"candidateRank\":1,\"foodName\":\"돼지고기김치찌개\"}]"
                        .formatted(brownRice.getId());

        save(MEMBER, body(U1, 2, recognitionId, changed))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(id))
                .andExpect(jsonPath("$.data.clientRevision").value(2))
                .andExpect(jsonPath("$.data.items[0].foodName").value("현미밥"))
                .andExpect(jsonPath("$.data.items[0].nutrition.kcal").value(number("315")))
                .andExpect(jsonPath("$.data.photo.corrected").value(true))
                .andExpect(jsonPath("$.data.photo.regions[0].candidates[0].foodName").value("쌀밥"));
        assertOriginalCandidates(recognitionId);
    }

    // T15
    @Test
    void 정의하지_않은_필드는_무시하고_영양은_서버가_계산한다() throws Exception {
        long recognitionId = recognized(MEMBER);
        String body =
                "{\"memberId\":2,"
                        + body(
                                        U1,
                                        1,
                                        recognitionId,
                                        "[{\"candidateRegionNo\":1,\"candidateRank\":1,\"foodId\":%d,\"grams\":210,\"nutrition\":{\"kcal\":9999},\"confidence\":1}]"
                                                .formatted(rice.getId()))
                                .substring(1);

        save(MEMBER, body)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.items[0].nutrition.kcal").value(number("273")))
                .andExpect(jsonPath("$.data.photo.corrected").value(true));
        assertThat(jdbcTemplate.queryForObject("select member_id from meal", Long.class))
                .isEqualTo(MEMBER);
    }

    // T16
    @Test
    void 식사_상세와_목록에_사진과_원본_인식이_나온다() throws Exception {
        long recognitionId = recognized(MEMBER);
        long photoMealId =
                createdId(
                        save(
                                MEMBER,
                                body(
                                        U1,
                                        1,
                                        recognitionId,
                                        "[{\"candidateRegionNo\":1,\"candidateRank\":1,\"foodId\":%d,\"grams\":250},{\"foodName\":\"김밥\"}]"
                                                .formatted(rice.getId()))));
        long plainMealId = createdId(save(MEMBER, body(U2, 1, null, "[{\"foodName\":\"라면\"}]")));

        mockMvc.perform(authorized(get("/api/v1/meals/" + photoMealId), MEMBER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].candidateRegionNo").value(1))
                .andExpect(jsonPath("$.data.items[1].candidateRank").value(nullValue()))
                .andExpect(jsonPath("$.data.photo.recognitionId").value(recognitionId))
                .andExpect(jsonPath("$.data.photo.corrected").value(true))
                .andExpect(jsonPath("$.data.photo.regions.length()").value(2))
                .andExpect(jsonPath("$.data.photo.regions[0].candidates[0].grams").value(210));
        mockMvc.perform(authorized(get("/api/v1/meals/" + plainMealId), MEMBER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.photo").value(nullValue()));
        mockMvc.perform(authorized(get("/api/v1/meals").param("date", "2026-10-20"), MEMBER))
                .andExpect(status().isOk())
                // 두 식사의 시각이 같아 식사 ID 순서다
                .andExpect(jsonPath("$.data.meals.length()").value(2))
                .andExpect(jsonPath("$.data.meals[0].id").value(photoMealId))
                .andExpect(jsonPath("$.data.meals[0].photo.corrected").value(true))
                .andExpect(
                        jsonPath("$.data.meals[0].photo.regions[0].candidates[0].foodName")
                                .value("쌀밥"))
                .andExpect(jsonPath("$.data.meals[0].items[0].candidateRegionNo").value(1))
                .andExpect(jsonPath("$.data.meals[1].id").value(plainMealId))
                .andExpect(jsonPath("$.data.meals[1].photo").value(nullValue()));
    }

    // S15P31E101-387 T9. 상세와 목록의 사진 주소는 저장소 주소이고, S3로 옮기기 전의 사진이면 없다
    @Test
    void detailPhotoUrlIsPresignedOrNullForLegacy() throws Exception {
        long recognitionId = recognized(MEMBER);
        String key =
                jdbcTemplate.queryForObject(
                        "select p.object_key from meal_photo p join meal_photo_recognition r"
                                + " on r.photo_id = p.id where r.id = ?",
                        String.class,
                        recognitionId);
        long legacyRecognitionId =
                recognitionRepository
                        .save(
                                MealPhotoRecognition.failed(
                                        MEMBER, PhotoFixtures.legacy(), RecognitionFailure.TIMEOUT))
                        .getId();
        long photoMealId =
                createdId(save(MEMBER, body(U1, 1, recognitionId, "[{\"foodName\":\"김밥\"}]")));
        long legacyMealId =
                createdId(
                        save(MEMBER, body(U2, 1, legacyRecognitionId, "[{\"foodName\":\"라면\"}]")));

        mockMvc.perform(authorized(get("/api/v1/meals/" + photoMealId), MEMBER))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.data.photo.photoUrl")
                                .value("http://localhost/api/local-photos/" + key));
        mockMvc.perform(authorized(get("/api/v1/meals/" + legacyMealId), MEMBER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.photo.recognitionId").value(legacyRecognitionId))
                .andExpect(jsonPath("$.data.photo.photoUrl").value(nullValue()));
        mockMvc.perform(authorized(get("/api/v1/meals").param("date", "2026-10-20"), MEMBER))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath(
                                        "$.data.meals[?(@.id == %d)].photo.photoUrl"
                                                .formatted(photoMealId))
                                .value("http://localhost/api/local-photos/" + key));
    }

    // T17. PATCH는 서버 시계(한국 시간)로 당일을 판단하므로 오늘 0시에 먹은 식사로 저장한다
    @Test
    void 당일_수정_뒤에도_사진과_원본_인식이_남는다() throws Exception {
        LocalDateTime now = LocalDateTime.now(SEOUL);
        given(mealClock.now()).willReturn(now);
        String today = LocalDate.now(SEOUL) + "T00:00:00+09:00";
        long recognitionId = recognized(MEMBER);
        long id =
                createdId(
                        save(
                                MEMBER,
                                body(
                                                U1,
                                                1,
                                                recognitionId,
                                                "[{\"candidateRegionNo\":2,\"candidateRank\":1,\"foodName\":\"돼지고기김치찌개\"}]")
                                        .replace("2026-10-20T12:30:00+09:00", today)));

        mockMvc.perform(
                        authorized(
                                        patch("/api/v1/meals/" + id)
                                                .header(HttpHeaders.IF_MATCH, "0"),
                                        MEMBER)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"eatenAt\":\"%s\",\"mealType\":\"LUNCH\",\"items\":[{\"candidateRegionNo\":2,\"candidateRank\":1,\"foodName\":\"김밥\"}]}"
                                                .formatted(today)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].candidateRegionNo").value(2))
                .andExpect(jsonPath("$.data.photo.recognitionId").value(recognitionId))
                .andExpect(jsonPath("$.data.photo.corrected").value(true))
                .andExpect(
                        jsonPath("$.data.photo.regions[1].candidates[0].foodName")
                                .value("돼지고기김치찌개"));

        mockMvc.perform(authorized(get("/api/v1/meals/" + id), MEMBER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].foodName").value("김밥"))
                .andExpect(jsonPath("$.data.items[0].candidateRegionNo").value(2))
                .andExpect(jsonPath("$.data.photo.recognitionId").value(recognitionId))
                .andExpect(jsonPath("$.data.photo.corrected").value(true))
                .andExpect(
                        jsonPath("$.data.photo.regions[1].candidates[0].foodName")
                                .value("돼지고기김치찌개"));
        assertOriginalCandidates(recognitionId);
    }

    // T20
    @Test
    void API_문서에_사진_식사_계약이_나온다() throws Exception {
        String json =
                mockMvc.perform(get("/v3/api-docs"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        JsonNode schemas = new ObjectMapper().readTree(json).path("components").path("schemas");

        JsonNode request = schemas.path("MealSaveRequest").path("properties");
        assertThat(request.path("photoRecognitionId").path("type").toString()).contains("null");
        assertThat(texts(schemas.path("MealSaveRequest").path("required")))
                .doesNotContain("photoRecognitionId");
        JsonNode item = schemas.path("MealItemRequest").path("properties");
        for (String field :
                List.of("candidateRegionNo", "candidateRank", "foodId", "grams", "foodName")) {
            assertThat(item.path(field).path("type").toString()).as(field).contains("null");
        }

        for (String schema : List.of("MealResponse", "MealDetailResponse")) {
            assertThat(schemas.path(schema).path("properties").path("photo").path("$ref").asText())
                    .isEqualTo("#/components/schemas/MealPhotoResponse");
            assertThat(texts(schemas.path(schema).path("required"))).doesNotContain("photo");
        }
        for (String schema : List.of("MealItemResponse", "MealDetailItemResponse")) {
            for (String field : List.of("candidateRegionNo", "candidateRank")) {
                JsonNode property = schemas.path(schema).path("properties").path(field);
                assertThat(property.path("type").toString()).as(schema).contains("null");
                assertThat(texts(schemas.path(schema).path("required"))).contains(field);
            }
        }
        JsonNode photo = schemas.path("MealPhotoResponse");
        assertThat(texts(photo.path("required")))
                .containsExactlyInAnyOrder(
                        "recognitionId", "status", "photoUrl", "corrected", "regions");
        assertThat(photo.path("properties").path("corrected").path("type").toString())
                .contains("null");
        assertThat(photo.path("properties").path("regions").path("items").path("$ref").asText())
                .isEqualTo("#/components/schemas/RecognitionRegionResponse");
    }

    private ResultActions save(long memberId, String body) throws Exception {
        return mockMvc.perform(
                authorized(post("/api/v1/meals"), memberId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body));
    }

    private <T extends org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder>
            T authorized(T request, long memberId) {
        request.header(
                HttpHeaders.AUTHORIZATION,
                "Bearer "
                        + jwtTokenService.createAccessToken(
                                new AuthenticatedMember(memberId, MemberRole.USER),
                                UUID.randomUUID().toString()));
        return request;
    }

    private static long createdId(ResultActions result) throws Exception {
        String content =
                result.andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        return new ObjectMapper().readTree(content).path("data").path("id").asLong();
    }

    private static String body(String uuid, int revision, Long recognitionId, String items) {
        return "{\"clientUuid\":\"%s\",\"clientRevision\":%d,\"eatenAt\":\"2026-10-20T12:30:00+09:00\",\"mealType\":\"LUNCH\",\"photoRecognitionId\":%s,\"items\":%s}"
                .formatted(uuid, revision, recognitionId, items);
    }

    private static void assertError(ResultActions result, int status, String code)
            throws Exception {
        result.andExpect(status().is(status))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(code));
    }

    /** 원본 인식 후보는 식사를 저장하고 고쳐도 처음 값 그대로다. */
    private void assertOriginalCandidates(long recognitionId) {
        List<Map<String, Object>> rows =
                jdbcTemplate.queryForList(
                        "select region_no, candidate_rank, food_id, food_name, grams from meal_photo_recognition_candidate"
                                + " where recognition_id = ? order by region_no, candidate_rank",
                        recognitionId);
        assertThat(rows).hasSize(2);
        assertThat(((Number) rows.get(0).get("food_id")).longValue()).isEqualTo(rice.getId());
        assertThat(rows.get(0).get("food_name")).isEqualTo("쌀밥");
        assertThat(((Number) rows.get(0).get("grams")).intValue()).isEqualTo(210);
        assertThat(rows.get(1).get("food_id")).isNull();
        assertThat(rows.get(1).get("food_name")).isEqualTo("돼지고기김치찌개");
        assertThat(((Number) rows.get(1).get("grams")).intValue()).isZero();
    }

    private int mealCount() {
        return jdbcTemplate.queryForObject("select count(*) from meal", Integer.class);
    }

    private long recognized(long memberId) {
        return recognitionRepository
                .save(
                        PhotoFixtures.separateFoods(
                                memberId,
                                MealPhoto.of(PhotoFixtures.jpeg()),
                                PhotoFixtures.model(),
                                List.of(
                                        RecognitionCandidate.listed(
                                                1, "01", new BigDecimal("0.8"), rice),
                                        PhotoFixtures.unlisted(2, "돼지고기김치찌개"))))
                .getId();
    }

    /** 사진 전체 영역 하나에 대안 후보 [1: 쌀밥, 2: 돼지고기김치찌개]. */
    private long alternatives(long memberId) {
        return recognitionRepository
                .save(
                        MealPhotoRecognition.recognized(
                                memberId,
                                MealPhoto.of(PhotoFixtures.jpeg()),
                                PhotoFixtures.model(),
                                List.of(
                                        RecognitionRegion.wholePhoto(
                                                List.of(
                                                        RecognitionCandidate.listed(
                                                                1,
                                                                "01",
                                                                new BigDecimal("0.8"),
                                                                rice),
                                                        PhotoFixtures.unlisted(2, "돼지고기김치찌개"))))))
                .getId();
    }

    /** 상자가 있는 영역 {@code count}개. 영역 n의 후보는 [음식n-1, 음식n-2, 음식n-3]이고 모두 목록에 없다. */
    private long detected(long memberId, int count) {
        List<RecognitionRegion> regions = new ArrayList<>();
        for (int no = 1; no <= count; no++) {
            int index = no - 1;
            RegionBox box =
                    RegionBox.of(
                            new BigDecimal("0.05")
                                    .add(
                                            new BigDecimal("0.15")
                                                    .multiply(BigDecimal.valueOf(index))),
                            new BigDecimal("0.1"),
                            new BigDecimal("0.1"),
                            new BigDecimal("0.3"));
            List<RecognitionCandidate> candidates = new ArrayList<>();
            for (int rank = 1; rank <= 3; rank++) {
                candidates.add(
                        RecognitionCandidate.unlisted(
                                rank,
                                "0" + rank,
                                new BigDecimal("0.9")
                                        .subtract(
                                                new BigDecimal("0.1")
                                                        .multiply(BigDecimal.valueOf(rank))),
                                "음식" + no + "-" + rank));
            }
            regions.add(new RecognitionRegion(no, box, candidates));
        }
        return recognitionRepository
                .save(
                        MealPhotoRecognition.recognized(
                                memberId,
                                MealPhoto.of(PhotoFixtures.jpeg()),
                                PhotoFixtures.model(),
                                regions))
                .getId();
    }

    private long failed(long memberId) {
        return recognitionRepository
                .save(
                        MealPhotoRecognition.failed(
                                memberId,
                                MealPhoto.of(PhotoFixtures.jpeg()),
                                RecognitionFailure.TIMEOUT))
                .getId();
    }

    private Food food(
            String name,
            String kcal,
            String carbohydrate,
            String protein,
            String fat,
            int servingGrams,
            boolean active) {
        return foodRepository.save(
                new Food(
                        SOURCE_PREFIX + name,
                        name,
                        new NutritionPer100g(
                                new BigDecimal(kcal),
                                new BigDecimal(carbohydrate),
                                new BigDecimal(protein),
                                new BigDecimal(fat)),
                        servingGrams,
                        active));
    }

    private static List<String> texts(JsonNode array) {
        List<String> texts = new ArrayList<>();
        array.forEach(node -> texts.add(node.asText()));
        return texts;
    }

    /** 영양 값의 소수 자릿수는 계약이 아니므로 숫자 값으로만 비교한다. */
    private static Matcher<Object> number(String expected) {
        return new CustomMatcher<>("숫자 " + expected) {
            @Override
            public boolean matches(Object item) {
                return item instanceof Number n
                        && new BigDecimal(n.toString()).compareTo(new BigDecimal(expected)) == 0;
            }
        };
    }
}
