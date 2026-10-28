package com.ssafy.kkugi.domain.member.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.member.application.MemberClock;
import com.ssafy.kkugi.domain.member.application.MemberWithdrawalService;
import com.ssafy.kkugi.domain.member.model.HealthGoal;
import com.ssafy.kkugi.domain.member.model.Member;
import com.ssafy.kkugi.domain.member.model.MemberRepository;
import com.ssafy.kkugi.domain.member.model.SocialProvider;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// POST /api/v1/members/me/onboarding의 응답 형식(API 규약 4장), 오류 코드(5장), 인증(6장). 오늘은 2026-10-20 한국 시간으로
// 고정한다.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class MemberControllerTest {

    static final LocalDateTime NOW = LocalDateTime.of(2026, 10, 20, 9, 0);

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenService jwtTokenService;
    @Autowired private MemberRepository memberRepository;
    @Autowired private EntityManager entityManager;
    @MockitoBean private MemberClock clock;
    @MockitoBean private MemberWithdrawalService withdrawalService;

    @BeforeEach
    void fixClock() {
        given(clock.now()).willReturn(NOW);
        given(clock.today()).willReturn(NOW.toLocalDate());
    }

    @Test
    void 온보딩을_마치고_프로필을_돌려준다() throws Exception {
        Long memberId = registered();

        onboard(
                        memberId,
                        body(
                                "  꾸기   왕 ",
                                "LOSE",
                                "MALE",
                                "1995-05-05",
                                "175.555",
                                "70",
                                "MODERATE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.nickname").value("꾸기 왕"))
                // S15P31E101-336 플랜 T9. 온보딩하면 정면 그림이다
                .andExpect(jsonPath("$.data.avatar").value("FRONT"))
                .andExpect(jsonPath("$.data.healthGoal").value("LOSE"))
                .andExpect(jsonPath("$.data.gender").value("MALE"))
                .andExpect(jsonPath("$.data.birthDate").value("1995-05-05"))
                .andExpect(jsonPath("$.data.heightCm").value(175.56))
                // S15P31E101-237 플랜 T6. 온보딩 몸무게는 시작 체중으로 돌려준다
                .andExpect(jsonPath("$.data.startWeightKg").value(70.0))
                .andExpect(jsonPath("$.data.weightKg").doesNotExist())
                .andExpect(jsonPath("$.data.activityLevel").value("MODERATE"))
                .andExpect(jsonPath("$.data.onboardedAt").value("2026-10-20T09:00:00+09:00"));

        entityManager.flush();
        entityManager.clear();
        Member member = memberRepository.findById(memberId).orElseThrow();
        assertThat(member.isOnboarded()).isTrue();
        assertThat(member.getOnboardedAt()).isEqualTo(NOW);
    }

    @Test
    void 두_번째_온보딩은_409이고_프로필은_그대로다() throws Exception {
        Long memberId = registered();
        onboard(memberId, valid()).andExpect(status().isOk());

        onboard(memberId, body("다른이름", "GAIN", "MALE", "1995-05-05", "180", "80", "ACTIVE"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("MEMBER_ALREADY_ONBOARDED"));

        entityManager.flush();
        entityManager.clear();
        Member member = memberRepository.findById(memberId).orElseThrow();
        assertThat(member.getNickname().getValue()).isEqualTo("꾸기");
        assertThat(member.getProfile().getHealthGoal()).isEqualTo(HealthGoal.LOSE);
    }

    @Test
    void 빠진_항목은_400이고_필드를_알려준다() throws Exception {
        Long memberId = registered();
        String withoutActivityLevel =
                """
                {"nickname":"꾸기","healthGoal":"LOSE","gender":"MALE","birthDate":"1995-05-05",\
                "heightCm":175.5,"weightKg":70}""";

        onboard(memberId, withoutActivityLevel)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(
                        jsonPath("$.error.message")
                                .value(org.hamcrest.Matchers.startsWith("activityLevel:")));

        entityManager.flush();
        entityManager.clear();
        assertThat(memberRepository.findById(memberId).orElseThrow().isOnboarded()).isFalse();
    }

    @ParameterizedTest
    @CsvSource({
        "a, 175.5, 70, 1995-05-05, MEMBER_NICKNAME_LENGTH",
        "꾸기, 99, 70, 1995-05-05, MEMBER_HEIGHT_OUT_OF_RANGE",
        "꾸기, 175.5, 300.01, 1995-05-05, MEMBER_WEIGHT_OUT_OF_RANGE",
        "꾸기, 175.5, 70, 2012-10-21, MEMBER_UNDER_MIN_AGE",
        "꾸기, 175.5, 70, 2026-10-21, MEMBER_BIRTH_DATE_IN_FUTURE",
        "꾸기, 175.5, 70, 1899-12-31, INVALID_INPUT"
    })
    void 규칙에_맞지_않으면_400과_Member_코드다(
            String nickname, String height, String weight, String birthDate, String code)
            throws Exception {
        Long memberId = registered();

        onboard(memberId, body(nickname, "LOSE", "MALE", birthDate, height, weight, "MODERATE"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(code));
    }

    @Test
    void 모르는_enum_값은_400이다() throws Exception {
        Long memberId = registered();

        onboard(memberId, body("꾸기", "LOSE", "OTHER", "1995-05-05", "175.5", "70", "MODERATE"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
    }

    @Test
    void 토큰이_없으면_401이다() throws Exception {
        mockMvc.perform(
                        post("/api/v1/members/me/onboarding")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(valid()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
    }

    @Test
    void API_문서에_경로와_필수_필드와_enum이_나온다() throws Exception {
        String body =
                mockMvc.perform(get("/v3/api-docs"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        JsonNode docs = JsonMapper.builder().build().readTree(body);

        assertThat(docs.path("paths").has("/api/v1/members/me/onboarding")).isTrue();
        JsonNode schemas = docs.path("components").path("schemas");
        assertThat(required(schemas.path("OnboardingRequest")))
                .containsExactlyInAnyOrder(
                        "nickname",
                        "healthGoal",
                        "gender",
                        "birthDate",
                        "heightCm",
                        "weightKg",
                        "activityLevel");
        assertThat(required(schemas.path("MemberProfileResponse")))
                .containsExactlyInAnyOrder(
                        "nickname",
                        "healthGoal",
                        "gender",
                        "birthDate",
                        "heightCm",
                        "startWeightKg",
                        "activityLevel",
                        "avatar",
                        "onboardedAt");
        assertThat(
                        schemas.path("OnboardingRequest")
                                .path("properties")
                                .path("gender")
                                .path("enum")
                                .toString())
                .contains("MALE", "FEMALE");
    }

    // S15P31E101-282 플랜 T12. 회원은 토큰에서만 얻는다(API 규약 6장)
    @Test
    void 탈퇴_성공() throws Exception {
        Long memberId = registered();
        String token =
                jwtTokenService.createAccessToken(
                        new AuthenticatedMember(memberId, MemberRole.USER),
                        UUID.randomUUID().toString());

        mockMvc.perform(
                        delete("/api/v1/members/me")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").doesNotExist());
        verify(withdrawalService).withdraw(memberId);
    }

    // 플랜 T13
    @Test
    void 탈퇴_토큰없음() throws Exception {
        mockMvc.perform(delete("/api/v1/members/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
    }

    private Long registered() {
        return memberRepository
                .saveAndFlush(
                        Member.register(SocialProvider.KAKAO, UUID.randomUUID().toString(), null))
                .getId();
    }

    private ResultActions onboard(Long memberId, String json) throws Exception {
        String token =
                jwtTokenService.createAccessToken(
                        new AuthenticatedMember(memberId, MemberRole.USER),
                        UUID.randomUUID().toString());
        return mockMvc.perform(
                post("/api/v1/members/me/onboarding")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json));
    }

    static String valid() {
        return body("꾸기", "LOSE", "MALE", "1995-05-05", "175.5", "70", "MODERATE");
    }

    static String body(
            String nickname,
            String healthGoal,
            String gender,
            String birthDate,
            String heightCm,
            String weightKg,
            String activityLevel) {
        return """
                {"nickname":"%s","healthGoal":"%s","gender":"%s","birthDate":"%s",\
                "heightCm":%s,"weightKg":%s,"activityLevel":"%s"}"""
                .formatted(
                        nickname, healthGoal, gender, birthDate, heightCm, weightKg, activityLevel);
    }

    private static List<String> required(JsonNode schema) {
        List<String> names = new ArrayList<>();
        schema.path("required").forEach(name -> names.add(name.asText()));
        return names;
    }
}
