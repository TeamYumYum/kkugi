package com.ssafy.kkugi.domain.member.presentation;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.member.application.TestNotificationSender;
import com.ssafy.kkugi.domain.member.model.ActivityLevel;
import com.ssafy.kkugi.domain.member.model.BirthDate;
import com.ssafy.kkugi.domain.member.model.BodyInfo;
import com.ssafy.kkugi.domain.member.model.Gender;
import com.ssafy.kkugi.domain.member.model.HealthGoal;
import com.ssafy.kkugi.domain.member.model.HeightCm;
import com.ssafy.kkugi.domain.member.model.Member;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

// S15P31E101-362 플랜 T13(켜진 경우). 설정을 켠 문맥에서만 경로가 있고, 로그인한 회원 자기 폰에만 보낸다.
@SpringBootTest(properties = "kkugi.fcm.test-send-enabled=true")
@AutoConfigureMockMvc
@Transactional
class TestNotificationControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenService jwtTokenService;
    @Autowired private MemberRepository memberRepository;
    @MockitoBean private TestNotificationSender sender;

    @Test
    void 켜져_있으면_자기_폰에만_보낸다() throws Exception {
        Long memberId = onboarded();
        String token =
                jwtTokenService.createAccessToken(
                        new AuthenticatedMember(memberId, MemberRole.USER),
                        UUID.randomUUID().toString());

        mockMvc.perform(
                        post("/api/v1/members/me/test-notification")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        verify(sender).sendTo(memberId);
    }

    // 리뷰 V7. 이 경로는 온보딩 게이트 안에 있어 온보딩 전 회원은 403이고 보내지 않는다
    @Test
    void 온보딩_전_회원은_403이다() throws Exception {
        Long memberId =
                memberRepository
                        .saveAndFlush(
                                Member.register(
                                        SocialProvider.KAKAO, UUID.randomUUID().toString(), null))
                        .getId();
        String token =
                jwtTokenService.createAccessToken(
                        new AuthenticatedMember(memberId, MemberRole.USER),
                        UUID.randomUUID().toString());

        mockMvc.perform(
                        post("/api/v1/members/me/test-notification")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("MEMBER_NOT_ONBOARDED"));

        verifyNoInteractions(sender);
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
