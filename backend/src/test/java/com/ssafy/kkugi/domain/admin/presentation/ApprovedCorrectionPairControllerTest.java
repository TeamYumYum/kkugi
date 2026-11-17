package com.ssafy.kkugi.domain.admin.presentation;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.admin.model.CorrectionReview;
import com.ssafy.kkugi.domain.admin.model.CorrectionReviewRepository;
import com.ssafy.kkugi.domain.admin.model.RejectReason;
import com.ssafy.kkugi.domain.meal.model.Meal;
import com.ssafy.kkugi.domain.meal.model.MealItem;
import com.ssafy.kkugi.domain.meal.model.MealPhoto;
import com.ssafy.kkugi.domain.meal.model.MealPhotoRecognition;
import com.ssafy.kkugi.domain.meal.model.MealPhotoRecognitionRepository;
import com.ssafy.kkugi.domain.meal.model.MealPhotoReference;
import com.ssafy.kkugi.domain.meal.model.MealRepository;
import com.ssafy.kkugi.domain.meal.model.MealType;
import com.ssafy.kkugi.domain.meal.model.PhotoFixtures;
import com.ssafy.kkugi.domain.meal.model.RecognitionCandidate;
import com.ssafy.kkugi.domain.meal.model.RecognitionModel;
import com.ssafy.kkugi.domain.meal.model.RecognitionRegion;
import com.ssafy.kkugi.domain.meal.model.RegionBox;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

