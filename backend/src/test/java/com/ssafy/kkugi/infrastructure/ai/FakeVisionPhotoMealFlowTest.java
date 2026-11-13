package com.ssafy.kkugi.infrastructure.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.meal.application.FoodPhotoRecognizer;
import com.ssafy.kkugi.domain.meal.application.MealClock;
import com.ssafy.kkugi.domain.meal.model.Food;
import com.ssafy.kkugi.domain.meal.model.FoodRepository;
import com.ssafy.kkugi.domain.meal.model.NutritionPer100g;
import com.ssafy.kkugi.domain.meal.model.PhotoFixtures;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

// 플랜 T7. local 프로필의 가짜 인식기로 사진을 인식하고, 그 인식 ID로 사진 식사를 저장한다(S15P31E101-378).
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
@Transactional
class FakeVisionPhotoMealFlowTest {

    private static final long MEMBER = 1L;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired private MockMvc mockMvc;
    @Autowired private FoodRepository foodRepository;
    @Autowired private JwtTokenService jwtTokenService;
    @Autowired private FoodPhotoRecognizer recognizer;
    @MockitoBean private MemberOnboardingStatus onboardingStatus;
    @MockitoBean private MealClock mealClock;

    @BeforeEach
    void setUp() {
        given(onboardingStatus.isOnboarded(anyLong())).willReturn(true);
        given(mealClock.now()).willReturn(LocalDateTime.of(2026, 10, 20, 13, 0));
    }

    // T7
    @Test
    void localProfileRecognizesThenSavesPhotoMeal() throws Exception {
        assertThat(recognizer).isInstanceOf(FakeFoodPhotoRecognizer.class);
        Food stew = food("김치찌개");
        Food bibimbap = food("비빔밥");
        Food soybeanStew = food("된장찌개");

        String recognition =
                mockMvc.perform(
                                authorized(
                                        multipart("/api/v1/food-recognitions")
                                                .file(
                                                        new MockMultipartFile(
                                                                "image",
                                                                "meal.jpg",
                                                                "image/jpeg",
                                                                PhotoFixtures.jpeg()))))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.data.status").value("RECOGNIZED"))
                        .andExpect(jsonPath("$.data.regions[0].candidates.length()").value(3))
                        .andExpect(
                                jsonPath("$.data.regions[0].candidates[0].foodName").value("김치찌개"))
                        .andExpect(
                                jsonPath("$.data.regions[0].candidates[0].foodId")
                                        .value(stew.getId()))
                        .andExpect(
                                jsonPath("$.data.regions[0].candidates[1].foodId")
                                        .value(bibimbap.getId()))
                        .andExpect(
                                jsonPath("$.data.regions[0].candidates[2].foodId")
                                        .value(soybeanStew.getId()))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        long recognitionId = JSON.readTree(recognition).path("data").path("recognitionId").asLong();
        assertThat(recognitionId).isPositive();

        String body =
                "{\"clientUuid\":\"%s\",\"clientRevision\":1,\"eatenAt\":\"2026-10-20T12:30:00+09:00\",\"mealType\":\"LUNCH\",\"photoRecognitionId\":%d,\"items\":[{\"candidateRegionNo\":1,\"candidateRank\":1,\"foodId\":%d,\"grams\":300}]}"
                        .formatted(UUID.randomUUID(), recognitionId, stew.getId());
        mockMvc.perform(
                        authorized(post("/api/v1/meals"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.photo.recognitionId").value(recognitionId))
                .andExpect(jsonPath("$.data.items[0].candidateRank").value(1));
    }

    private Food food(String name) {
        return foodRepository.save(
                new Food(
                        "T378-" + name,
                        name,
                        new NutritionPer100g(
                                new BigDecimal("100"),
                                new BigDecimal("10"),
                                new BigDecimal("5"),
                                new BigDecimal("3")),
                        300,
                        true));
    }

    private <B extends AbstractMockHttpServletRequestBuilder<B>> B authorized(B request) {
        String token =
                jwtTokenService.createAccessToken(
                        new AuthenticatedMember(MEMBER, MemberRole.USER),
                        UUID.randomUUID().toString());
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }
}
