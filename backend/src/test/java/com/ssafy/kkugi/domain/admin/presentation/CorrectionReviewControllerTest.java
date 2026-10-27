package com.ssafy.kkugi.domain.admin.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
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

// 플랜 S15P31E101-204 T2~T9·T12·T13. 관리자 단건 승인·반려의 응답(API 규약 4장), 오류(5장), 인가(6장).
// 서버 시계는 실제 시각이므로 식사는 2021년 1월에 두고, 목록은 그 달로 좁혀 다른 테스트의 행과 섞이지 않게 한다.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CorrectionReviewControllerTest {

    private static final String PATH = "/api/v1/admin/correction-pairs";
    private static final long ADMIN = 9L;
    private static final long OTHER_ADMIN = 10L;
    private static final long USER = 2L;
    private static final long MEMBER = 9402L;
    private static final LocalDate DAY = LocalDate.of(2021, 1, 15);
    private static final String APPROVE = "{\"decision\":\"APPROVED\"}";
    private static final JsonMapper JSON = JsonMapper.builder().build();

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

    // T2
    @Test
    void 승인하면_201과_Location과_검수_결과를_돌려주고_로그인한_관리자로_저장한다() throws Exception {
        long id = pair(DAY.atTime(12, 0));
        flush();
        LocalDateTime before = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);

        mockMvc.perform(admin(review(id, APPROVE), ADMIN))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, PATH + "/" + id))
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.decision").value("APPROVED"))
                .andExpect(jsonPath("$.data.rejectReason").value(nullValue()))
                .andExpect(jsonPath("$.data.reviewedAt").value(containsString("+09:00")))
                .andExpect(jsonPath("$.data.reviewerId").doesNotExist());
        LocalDateTime after = LocalDateTime.now().plusSeconds(1);
        flush();

        CorrectionReview saved = reviewRepository.findByPhotoRecognitionId(id).orElseThrow();
        assertThat(saved.getReviewerId()).isEqualTo(ADMIN);
        assertThat(saved.getDecision()).isEqualTo(ReviewDecision.APPROVED);
        assertThat(saved.getRejectReason()).isNull();
        assertThat(saved.getCreatedAt()).isBetween(before, after);
        assertThat(reviewCount(id)).isEqualTo(1L);
    }

    // T3
    @Test
    void 반려는_고른_사유와_함께_저장한다() throws Exception {
        long id = pair(DAY.atTime(12, 0));
        flush();

        mockMvc.perform(admin(review(id, reject("WRONG_VALUE")), ADMIN))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.decision").value("REJECTED"))
                .andExpect(jsonPath("$.data.rejectReason").value("WRONG_VALUE"));
        flush();

        CorrectionReview saved = reviewRepository.findByPhotoRecognitionId(id).orElseThrow();
        assertThat(saved.getDecision()).isEqualTo(ReviewDecision.REJECTED);
        assertThat(saved.getRejectReason()).isEqualTo(RejectReason.WRONG_VALUE);
    }

    // T4
    @Test
    void 판정과_사유의_조합이_틀리면_400이고_저장하지_않는다() throws Exception {
        long id = pair(DAY.atTime(12, 0));
        flush();
        List<String> bodies =
                List.of(
                        "{\"decision\":\"REJECTED\"}",
                        "{\"decision\":\"REJECTED\",\"rejectReason\":null}",
                        "{\"decision\":\"APPROVED\",\"rejectReason\":\"OTHER\"}");

        for (String body : bodies) {
            mockMvc.perform(admin(review(id, body), ADMIN))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        }
        assertThat(reviewCount(id)).isZero();
    }

    // T5
    @Test
    void 본문_형식이_틀리면_400이고_저장하지_않는다() throws Exception {
        long id = pair(DAY.atTime(12, 0));
        flush();
        List<String> bodies =
                List.of(
                        "{}",
                        "{\"rejectReason\":\"OTHER\"}",
                        "{\"decision\":\"MAYBE\"}",
                        reject("UGLY"),
                        "{\"decision\":");

        for (String body : bodies) {
            mockMvc.perform(admin(review(id, body), ADMIN))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        }
        assertThat(reviewCount(id)).isZero();
    }

    // T6
    @Test
    void 토큰이_없으면_401_USER면_403이고_저장하지_않는다() throws Exception {
        long id = pair(DAY.atTime(12, 0));
        flush();

        mockMvc.perform(review(id, APPROVE))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
        mockMvc.perform(as(review(id, APPROVE), USER, MemberRole.USER))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
        // 역할은 보안 필터가 먼저 보므로 형식이 틀린 요청도 USER면 403이다(검수 조회 API도 같은 경로 규칙을 따른다)
        mockMvc.perform(as(review(id, "{\"decision\":"), USER, MemberRole.USER))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
        mockMvc.perform(as(get(PATH).param("size", "0"), USER, MemberRole.USER))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
        assertThat(reviewCount(id)).isZero();
    }

    // T7
    @Test
    void 검수_대상이_아니면_404이고_저장하지_않는다() throws Exception {
        // 내일 식사는 자정 직전에 돌려도 대상이 아니다
        long notYet = pair(LocalDate.now(ZoneId.of("Asia/Seoul")).plusDays(1).atTime(12, 0));
        MealPhotoRecognition failed =
                recognitionRepository.save(
                        MealPhotoRecognition.failed(
                                MEMBER,
                                MealPhoto.of(PhotoFixtures.jpeg()),
                                RecognitionFailure.TIMEOUT));
        meal(failed, DAY.atTime(9, 0), MealItem.unlisted("검색한 음식"));
        flush();

        for (long id : List.of(Long.MAX_VALUE, 0L, notYet, failed.getId())) {
            mockMvc.perform(admin(review(id, APPROVE), ADMIN))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("NOT_FOUND"));
            assertThat(reviewCount(id)).isZero();
        }
    }

    // T8
    @Test
    void 회원이_지운_식사의_쌍도_검수한다() throws Exception {
        long id = pair(DAY.atTime(12, 0));
        Meal meal = mealRepository.findByPhotoRecognitionId(id).orElseThrow();
        meal.delete(meal.getEatenAt().plusMinutes(1));
        flush();

        mockMvc.perform(admin(review(id, reject("NOT_FOOD")), ADMIN))
                .andExpect(status().isCreated());
        assertThat(reviewCount(id)).isEqualTo(1L);
    }

    // T9
    @Test
    void 이미_검수한_쌍은_409이고_처음_결과가_남는다() throws Exception {
        long id = pair(DAY.atTime(12, 0));
        flush();
        mockMvc.perform(admin(review(id, APPROVE), ADMIN)).andExpect(status().isCreated());

        mockMvc.perform(admin(review(id, reject("OTHER")), OTHER_ADMIN))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("ADMIN_ALREADY_REVIEWED"));
        flush();

        assertThat(reviewCount(id)).isEqualTo(1L);
        CorrectionReview saved = reviewRepository.findByPhotoRecognitionId(id).orElseThrow();
        assertThat(saved.getReviewerId()).isEqualTo(ADMIN);
        assertThat(saved.getDecision()).isEqualTo(ReviewDecision.APPROVED);
    }

    // T12
    @Test
    void 검수한_쌍은_목록에서_빠지고_상세에_결과가_보인다() throws Exception {
        long reviewed = pair(DAY.atTime(12, 0));
        long remaining = pair(DAY.atTime(19, 0));
        flush();

        mockMvc.perform(admin(review(reviewed, APPROVE), ADMIN)).andExpect(status().isCreated());
        flush();

        mockMvc.perform(
                        admin(
                                get(PATH).param("from", "2021-01-01").param("to", "2021-01-31"),
                                ADMIN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.items[0].photoRecognitionId").value(remaining));
        mockMvc.perform(admin(get(PATH + "/" + reviewed), ADMIN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.review.decision").value("APPROVED"))
                .andExpect(jsonPath("$.data.review.rejectReason").value(nullValue()));
    }

    // T13
    @Test
    void API_문서와_저장된_계약에_승인_반려_경로가_있다() throws Exception {
        String live =
                mockMvc.perform(get("/v3/api-docs"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertContract(JSON.readTree(live));
        assertContract(JSON.readTree(Files.readString(Path.of("../contracts/openapi.json"))));
    }

    private static void assertContract(JsonNode root) {
        JsonNode operation =
                root.path("paths").path(PATH + "/{photoRecognitionId}/review").path("post");
        assertThat(operation.isMissingNode()).isFalse();
        assertThat(operation.path("responses").has("201")).isTrue();
        JsonNode request = root.path("components").path("schemas").path("CorrectionReviewRequest");
        assertThat(strings(request.path("required"))).containsExactly("decision");
        assertThat(request.path("properties").has("reviewerId")).isFalse();
        assertThat(request.path("properties").has("reviewedAt")).isFalse();
        assertThat(strings(request.path("properties").path("rejectReason").path("type")))
                .contains("null");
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

    private long reviewCount(long photoRecognitionId) {
        return entityManager
                .createQuery(
                        "select count(r) from CorrectionReview r where r.photoRecognitionId = :id",
                        Long.class)
                .setParameter("id", photoRecognitionId)
                .getSingleResult();
    }

    private void flush() {
        entityManager.flush();
        entityManager.clear();
    }

    private static String reject(String reason) {
        return "{\"decision\":\"REJECTED\",\"rejectReason\":\"" + reason + "\"}";
    }

    private static MockHttpServletRequestBuilder review(long photoRecognitionId, String body) {
        return post(PATH + "/" + photoRecognitionId + "/review")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    private MockHttpServletRequestBuilder admin(
            MockHttpServletRequestBuilder request, long adminId) {
        return as(request, adminId, MemberRole.ADMIN);
    }

    private MockHttpServletRequestBuilder as(
            MockHttpServletRequestBuilder request, long memberId, MemberRole role) {
        String token =
                jwtTokenService.createAccessToken(
                        new AuthenticatedMember(memberId, role), UUID.randomUUID().toString());
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }

    private static List<String> strings(JsonNode node) {
        if (node.isTextual()) {
            return List.of(node.asText());
        }
        return StreamSupport.stream(node.spliterator(), false).map(JsonNode::asText).toList();
    }
}
