package com.ssafy.kkugi.domain.admin.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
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
import com.ssafy.kkugi.domain.meal.model.RecognitionStatus;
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
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.StreamSupport;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// 플랜 T21~T25·T27. 관리자 검수 대상 API의 인가(API 규약 6장), 회원 정보 비노출(Q-ADMIN-02), 목록 형식(규약 4장), 오류(5장).
// 서버 시계는 실제 시각이므로 식사는 2021년 1월에 두고, 목록은 그 달로 좁혀 다른 테스트의 행과 섞이지 않게 한다.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CorrectionPairControllerTest {

    private static final String PATH = "/api/v1/admin/correction-pairs";
    private static final long ADMIN = 1L;
    private static final long USER = 2L;
    private static final long MEMBER = 9401L;
    private static final LocalDate DAY = LocalDate.of(2021, 1, 15);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** 테스트 설정의 로컬 사진 저장소가 주는 주소의 앞부분(src/test/resources/application.yml). */
    private static final String LOCAL_PHOTO_URL = "http://localhost/api/local-photos/meal-photos/";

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

    // T21
    @Test
    void ADMIN만_부르고_토큰이_없으면_401_USER면_403이다() throws Exception {
        long id = pair(DAY.atTime(12, 0), MealPhoto.of(PhotoFixtures.jpeg()));
        flush();
        List<String> paths = List.of(PATH, PATH + "/" + id);

        for (String path : paths) {
            mockMvc.perform(get(path))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
            mockMvc.perform(as(get(path), USER, MemberRole.USER))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("FORBIDDEN"))
                    .andExpect(jsonPath("$.data").value(nullValue()));
        }
        mockMvc.perform(admin(get(PATH))).andExpect(status().isOk());
        mockMvc.perform(admin(get(PATH + "/" + id))).andExpect(status().isOk());
    }

    // T22
    @Test
    void 목록은_검수한_쌍을_빼고_목록_형식이며_회원_정보가_없다() throws Exception {
        long first = pair(DAY.atTime(8, 0), MealPhoto.of(PhotoFixtures.jpeg()));
        long reviewed = pair(DAY.atTime(12, 0), MealPhoto.of(PhotoFixtures.jpeg()));
        long latest = pair(DAY.atTime(19, 0), MealPhoto.of(PhotoFixtures.jpeg()));
        reviewRepository.saveAndFlush(CorrectionReview.approve(reviewed, ADMIN));
        flush();

        String body =
                mockMvc.perform(admin(list()))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.success").value(true))
                        .andExpect(jsonPath("$.data.items.length()").value(2))
                        .andExpect(jsonPath("$.data.items[0].photoRecognitionId").value(latest))
                        .andExpect(jsonPath("$.data.items[1].photoRecognitionId").value(first))
                        .andExpect(jsonPath("$.data.page").value(0))
                        .andExpect(jsonPath("$.data.size").value(20))
                        .andExpect(jsonPath("$.data.totalElements").value(2))
                        .andExpect(
                                jsonPath("$.data.items[0].eatenAt")
                                        .value("2021-01-15T19:00:00+09:00"))
                        .andExpect(jsonPath("$.data.items[0].model.version").value("3"))
                        .andExpect(jsonPath("$.data.items[0].candidates[0].confidence").value(0.9))
                        .andExpect(jsonPath("$.data.items[0].items[0].candidateRank").value(1))
                        .andExpect(jsonPath("$.data.items[0].corrected").value(false))
                        .andExpect(jsonPath("$.data.items[0].mealType").value("LUNCH"))
                        .andExpect(
                                jsonPath("$.data.items[0].photoUrl")
                                        .value(startsWith(LOCAL_PHOTO_URL)))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();

        assertThat(keys(JSON.readTree(body)))
                .doesNotContain("memberId", "mealId", "nickname", "email", "reviewerId");
    }

    // T23
    @Test
    void 목록의_잘못된_조건은_400이다() throws Exception {
        List<MockHttpServletRequestBuilder> invalid =
                List.of(
                        get(PATH).param("from", "2021-01-20").param("to", "2021-01-10"),
                        get(PATH).param("minConfidence", "0.8").param("maxConfidence", "0.5"),
                        get(PATH).param("maxConfidence", "1.1"),
                        get(PATH).param("minConfidence", "-0.1"),
                        get(PATH).param("minConfidence", "abc"),
                        get(PATH).param("from", "2021/01/01"),
                        get(PATH).param("size", "0"),
                        get(PATH).param("size", "101"),
                        get(PATH).param("page", "-1"),
                        get(PATH).param("page", "10001"),
                        get(PATH).param("foodName", "가".repeat(101)));

        for (MockHttpServletRequestBuilder request : invalid) {
            mockMvc.perform(admin(request))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        }
    }

    // T24
    // S15P31E101-660 T14. 한 영역의 2순위를 고른 쌍은 고친 것이고, 후보와 항목에 영역 번호가 있다
    @Test
    void 한_영역의_2순위를_고른_쌍은_영역_번호와_함께_고친_것으로_보인다() throws Exception {
        LocalDateTime eatenAt = DAY.atTime(12, 0);
        MealPhotoRecognition recognition =
                recognitionRepository.save(
                        MealPhotoRecognition.recognized(
                                MEMBER,
                                MealPhoto.of(PhotoFixtures.jpeg()),
                                new RecognitionModel("nyamnyam-vision", "3", "Production"),
                                List.of(
                                        com.ssafy.kkugi.domain.meal.model.RecognitionRegion
                                                .wholePhoto(
                                                        List.of(
                                                                RecognitionCandidate.unlisted(
                                                                        1,
                                                                        "01",
                                                                        new BigDecimal("0.6"),
                                                                        "쌀밥"),
                                                                RecognitionCandidate.unlisted(
                                                                        2,
                                                                        "02",
                                                                        new BigDecimal("0.3"),
                                                                        "김밥"))))));
        mealRepository.save(
                Meal.record(
                        UUID.randomUUID().toString(),
                        MEMBER,
                        1,
                        eatenAt,
                        MealType.LUNCH,
                        List.of(MealItem.unlisted("김밥").fromCandidate(1, 2)),
                        MealPhotoReference.of(recognition),
                        eatenAt));
        flush();

        mockMvc.perform(admin(get(PATH + "/" + recognition.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pair.candidates.length()").value(2))
                .andExpect(jsonPath("$.data.pair.candidates[1].regionNo").value(1))
                .andExpect(jsonPath("$.data.pair.candidates[1].rank").value(2))
                .andExpect(jsonPath("$.data.pair.items[0].candidateRegionNo").value(1))
                .andExpect(jsonPath("$.data.pair.items[0].candidateRank").value(2))
                .andExpect(jsonPath("$.data.pair.corrected").value(true));
    }

    @Test
    void 상세는_지운_식사와_검수_결과를_보여_주고_대상이_아니면_404다() throws Exception {
        long deleted = pair(DAY.atTime(12, 0), MealPhoto.of(PhotoFixtures.jpeg()));
        Meal meal = mealRepository.findByPhotoRecognitionId(deleted).orElseThrow();
        meal.delete(meal.getEatenAt().plusMinutes(1));
        long rejected = pair(DAY.atTime(13, 0), MealPhoto.of(PhotoFixtures.jpeg()));
        reviewRepository.saveAndFlush(
                CorrectionReview.reject(rejected, ADMIN, RejectReason.WRONG_VALUE));
        // 내일 식사는 자정 직전에 돌려도 대상이 아니다(오늘 식사와 같은 "식사 날짜가 지나지 않은" 쌍)
        long notYet =
                pair(
                        LocalDate.now(ZoneId.of("Asia/Seoul")).plusDays(1).atTime(12, 0),
                        MealPhoto.of(PhotoFixtures.jpeg()));
        flush();

        mockMvc.perform(admin(get(PATH + "/" + deleted)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pair.photoRecognitionId").value(deleted))
                .andExpect(jsonPath("$.data.pair.deleted").value(true))
                .andExpect(jsonPath("$.data.review").value(nullValue()));
        String body =
                mockMvc.perform(admin(get(PATH + "/" + rejected)))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.pair.deleted").value(false))
                        .andExpect(jsonPath("$.data.review.decision").value("REJECTED"))
                        .andExpect(jsonPath("$.data.review.rejectReason").value("WRONG_VALUE"))
                        .andExpect(
                                jsonPath("$.data.review.reviewedAt")
                                        .value(containsString("+09:00")))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertThat(keys(JSON.readTree(body))).doesNotContain("reviewerId", "memberId", "mealId");
        mockMvc.perform(admin(get(PATH + "/" + notYet)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"));
        mockMvc.perform(admin(get(PATH + "/" + Long.MAX_VALUE)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"));
    }

    // T25. S15P31E101-387 T11. 사진은 photoUrl로 저장소에서 받고, 바이트를 주던 경로는 없다. S3로 옮기기 전의 사진은 주소가 없다
    @Test
    void detailPhotoUrlIsPresignedAndPhotoEndpointIsGone() throws Exception {
        long stored = pair(DAY.atTime(12, 0), MealPhoto.of(PhotoFixtures.jpeg()));
        long legacy = pair(DAY.atTime(13, 0), PhotoFixtures.legacy());
        flush();
        String key =
                recognitionRepository
                        .findRecognizedById(stored, RecognitionStatus.RECOGNIZED)
                        .orElseThrow()
                        .getPhoto()
                        .getObjectKey();

        mockMvc.perform(admin(get(PATH + "/" + stored)))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.data.pair.photoUrl")
                                .value("http://localhost/api/local-photos/" + key));
        mockMvc.perform(admin(get(PATH + "/" + legacy)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pair.photoUrl").value(nullValue()));
        mockMvc.perform(admin(get(PATH + "/" + stored + "/photo")))
                .andExpect(status().isNotFound());
    }

    // T27
    @Test
    void API_문서와_저장된_계약에_관리자_경로가_있다() throws Exception {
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
        JsonNode paths = root.path("paths");
        assertThat(paths.has(PATH)).isTrue();
        assertThat(paths.has(PATH + "/{photoRecognitionId}")).isTrue();
        assertThat(paths.has(PATH + "/{photoRecognitionId}/photo")).isFalse();
        assertThat(paths.has(PATH + "/stats")).isTrue();
        JsonNode schemas = root.path("components").path("schemas");
        // S15P31E101-319 T6. 쌍이 없으면 수정률이 null이다
        assertThat(strings(schemas.path("CorrectionPairStatsResponse").path("required")))
                .contains(
                        "pendingCount",
                        "approvedCount",
                        "rejectedCount",
                        "pairCount",
                        "correctedCount",
                        "correctionRate");
        assertThat(
                        strings(
                                schemas.path("CorrectionPairStatsResponse")
                                        .path("properties")
                                        .path("correctionRate")
                                        .path("type")))
                .contains("null");
        assertThat(strings(schemas.path("CorrectionPairPageResponse").path("required")))
                .contains("items", "page", "size", "totalElements");
        JsonNode pair = schemas.path("CorrectionPairResponse");
        assertThat(pair.path("properties").has("memberId")).isFalse();
        assertThat(pair.path("properties").has("mealId")).isFalse();
        assertThat(
                        strings(
                                schemas.path("CorrectionPairCandidateResponse")
                                        .path("properties")
                                        .path("foodId")
                                        .path("type")))
                .contains("null");
        assertThat(
                        strings(
                                schemas.path("CorrectionPairItemResponse")
                                        .path("properties")
                                        .path("candidateRank")
                                        .path("type")))
                .contains("null");
        assertThat(strings(schemas.path("CorrectionPairDetailResponse").path("required")))
                .contains("pair")
                .contains("review");
        assertThat(
                        StreamSupport.stream(
                                        schemas.path("CorrectionPairDetailResponse")
                                                .path("properties")
                                                .path("review")
                                                .path("anyOf")
                                                .spliterator(),
                                        false)
                                .map(node -> node.path("type").asText()))
                .contains("null");
    }

    private long pair(LocalDateTime eatenAt, MealPhoto photo) {
        MealPhotoRecognition recognition =
                recognitionRepository.save(
                        PhotoFixtures.separateFoods(
                                MEMBER,
                                photo,
                                new RecognitionModel("nyamnyam-vision", "3", "Production"),
                                List.of(
                                        RecognitionCandidate.unlisted(
                                                1, "01", new BigDecimal("0.9"), "쌀밥"))));
        mealRepository.save(
                Meal.record(
                        UUID.randomUUID().toString(),
                        MEMBER,
                        1,
                        eatenAt,
                        MealType.LUNCH,
                        List.of(MealItem.unlisted("쌀밥").fromCandidate(1, 1)),
                        MealPhotoReference.of(recognition),
                        eatenAt));
        return recognition.getId();
    }

    private void flush() {
        entityManager.flush();
        entityManager.clear();
    }

    private static MockHttpServletRequestBuilder list() {
        return get(PATH).param("from", "2021-01-01").param("to", "2021-01-31");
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

    // 응답 JSON의 모든 객체 키
    private static List<String> keys(JsonNode node) {
        List<String> keys = new ArrayList<>();
        if (node.isObject()) {
            node.properties()
                    .forEach(
                            entry -> {
                                keys.add(entry.getKey());
                                keys.addAll(keys(entry.getValue()));
                            });
        } else if (node.isArray()) {
            node.forEach(child -> keys.addAll(keys(child)));
        }
        return keys;
    }

    private static List<String> strings(JsonNode node) {
        if (node.isTextual()) {
            return List.of(node.asText());
        }
        return StreamSupport.stream(node.spliterator(), false).map(JsonNode::asText).toList();
    }
}
