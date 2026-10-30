package com.ssafy.kkugi.domain.admin.presentation;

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
import com.ssafy.kkugi.domain.meal.model.MealPhotoRecognition;
import com.ssafy.kkugi.domain.meal.model.MealPhotoRecognitionRepository;
import com.ssafy.kkugi.domain.meal.model.MealPhotoReference;
import com.ssafy.kkugi.domain.meal.model.MealRepository;
import com.ssafy.kkugi.domain.meal.model.MealType;
import com.ssafy.kkugi.domain.meal.model.PhotoFixtures;
import com.ssafy.kkugi.domain.meal.model.PhotoFormat;
import com.ssafy.kkugi.domain.meal.model.RecognitionCandidate;
import com.ssafy.kkugi.domain.meal.model.RecognitionModel;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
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

// S15P31E101-319 플랜 T1~T5. 검수 현황의 건수·수정률(REQ-ADMIN-08), 모델 버전 조건, 빈 기간, 인가와 조건 오류.
// 서버 시계는 실제 시각이므로 식사는 2020년 6월에 두고, 조회는 그 달로 좁혀 다른 테스트의 행과 섞이지 않게 한다.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CorrectionPairStatsControllerTest {

    private static final String PATH = "/api/v1/admin/correction-pairs/stats";
    private static final long ADMIN = 1L;
    private static final long USER = 2L;
    private static final long MEMBER = 9402L;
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
    void 건수와_수정률을_돌려준다() throws Exception {
        long approved = pair(DAY.atTime(8, 0), "3", true);
        long rejected = pair(DAY.atTime(12, 0), "3", false);
        pair(DAY.atTime(18, 0), "3", false);
        pair(DAY.atTime(20, 0), "3", false);
        reviewRepository.saveAndFlush(CorrectionReview.approve(approved, ADMIN));
        reviewRepository.saveAndFlush(
                CorrectionReview.reject(rejected, ADMIN, RejectReason.WRONG_VALUE));
        flush();

        mockMvc.perform(admin(june()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.pairCount").value(4))
                .andExpect(jsonPath("$.data.pendingCount").value(2))
                .andExpect(jsonPath("$.data.approvedCount").value(1))
                .andExpect(jsonPath("$.data.rejectedCount").value(1))
                .andExpect(jsonPath("$.data.correctedCount").value(1))
                .andExpect(jsonPath("$.data.correctionRate").value(0.25));
    }

    // T2
    @Test
    void 모델_버전으로_나눠_센다() throws Exception {
        long approved = pair(DAY.atTime(8, 0), "3", true);
        pair(DAY.atTime(9, 0), "3", false);
        long otherVersion = pair(DAY.atTime(10, 0), "4", true);
        reviewRepository.saveAndFlush(CorrectionReview.approve(approved, ADMIN));
        reviewRepository.saveAndFlush(
                CorrectionReview.reject(otherVersion, ADMIN, RejectReason.NOT_FOOD));
        flush();

        // 다른 버전 쌍의 검수 결과는 세지 않는다
        mockMvc.perform(admin(june().param("modelVersion", "3")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pairCount").value(2))
                .andExpect(jsonPath("$.data.pendingCount").value(1))
                .andExpect(jsonPath("$.data.approvedCount").value(1))
                .andExpect(jsonPath("$.data.rejectedCount").value(0))
                .andExpect(jsonPath("$.data.correctedCount").value(1))
                .andExpect(jsonPath("$.data.correctionRate").value(0.5));
        mockMvc.perform(admin(june().param("modelVersion", "4")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pairCount").value(1))
                .andExpect(jsonPath("$.data.correctionRate").value(1.0));
        mockMvc.perform(admin(june()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pairCount").value(3))
                .andExpect(jsonPath("$.data.correctedCount").value(2))
                .andExpect(jsonPath("$.data.correctionRate").value(0.6667));
    }

    // T3
    @Test
    void 기간_밖과_오늘_식사는_세지_않는다() throws Exception {
        pair(DAY.atTime(12, 0), "3", false);
        long before = pair(DAY.withDayOfMonth(1).minusDays(1).atTime(12, 0), "3", true);
        pair(DAY.withDayOfMonth(30).plusDays(1).atTime(12, 0), "3", true);
        reviewRepository.saveAndFlush(CorrectionReview.approve(before, ADMIN));
        // 오늘 식사는 아직 검수 대상이 아니다(Q-ADMIN-15). 고유한 모델 버전으로 다른 행과 구분한다
        pair(LocalDate.now(ZoneId.of("Asia/Seoul")).atTime(0, 0), "today-only", true);
        flush();

        mockMvc.perform(admin(june()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pairCount").value(1))
                .andExpect(jsonPath("$.data.pendingCount").value(1))
                .andExpect(jsonPath("$.data.approvedCount").value(0))
                .andExpect(jsonPath("$.data.correctedCount").value(0))
                .andExpect(jsonPath("$.data.correctionRate").value(0.0));
        mockMvc.perform(admin(get(PATH).param("modelVersion", "today-only")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pairCount").value(0));
    }

    // T4
    @Test
    void 빈_기간은_0건이고_수정률은_null이다() throws Exception {
        pair(DAY.atTime(12, 0), "3", true);
        flush();

        mockMvc.perform(admin(get(PATH).param("from", "2020-07-01").param("to", "2020-07-31")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pairCount").value(0))
                .andExpect(jsonPath("$.data.pendingCount").value(0))
                .andExpect(jsonPath("$.data.approvedCount").value(0))
                .andExpect(jsonPath("$.data.rejectedCount").value(0))
                .andExpect(jsonPath("$.data.correctedCount").value(0))
                .andExpect(jsonPath("$.data.correctionRate").value(nullValue()));
    }

    // T5
    @Test
    void ADMIN만_부르고_잘못된_조건은_400이다() throws Exception {
        mockMvc.perform(get(PATH))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
        mockMvc.perform(as(get(PATH), USER, MemberRole.USER))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

        List<MockHttpServletRequestBuilder> invalid =
                List.of(
                        get(PATH).param("from", "2020-06-20").param("to", "2020-06-10"),
                        get(PATH).param("from", "2020/06/01"),
                        get(PATH).param("to", "0999-12-31"));
        for (MockHttpServletRequestBuilder request : invalid) {
            mockMvc.perform(admin(request))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        }
    }

    // 후보는 "쌀밥" 하나다. 고친 쌍은 그 후보를 고르지 않고 후보에 없는 음식을 저장한다(Meal 모델 3장 도메인 서비스)
    private long pair(LocalDateTime eatenAt, String modelVersion, boolean corrected) {
        MealPhotoRecognition recognition =
                recognitionRepository.save(
                        MealPhotoRecognition.recognized(
                                MEMBER,
                                PhotoFixtures.storedAsIs(PhotoFixtures.jpeg(), PhotoFormat.JPEG),
                                new RecognitionModel("nyamnyam-vision", modelVersion, "Production"),
                                List.of(
                                        RecognitionCandidate.unlisted(
                                                1, "01", new BigDecimal("0.9"), "쌀밥"))));
        MealItem item =
                corrected ? MealItem.unlisted("김치찌개") : MealItem.unlisted("쌀밥").fromCandidate(1);
        mealRepository.save(
                Meal.record(
                        UUID.randomUUID().toString(),
                        MEMBER,
                        1,
                        eatenAt,
                        MealType.LUNCH,
                        List.of(item),
                        MealPhotoReference.of(recognition),
                        eatenAt));
        return recognition.getId();
    }

    private void flush() {
        entityManager.flush();
        entityManager.clear();
    }

    private static MockHttpServletRequestBuilder june() {
        return get(PATH).param("from", "2020-06-01").param("to", "2020-06-30");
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
