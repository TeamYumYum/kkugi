package com.ssafy.kkugi.domain.admin.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.admin.model.CorrectionReview;
import com.ssafy.kkugi.domain.admin.model.CorrectionReviewRepository;
import com.ssafy.kkugi.domain.admin.model.RejectReason;
import com.ssafy.kkugi.domain.admin.model.ReviewDecision;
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
import com.ssafy.kkugi.domain.meal.model.RecognitionFailure;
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
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.LongStream;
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

// 플랜 S15P31E101-316 T1~T5. 관리자 일괄 승인의 응답(API 규약 4장), 오류(5장), 인가(6장).
// 서버 시계는 실제 시각이므로 식사는 2021년 1월에 둔다.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CorrectionBulkApproveControllerTest {

    private static final String PATH = "/api/v1/admin/correction-pairs/bulk-approve";
    private static final long ADMIN = 9L;
    private static final long OTHER_ADMIN = 10L;
    private static final long USER = 2L;
    private static final long MEMBER = 9404L;
    private static final LocalDateTime EATEN_AT = LocalDate.of(2021, 1, 15).atTime(12, 0);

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
    void 여러_쌍을_한_번에_승인한다() throws Exception {
        List<Long> ids = List.of(pair(), pair(), pair());
        flush();

        mockMvc.perform(as(bulkApprove(ids), ADMIN, MemberRole.ADMIN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.approvedCount").value(3))
                .andExpect(jsonPath("$.data.skippedCount").value(0));
        flush();

        for (long id : ids) {
            CorrectionReview saved = reviewRepository.findByPhotoRecognitionId(id).orElseThrow();
            assertThat(saved.getReviewerId()).isEqualTo(ADMIN);
            assertThat(saved.getDecision()).isEqualTo(ReviewDecision.APPROVED);
            assertThat(saved.getRejectReason()).isNull();
        }
    }

    // T2. 오늘 식사 대신 내일 식사를 쓴다. 자정 직전에 돌려도 대상이 아니다
    @Test
    void 이미_검수했거나_대상이_아닌_쌍은_건너뛴다() throws Exception {
        long pending = pair();
        long rejected = pair();
        reviewRepository.saveAndFlush(
                CorrectionReview.reject(rejected, OTHER_ADMIN, RejectReason.OTHER));
        long notYet = pair(LocalDate.now(ZoneId.of("Asia/Seoul")).plusDays(1).atTime(12, 0));
        MealPhotoRecognition failed =
                recognitionRepository.save(
                        MealPhotoRecognition.failed(
                                MEMBER,
                                MealPhoto.of(PhotoFixtures.jpeg()),
                                RecognitionFailure.TIMEOUT));
        meal(failed, EATEN_AT, MealItem.unlisted("검색한 음식"));
        flush();

        mockMvc.perform(
                        as(
                                bulkApprove(
                                        List.of(
                                                pending,
                                                rejected,
                                                notYet,
                                                failed.getId(),
                                                Long.MAX_VALUE,
                                                0L,
                                                pending)),
                                ADMIN,
                                MemberRole.ADMIN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.approvedCount").value(1))
                .andExpect(jsonPath("$.data.skippedCount").value(6));
        flush();

        assertThat(reviewRepository.findByPhotoRecognitionId(pending).orElseThrow().getDecision())
                .isEqualTo(ReviewDecision.APPROVED);
        CorrectionReview kept = reviewRepository.findByPhotoRecognitionId(rejected).orElseThrow();
        assertThat(kept.getReviewerId()).isEqualTo(OTHER_ADMIN);
        assertThat(kept.getDecision()).isEqualTo(ReviewDecision.REJECTED);
        assertThat(reviewRepository.findByPhotoRecognitionId(notYet)).isEmpty();
        assertThat(reviewRepository.findByPhotoRecognitionId(failed.getId())).isEmpty();
    }

    // T3
    @Test
    void 오십_건은_받고_오십일_건은_400이다() throws Exception {
        List<Long> fifty =
                LongStream.rangeClosed(1, 50).map(i -> Long.MAX_VALUE - i).boxed().toList();
        mockMvc.perform(as(bulkApprove(fifty), ADMIN, MemberRole.ADMIN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.approvedCount").value(0))
                .andExpect(jsonPath("$.data.skippedCount").value(50));

        long pending = pair();
        flush();
        List<Long> fiftyOne = new ArrayList<>(fifty);
        fiftyOne.add(pending);

        mockMvc.perform(as(bulkApprove(fiftyOne), ADMIN, MemberRole.ADMIN))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        flush();
        assertThat(reviewRepository.findByPhotoRecognitionId(pending)).isEmpty();
    }

    // T4
    @Test
    void 빈_목록과_null_원소는_400이다() throws Exception {
        for (String body :
                List.of(
                        "{\"photoRecognitionIds\":[]}",
                        "{\"photoRecognitionIds\":[1,null]}",
                        "{}")) {
            mockMvc.perform(as(bulkApprove(body), ADMIN, MemberRole.ADMIN))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        }
    }

    // T5
    @Test
    void USER는_403이고_저장하지_않는다() throws Exception {
        long id = pair();
        flush();

        mockMvc.perform(as(bulkApprove(List.of(id)), USER, MemberRole.USER))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
        assertThat(reviewRepository.findByPhotoRecognitionId(id)).isEmpty();
    }

    private long pair() {
        return pair(EATEN_AT);
    }

    private long pair(LocalDateTime eatenAt) {
        MealPhotoRecognition recognition =
                recognitionRepository.save(
                        MealPhotoRecognition.recognized(
                                MEMBER,
                                MealPhoto.of(PhotoFixtures.jpeg()),
                                new RecognitionModel("nyamnyam-vision", "3", "Production"),
                                List.of(
                                        RecognitionCandidate.unlisted(
                                                1, "01", new BigDecimal("0.9"), "쌀밥"))));
        meal(recognition, eatenAt, MealItem.unlisted("쌀밥").fromCandidate(1));
        return recognition.getId();
    }

    private void meal(MealPhotoRecognition recognition, LocalDateTime eatenAt, MealItem item) {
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
    }

    private void flush() {
        entityManager.flush();
        entityManager.clear();
    }

    private static MockHttpServletRequestBuilder bulkApprove(List<Long> ids) {
        return bulkApprove(
                ids.stream()
                        .map(String::valueOf)
                        .collect(Collectors.joining(",", "{\"photoRecognitionIds\":[", "]}")));
    }

    private static MockHttpServletRequestBuilder bulkApprove(String body) {
        return post(PATH).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private MockHttpServletRequestBuilder as(
            MockHttpServletRequestBuilder request, long memberId, MemberRole role) {
        String token =
                jwtTokenService.createAccessToken(
                        new AuthenticatedMember(memberId, role), UUID.randomUUID().toString());
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }
}
