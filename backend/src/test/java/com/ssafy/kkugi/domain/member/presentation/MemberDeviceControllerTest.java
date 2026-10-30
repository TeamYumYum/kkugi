package com.ssafy.kkugi.domain.member.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.member.application.MemberDevices;
import com.ssafy.kkugi.domain.member.model.ActivityLevel;
import com.ssafy.kkugi.domain.member.model.BirthDate;
import com.ssafy.kkugi.domain.member.model.BodyInfo;
import com.ssafy.kkugi.domain.member.model.Gender;
import com.ssafy.kkugi.domain.member.model.HealthGoal;
import com.ssafy.kkugi.domain.member.model.HeightCm;
import com.ssafy.kkugi.domain.member.model.Member;
import com.ssafy.kkugi.domain.member.model.MemberDevice;
import com.ssafy.kkugi.domain.member.model.MemberDeviceRepository;
import com.ssafy.kkugi.domain.member.model.MemberRepository;
import com.ssafy.kkugi.domain.member.model.MemberWeightKg;
import com.ssafy.kkugi.domain.member.model.Nickname;
import com.ssafy.kkugi.domain.member.model.SocialProvider;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

// S15P31E101-361 플랜 T17~T22. PUT·DELETE /api/v1/members/me/devices/{installId}의 응답 형식(API 규약 4장),
// 입력 오류(5장),
// 인증(6장). 실제 보안 필터와 온보딩 게이트를 태운다.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class MemberDeviceControllerTest {

    private static final String INSTALL_ID = "cXk2Lm9QR3a8bTzW1yN0pQ";

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenService jwtTokenService;
    @Autowired private MemberRepository memberRepository;
    @Autowired private MemberDeviceRepository memberDeviceRepository;
    @Autowired private MemberDevices memberDevices;

    @Test
    void PUT_200() throws Exception {
        Long memberId = onboarded();

        mockMvc.perform(as(register(INSTALL_ID, "{\"fcmToken\":\"token-1\"}"), memberId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").doesNotExist());

        assertThat(memberDevices.tokensOf(memberId)).containsExactly("token-1");
    }

    @Test
    void PUT_빈_토큰_400() throws Exception {
        Long memberId = onboarded();

        mockMvc.perform(as(register(INSTALL_ID, "{\"fcmToken\":\"\"}"), memberId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));

        assertThat(memberDevices.tokensOf(memberId)).isEmpty();
    }

    @Test
    void PUT_513자_토큰_400() throws Exception {
        Long memberId = onboarded();
        String token = "a".repeat(513);

        mockMvc.perform(as(register(INSTALL_ID, "{\"fcmToken\":\"" + token + "\"}"), memberId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
    }

    @Test
    void PUT_잘못된_설치ID_400() throws Exception {
        Long memberId = onboarded();

        for (String installId : new String[] {"bad.id", "a".repeat(65)}) {
            mockMvc.perform(as(register(installId, "{\"fcmToken\":\"token-1\"}"), memberId))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        }
        assertThat(memberDevices.tokensOf(memberId)).isEmpty();
    }

    @Test
    void DELETE_200() throws Exception {
        Long memberId = onboarded();
        memberDeviceRepository.saveAndFlush(MemberDevice.register(memberId, INSTALL_ID, "token-1"));

        mockMvc.perform(as(delete("/api/v1/members/me/devices/" + INSTALL_ID), memberId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").doesNotExist());

        assertThat(memberDevices.tokensOf(memberId)).isEmpty();
    }

    // S15P31E101-362 플랜 T13(꺼진 경우). 기본 설정에서는 시험 발송 경로가 없다
    @Test
    void 시험_발송_경로는_꺼져_있으면_404() throws Exception {
        Long memberId = onboarded();

        mockMvc.perform(as(post("/api/v1/members/me/test-notification"), memberId))
                .andExpect(status().isNotFound());
    }

    @Test
    void 토큰_없으면_401() throws Exception {
        mockMvc.perform(register(INSTALL_ID, "{\"fcmToken\":\"token-1\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
    }

    private static MockHttpServletRequestBuilder register(String installId, String json) {
        return put("/api/v1/members/me/devices/" + installId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json);
    }

    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, Long memberId) {
        String token =
                jwtTokenService.createAccessToken(
                        new AuthenticatedMember(memberId, MemberRole.USER),
                        UUID.randomUUID().toString());
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }

    private Long onboarded() {
        Member member = Member.register(SocialProvider.KAKAO, UUID.randomUUID().toString(), null);
        member.completeOnboarding(
                Nickname.of("꾸기"),
                BodyInfo.of(
                        Gender.MALE,
                        BirthDate.of(LocalDate.of(1995, 5, 5), LocalDate.of(2026, 10, 20)),
                        HeightCm.of(new BigDecimal("175")),
                        MemberWeightKg.of(new BigDecimal("70")),
                        ActivityLevel.MODERATE),
                HealthGoal.MAINTAIN,
                LocalDateTime.of(2026, 10, 20, 9, 0));
        return memberRepository.saveAndFlush(member).getId();
    }
}