// S15P31E101-744 플랜 T1~T4. 승인한 쌍 전체(REQ-ADMIN-09). 승인분만, ID 오름차순, 영역 상자, 인가, 빈 목록.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ApprovedCorrectionPairControllerTest {

    private static final String PATH = "/api/v1/admin/correction-pairs/approved";
    private static final long ADMIN = 1L;
    private static final long USER = 2L;
    private static final long MEMBER = 9744L;
    private static final LocalDate DAY = LocalDate.of(2020, 6, 15);

    @Autowired private MockMvc mockMvc;
    @Autowired private MealRepository mealRepository;
    @Autowired private MealPhotoRecognitionRepository recognitionRepository;
    @Autowired private CorrectionReviewRepository reviewRepository;
    @Autowired private EntityManager entityManager;
    @Autowired private JwtTokenService jwtTokenService;
    @MockitoBean private MemberOnboardingStatus onboardingStatus;

    // 이 테스트의 계정은 DB에 없으므로 온보딩 완료로 둔다(인증 설계 4장)
    @BeforeEach
    void onboarded() {
        given(onboardingStatus.isOnboarded(anyLong())).willReturn(true);
    }

    // T1
    @Test
    void 승인한_쌍만_사진_인식_ID_순으로_돌려준다() throws Exception {
        // ID가 작은 쌍의 식사 시각이 더 이르다. 검수 목록의 최신순과 달리 ID 오름차순인지 본다
        long first = pair(DAY.atTime(8, 0), true);
        long rejected = pair(DAY.atTime(12, 0), false);
        pair(DAY.atTime(9, 0), false);
        long second = pair(DAY.atTime(18, 0), false);
        // 승인한 차례와 식사한 시각이 ID 차례와 달라도 ID 오름차순이다
        reviewRepository.saveAndFlush(CorrectionReview.approve(second, ADMIN));
        reviewRepository.saveAndFlush(
                CorrectionReview.reject(rejected, ADMIN, RejectReason.WRONG_VALUE));
        reviewRepository.saveAndFlush(CorrectionReview.approve(first, ADMIN));
        flush();

        mockMvc.perform(admin(get(PATH)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(
                        jsonPath("$.data.items[*].pair.photoRecognitionId")
                                .value(contains((int) first, (int) second)))
                .andExpect(jsonPath("$.data.items[0].pair.corrected").value(true))
                .andExpect(jsonPath("$.data.items[1].pair.corrected").value(false))
                .andExpect(jsonPath("$.data.items[0].pair.photoUrl").value(notNullValue()))
                .andExpect(jsonPath("$.data.items[0].pair.items[0].foodName").value("김치찌개"))
                .andExpect(jsonPath("$.data.items[0].pair.items[0].personalFood").value(false))
                .andExpect(jsonPath("$.data.items[0].pair.candidates[0].modelFoodCode").value("01"))
                .andExpect(
                        jsonPath("$.data.items[0].approvedAt")
                                .value(matchesPattern("\\d{4}-\\d{2}-\\d{2}T.*\\+09:00")));
    }

    // 리뷰 R2 F8. 회원이 지운 식사의 쌍도 승인했으면 넣는다
    @Test
    void 회원이_지운_식사의_승인_쌍도_넣는다() throws Exception {
        long deleted = pair(DAY.atTime(12, 0), false);
        Meal meal = mealRepository.findByPhotoRecognitionId(deleted).orElseThrow();
        meal.delete(meal.getEatenAt().plusSeconds(1));
        reviewRepository.saveAndFlush(CorrectionReview.approve(deleted, ADMIN));
        flush();

        mockMvc.perform(admin(get(PATH)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items", hasSize(1)))
                .andExpect(jsonPath("$.data.items[0].pair.photoRecognitionId").value((int) deleted))
                .andExpect(jsonPath("$.data.items[0].pair.deleted").value(true));
    }

    // T2
    @Test
    void 영역_상자를_돌려준다() throws Exception {
        MealPhotoRecognition boxed =
                recognitionRepository.save(
                        MealPhotoRecognition.recognized(
                                MEMBER,
                                MealPhoto.of(PhotoFixtures.jpeg()),
                                PhotoFixtures.model(),
                                List.of(
                                        new RecognitionRegion(
                                                1,
                                                box("0.1", "0.2", "0.3", "0.4"),
                                                List.of(PhotoFixtures.unlisted(1, "김밥"))),
                                        new RecognitionRegion(
                                                2,
                                                box("0.5", "0.5", "0.4", "0.4"),
                                                List.of(PhotoFixtures.unlisted(1, "어묵"))))));
        meal(
                boxed,
                DAY.atTime(12, 0),
                MealItem.unlisted("김밥").fromCandidate(1, 1),
                MealItem.unlisted("어묵").fromCandidate(2, 1));
        long whole = pair(DAY.atTime(13, 0), false);
        reviewRepository.saveAndFlush(CorrectionReview.approve(boxed.getId(), ADMIN));
        reviewRepository.saveAndFlush(CorrectionReview.approve(whole, ADMIN));
        flush();

        mockMvc.perform(admin(get(PATH)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items", hasSize(2)))
                .andExpect(jsonPath("$.data.items[0].regions", hasSize(2)))
                .andExpect(jsonPath("$.data.items[0].regions[0].regionNo").value(1))
                .andExpect(jsonPath("$.data.items[0].regions[0].box.x").value(0.1))
                .andExpect(jsonPath("$.data.items[0].regions[0].box.y").value(0.2))
                .andExpect(jsonPath("$.data.items[0].regions[0].box.width").value(0.3))
                .andExpect(jsonPath("$.data.items[0].regions[0].box.height").value(0.4))
                .andExpect(jsonPath("$.data.items[0].regions[1].regionNo").value(2))
                .andExpect(jsonPath("$.data.items[0].regions[1].box.x").value(0.5))
                .andExpect(jsonPath("$.data.items[1].regions", hasSize(1)))
                .andExpect(jsonPath("$.data.items[1].regions[0].regionNo").value(1))
                .andExpect(jsonPath("$.data.items[1].regions[0].box").value(nullValue()));
    }

    // T3
    @Test
    void 관리자가_아니면_403() throws Exception {
        mockMvc.perform(get(PATH))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
        mockMvc.perform(as(get(PATH), USER, MemberRole.USER))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    // T4
    @Test
    void 승인한_쌍이_없으면_빈_목록() throws Exception {
        long rejected = pair(DAY.atTime(12, 0), false);
        pair(DAY.atTime(13, 0), true);
        reviewRepository.saveAndFlush(
                CorrectionReview.reject(rejected, ADMIN, RejectReason.NOT_FOOD));
        flush();

        mockMvc.perform(admin(get(PATH)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items", hasSize(0)));
    }

    // 후보는 "쌀밥" 하나다. 고친 쌍은 그 후보를 고르지 않고 후보에 없는 음식을 저장한다(Meal 모델 3장 도메인 서비스)
    private long pair(LocalDateTime eatenAt, boolean corrected) {
        MealPhotoRecognition recognition =
                recognitionRepository.save(
                        PhotoFixtures.separateFoods(
                                MEMBER,
                                MealPhoto.of(PhotoFixtures.jpeg()),
                                new RecognitionModel("nyamnyam-vision", "3", "Production"),
                                List.of(
                                        RecognitionCandidate.unlisted(
                                                1, "01", new BigDecimal("0.9"), "쌀밥"))));
        meal(
                recognition,
                eatenAt,
                corrected
                        ? MealItem.unlisted("김치찌개")
                        : MealItem.unlisted("쌀밥").fromCandidate(1, 1));
        return recognition.getId();
    }

    private void meal(MealPhotoRecognition recognition, LocalDateTime eatenAt, MealItem... items) {
        mealRepository.save(
                Meal.record(
                        UUID.randomUUID().toString(),
                        MEMBER,
                        1,
                        eatenAt,
                        MealType.LUNCH,
                        List.of(items),
                        MealPhotoReference.of(recognition),
                        eatenAt));
    }

    private static RegionBox box(String x, String y, String width, String height) {
        return RegionBox.of(
                new BigDecimal(x),
                new BigDecimal(y),
                new BigDecimal(width),
                new BigDecimal(height));
    }

    private void flush() {
        entityManager.flush();
        entityManager.clear();
    }

    private MockHttpServletRequestBuilder admin(MockHttpServletRequestBuilder request) {
        return as(request, ADMIN, MemberRole.ADMIN);
    }

    private MockHttpServletRequestBuilder as(
            MockHttpServletRequestBuilder request, long memberId, MemberRole role) {
        String token =
                jwtTokenService.createAccessToken(
                        new AuthenticatedMember(memberId, role), UUID.randomUUID().toString());
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }
}
