package com.ssafy.kkugi.domain.member.event;

import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.coaching.model.WeightRecordRepository;
import com.ssafy.kkugi.domain.member.application.MemberClock;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingService;
import com.ssafy.kkugi.domain.member.application.ProfileCommand;
import com.ssafy.kkugi.domain.member.model.ActivityLevel;
import com.ssafy.kkugi.domain.member.model.Gender;
import com.ssafy.kkugi.domain.member.model.HealthGoal;
import com.ssafy.kkugi.domain.member.model.Member;
import com.ssafy.kkugi.domain.member.model.MemberRepository;
import com.ssafy.kkugi.domain.member.model.SocialProvider;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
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

// 플랜 S15P31E101-230 T10·T11. 체중 기록 API로 오늘 체중을 기록하면 커밋 뒤 프로필 몸무게가 그 값이 되고, 지난 날짜 기록은 프로필을 바꾸지 않는다.
// 클래스를 트랜잭션으로 감싸지 않는다. 감싸면 커밋이 없어 핸들러가 돌지 않아 T11이 거짓으로 통과한다. T11은 먼저 T10과 같은 반영을 확인한다.
@SpringBootTest
@AutoConfigureMockMvc
class WeightProfileSyncIntegrationTest {

    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Seoul"));
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 10, 20, 9, 0);

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenService jwtTokenService;
    @Autowired private MemberOnboardingService onboardingService;
    @Autowired private MemberRepository memberRepository;
    @Autowired private WeightRecordRepository weightRecordRepository;
    @MockitoBean private MemberClock clock;

    private Long memberId;

    @BeforeEach
    void onboarded() {
        given(clock.now()).willReturn(NOW);
        given(clock.today()).willReturn(NOW.toLocalDate());
        memberId =
                memberRepository
                        .saveAndFlush(
                                Member.register(
                                        SocialProvider.KAKAO, UUID.randomUUID().toString(), null))
                        .getId();
        onboardingService.completeOnboarding(
                memberId,
                new ProfileCommand(
                        "꾸기",
                        HealthGoal.LOSE,
                        Gender.FEMALE,
                        LocalDate.of(1995, 5, 5),
                        new BigDecimal("165"),
                        new BigDecimal("70"),
                        ActivityLevel.LIGHT));
    }

    @AfterEach
    void cleanUp() {
        weightRecordRepository
                .findByMemberIdAndRecordedOnBetweenOrderByRecordedOnAsc(
                        memberId, TODAY.minusDays(7), TODAY)
                .forEach(weightRecordRepository::delete);
    }

    @Test
    void recordTodayUpdatesProfile() throws Exception {
        record(TODAY, "64.5");

        mockMvc.perform(as(get("/api/v1/members/me/profile")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.weightKg").value(64.5));
    }

    @Test
    void pastDateDoesNotUpdateProfile() throws Exception {
        record(TODAY, "64.5");
        mockMvc.perform(as(get("/api/v1/members/me/profile")))
                .andExpect(jsonPath("$.data.weightKg").value(64.5));

        record(TODAY.minusDays(1), "70.0");

        mockMvc.perform(as(get("/api/v1/members/me/profile")))
                .andExpect(jsonPath("$.data.weightKg").value(64.5));
    }

    private void record(LocalDate day, String weightKg) throws Exception {
        mockMvc.perform(
                        as(put("/api/v1/weight-records/" + day))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"weightKg\": " + weightKg + "}"))
                .andExpect(status().is2xxSuccessful());
    }

    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request) {
        String token =
                jwtTokenService.createAccessToken(
                        new AuthenticatedMember(memberId, MemberRole.USER),
                        UUID.randomUUID().toString());
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }
}
