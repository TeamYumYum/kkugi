package com.ssafy.kkugi.domain.member.presentation;

import static com.ssafy.kkugi.domain.member.presentation.MemberControllerTest.body;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.member.application.MemberClock;
import com.ssafy.kkugi.domain.member.model.HealthGoal;
import com.ssafy.kkugi.domain.member.model.Member;
import com.ssafy.kkugi.domain.member.model.MemberRepository;
import com.ssafy.kkugi.domain.member.model.SocialProvider;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// GET·PUT /api/v1/members/me/profile의 응답 형식(API 규약 4장), 오류 코드(5장), 온보딩 전 차단(인증 설계 4장).
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class MemberProfileControllerTest {

    static final LocalDateTime NOW = LocalDateTime.of(2026, 10, 20, 9, 0);

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenService jwtTokenService;
    @Autowired private MemberRepository memberRepository;
    @Autowired private EntityManager entityManager;
    @MockitoBean private MemberClock clock;

    @BeforeEach
    void fixClock() {
        given(clock.now()).willReturn(NOW);
        given(clock.today()).willReturn(NOW.toLocalDate());
    }

    @Test
    void 프로필을_돌려준다() throws Exception {
        Long memberId = onboarded();

        mockMvc.perform(as(get("/api/v1/members/me/profile"), memberId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.nickname").value("꾸기"))
                .andExpect(jsonPath("$.data.healthGoal").value("LOSE"))
                .andExpect(jsonPath("$.data.heightCm").value(175.5))
                .andExpect(jsonPath("$.data.activityLevel").value("MODERATE"))
                .andExpect(jsonPath("$.data.onboardedAt").value("2026-10-20T09:00:00+09:00"));
    }

    // S15P31E101-237 플랜 T5. 프로필의 몸무게는 시작 체중이라는 이름으로 나간다
    @Test
    void 프로필_응답에_시작_체중이_있다() throws Exception {
        Long memberId = onboarded();

        mockMvc.perform(as(get("/api/v1/members/me/profile"), memberId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.startWeightKg").value(70.0))
                .andExpect(jsonPath("$.data.weightKg").doesNotExist());
    }

    // S15P31E101-237 플랜 T4. 수정 요청에 몸무게가 없어도 저장되고 시작 체중은 그대로다
    @Test
    void 수정_요청에_몸무게가_없어도_저장된다() throws Exception {
        Long memberId = onboarded();

        update(memberId, updateBody("새꾸기", "175.5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.nickname").value("새꾸기"))
                .andExpect(jsonPath("$.data.startWeightKg").value(70.0));
    }

    // S15P31E101-237 플랜 T4a. 이전 앱이 몸무게를 보내도 시작 체중은 바뀌지 않는다
    @Test
    void 이전_앱이_보낸_몸무게는_무시한다() throws Exception {
        Long memberId = onboarded();

        update(memberId, body("꾸기", "LOSE", "MALE", "1995-05-05", "175.5", "60", "MODERATE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.startWeightKg").value(70.0));

        entityManager.flush();
        entityManager.clear();
        assertThat(
                        memberRepository
                                .findById(memberId)
                                .orElseThrow()
                                .getProfile()
                                .getBodyInfo()
                                .getWeight()
                                .getValue())
                .isEqualByComparingTo("70");
    }

    @Test
    void 온보딩_전_회원은_403이다() throws Exception {
        Long memberId = registered();

        mockMvc.perform(as(get("/api/v1/members/me/profile"), memberId))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("MEMBER_NOT_ONBOARDED"));
        mockMvc.perform(
                        as(put("/api/v1/members/me/profile"), memberId)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(MemberControllerTest.valid()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("MEMBER_NOT_ONBOARDED"));
    }

    @Test
    void 프로필을_고치고_다시_조회해도_바뀐_값이다() throws Exception {
        Long memberId = onboarded();

        update(memberId, body("새꾸기", "GAIN", "MALE", "1995-05-05", "180.555", "70", "MODERATE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.nickname").value("새꾸기"))
                .andExpect(jsonPath("$.data.healthGoal").value("GAIN"))
                .andExpect(jsonPath("$.data.heightCm").value(180.56));
        entityManager.flush();
        entityManager.clear();

        mockMvc.perform(as(get("/api/v1/members/me/profile"), memberId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.nickname").value("새꾸기"))
                .andExpect(jsonPath("$.data.healthGoal").value("GAIN"))
                .andExpect(jsonPath("$.data.heightCm").value(180.56))
                .andExpect(jsonPath("$.data.onboardedAt").value("2026-10-20T09:00:00+09:00"));
    }

    @ParameterizedTest
    @CsvSource({
        "a, 175.5, MEMBER_NICKNAME_LENGTH",
        // JSON 문자열 안의 \t 이스케이프가 서버에서 탭으로 읽힌다
        "'꾸기\\t왕', 175.5, MEMBER_NICKNAME_CHARACTER",
        "꾸기, 99, MEMBER_HEIGHT_OUT_OF_RANGE"
    })
    void 규칙에_맞지_않으면_400이고_프로필은_그대로다(String nickname, String height, String code) throws Exception {
        Long memberId = onboarded();

        update(memberId, body(nickname, "GAIN", "MALE", "1995-05-05", height, "70", "MODERATE"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(code));

        entityManager.flush();
        entityManager.clear();
        Member member = memberRepository.findById(memberId).orElseThrow();
        assertThat(member.getNickname().getValue()).isEqualTo("꾸기");
        assertThat(member.getProfile().getHealthGoal()).isEqualTo(HealthGoal.LOSE);
        assertThat(member.getProfile().getBodyInfo().getHeight().getValue())
                .isEqualByComparingTo(new BigDecimal("175.5"));
    }

    @Test
    void 빠진_항목은_400이다() throws Exception {
        Long memberId = onboarded();
        String withoutActivityLevel =
                """
                {"nickname":"꾸기","healthGoal":"LOSE","gender":"MALE","birthDate":"1995-05-05",\
                "heightCm":175.5}""";

        update(memberId, withoutActivityLevel)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(
                        jsonPath("$.error.message")
                                .value(org.hamcrest.Matchers.startsWith("activityLevel:")));
    }

    @Test
    void 토큰이_없으면_401이다() throws Exception {
        mockMvc.perform(get("/api/v1/members/me/profile"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
    }

    // S15P31E101-336 플랜 T5
    @Test
    void 그림을_바꾸면_응답과_다시_조회한_프로필에_보인다() throws Exception {
        Long memberId = onboarded();

        changeAvatar(memberId, "{\"avatar\":\"WINK\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.avatar").value("WINK"))
                .andExpect(jsonPath("$.data.nickname").value("꾸기"));

        mockMvc.perform(as(get("/api/v1/members/me/profile"), memberId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.avatar").value("WINK"));
    }

    // S15P31E101-336 플랜 T6
    @ParameterizedTest
    @ValueSource(strings = {"{\"avatar\":\"ANGRY\"}", "{\"avatar\":null}", "{}", ""})
    void 목록에_없거나_빠진_그림은_400이고_그림은_그대로다(String json) throws Exception {
        Long memberId = onboarded();

        changeAvatar(memberId, json)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));

        mockMvc.perform(as(get("/api/v1/members/me/profile"), memberId))
                .andExpect(jsonPath("$.data.avatar").value("FRONT"));
    }

    // S15P31E101-631. 숫자는 enum 순서로 해석하지 않고 거절한다. 계약은 그림 이름 문자열만 받는다
    @ParameterizedTest
    @ValueSource(strings = {"{\"avatar\":2}", "{\"avatar\":0}", "{\"avatar\":\"2\"}"})
    void 숫자_그림_값은_400이고_그림은_그대로다(String json) throws Exception {
        Long memberId = onboarded();

        changeAvatar(memberId, json)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));

        mockMvc.perform(as(get("/api/v1/members/me/profile"), memberId))
                .andExpect(jsonPath("$.data.avatar").value("FRONT"));
    }

    // S15P31E101-336 플랜 T7
    @Test
    void 온보딩_전_회원의_그림_변경은_403이다() throws Exception {
        changeAvatar(registered(), "{\"avatar\":\"WINK\"}")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("MEMBER_NOT_ONBOARDED"));
    }

    // S15P31E101-336 플랜 T8. 기존 회원 응답에도 그림이 있고, 프로필을 고쳐도 고른 그림이 남는다
    @Test
    void 프로필_응답에_그림이_있고_수정해도_유지된다() throws Exception {
        Long memberId = onboarded();
        mockMvc.perform(as(get("/api/v1/members/me/profile"), memberId))
                .andExpect(jsonPath("$.data.avatar").value("FRONT"));
        changeAvatar(memberId, "{\"avatar\":\"CALM\"}").andExpect(status().isOk());

        update(memberId, updateBody("새꾸기", "176"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.avatar").value("CALM"));
    }

    @Test
    void API_문서에_그림_변경_경로와_필수_필드가_나온다() throws Exception {
        JsonNode docs =
                JsonMapper.builder()
                        .build()
                        .readTree(
                                mockMvc.perform(get("/v3/api-docs"))
                                        .andExpect(status().isOk())
                                        .andReturn()
                                        .getResponse()
                                        .getContentAsString());

        JsonNode put = docs.path("paths").path("/api/v1/members/me/profile/avatar").path("put");
        assertThat(put.path("requestBody").findValue("$ref").asText())
                .endsWith("/ProfileAvatarRequest");
        assertThat(put.path("responses").path("200").findValue("$ref").asText())
                .endsWith("/ApiResponseMemberProfileResponse");
        List<String> required = new ArrayList<>();
        docs.path("components")
                .path("schemas")
                .path("MemberProfileResponse")
                .path("required")
                .forEach(name -> required.add(name.asText()));
        assertThat(required).contains("avatar");
    }

    @Test
    void API_문서에_두_경로와_필수_필드가_나온다() throws Exception {
        String docsBody =
                mockMvc.perform(get("/v3/api-docs"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        JsonNode docs = JsonMapper.builder().build().readTree(docsBody);

        JsonNode path = docs.path("paths").path("/api/v1/members/me/profile");
        assertThat(path.has("get")).isTrue();
        assertThat(path.has("put")).isTrue();
        assertThat(path.path("get").path("responses").path("200").findValue("$ref").asText())
                .endsWith("/ApiResponseMemberProfileResponse");
        assertThat(path.path("put").path("responses").path("200").findValue("$ref").asText())
                .endsWith("/ApiResponseMemberProfileResponse");
        assertThat(path.path("put").path("requestBody").findValue("$ref").asText())
                .endsWith("/ProfileUpdateRequest");
        List<String> required = new ArrayList<>();
        docs.path("components")
                .path("schemas")
                .path("ProfileUpdateRequest")
                .path("required")
                .forEach(name -> required.add(name.asText()));
        assertThat(required)
                .containsExactlyInAnyOrder(
                        "nickname",
                        "healthGoal",
                        "gender",
                        "birthDate",
                        "heightCm",
                        "activityLevel");
    }

    private Long registered() {
        return memberRepository
                .saveAndFlush(
                        Member.register(SocialProvider.KAKAO, UUID.randomUUID().toString(), null))
                .getId();
    }

    /** 꾸기, 감량, 남성, 1995-05-05생, 키 175.5, 몸무게 70, 보통 활동량으로 온보딩을 마친 회원. */
    private Long onboarded() throws Exception {
        Long memberId = registered();
        mockMvc.perform(
                        as(post("/api/v1/members/me/onboarding"), memberId)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(MemberControllerTest.valid()))
                .andExpect(status().isOk());
        return memberId;
    }

    /** 몸무게 없는 수정 요청. 건강 목표 감량, 남성, 1995-05-05생, 보통 활동량. */
    private static String updateBody(String nickname, String heightCm) {
        return """
                {"nickname":"%s","healthGoal":"LOSE","gender":"MALE","birthDate":"1995-05-05",                "heightCm":%s,"activityLevel":"MODERATE"}"""
                .formatted(nickname, heightCm);
    }

    private ResultActions update(Long memberId, String json) throws Exception {
        return mockMvc.perform(
                as(put("/api/v1/members/me/profile"), memberId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json));
    }

    private ResultActions changeAvatar(Long memberId, String json) throws Exception {
        return mockMvc.perform(
                as(put("/api/v1/members/me/profile/avatar"), memberId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json));
    }

    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, Long memberId) {
        String token =
                jwtTokenService.createAccessToken(
                        new AuthenticatedMember(memberId, MemberRole.USER),
                        UUID.randomUUID().toString());
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }
}
