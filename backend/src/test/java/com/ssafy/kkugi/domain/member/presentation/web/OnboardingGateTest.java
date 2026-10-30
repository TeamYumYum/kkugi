package com.ssafy.kkugi.domain.member.presentation.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import com.ssafy.kkugi.global.response.ApiResponse;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import com.ssafy.kkugi.global.security.jwt.RefreshTokenStore;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

// 온보딩 전 회원 차단(REQ-MEMBER-07). 실제 보안 필터와 인터셉터를 태우고, 다른 도메인 API 대신 시험용 보호 경로를 부른다.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(OnboardingGateTest.ProbeController.class)
class OnboardingGateTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenService jwtTokenService;
    @Autowired private MemberRepository memberRepository;

    // 로그아웃이 리프레시 토큰 저장소(Redis)를 부르지 않게 한다
    @MockitoBean private RefreshTokenStore refreshTokenStore;

    @Test
    void 온보딩_전_회원은_403이다() throws Exception {
        Long memberId = save(registered());

        mockMvc.perform(as(get("/api/v1/gate-probe"), memberId))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("MEMBER_NOT_ONBOARDED"));
    }

    @Test
    void 온보딩을_마친_회원은_통과한다() throws Exception {
        Long memberId = save(onboarded());

        mockMvc.perform(as(get("/api/v1/gate-probe"), memberId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value("ok"));
    }

    @Test
    void 온보딩_전_회원도_로그아웃은_할_수_있다() throws Exception {
        Long memberId = save(registered());

        mockMvc.perform(as(post("/api/v1/auth/logout"), memberId)).andExpect(status().isOk());
    }

    @Test
    void 토큰이_없으면_403이_아니라_401이다() throws Exception {
        mockMvc.perform(get("/api/v1/gate-probe"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
    }

    @Test
    void 회원_행이_없으면_403이다() throws Exception {
        mockMvc.perform(as(get("/api/v1/gate-probe"), Long.MAX_VALUE))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("MEMBER_NOT_ONBOARDED"));
    }

    // 플랜 S15P31E101-266 T1. 관리자는 신체 정보를 넣는 온보딩 없이 관리자 API를 부른다
    @Test
    void 온보딩_전_관리자도_관리자_API는_부른다() throws Exception {
        Long adminId = save(registered());

        mockMvc.perform(as(get("/api/v1/admin/gate-probe"), adminId, MemberRole.ADMIN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value("admin-ok"));
    }

    // 플랜 S15P31E101-266 T2. 면제는 관리자 API에만 있고, USER는 온보딩 확인 전에 역할에서 막힌다
    @Test
    void 관리자_API_밖과_USER는_그대로_막힌다() throws Exception {
        Long adminId = save(registered());
        Long userId = save(registered());
        Long onboardedUserId = save(onboarded());

        mockMvc.perform(as(get("/api/v1/gate-probe"), adminId, MemberRole.ADMIN))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("MEMBER_NOT_ONBOARDED"));
        mockMvc.perform(as(get("/api/v1/gate-probe"), userId))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("MEMBER_NOT_ONBOARDED"));
        for (Long id : new Long[] {userId, onboardedUserId}) {
            mockMvc.perform(as(get("/api/v1/admin/gate-probe"), id))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
        }
    }

    // S15P31E101-282 플랜 T14. 탈퇴 뒤 다른 기기에 남은 액세스 토큰이 데이터를 새로 쓰지 못한다
    @Test
    void 탈퇴한_회원의_토큰은_게이트에서_막힌다() throws Exception {
        Member member = onboarded();
        member.withdraw(LocalDateTime.of(2026, 10, 27, 9, 0));
        Long memberId = save(member);

        mockMvc.perform(as(get("/api/v1/gate-probe"), memberId))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("MEMBER_WITHDRAWN"));
    }

    // 플랜 T15. 온보딩 전 회원도 탈퇴할 수 있다(REQ-MEMBER-10)
    @Test
    void 온보딩_전_회원도_탈퇴_경로는_통과한다() throws Exception {
        Long memberId = save(registered());

        mockMvc.perform(as(delete("/api/v1/members/me"), memberId)).andExpect(status().isOk());
    }

    // S15P31E101-282 리뷰 U3(플랜 T21). 관리자 API는 온보딩 검사에서 빠지지만 탈퇴한 관리자의 남은 토큰은 막는다
    @Test
    void 탈퇴한_관리자의_토큰은_관리자_API에서_막힌다() throws Exception {
        Member admin = registered();
        admin.withdraw(LocalDateTime.of(2026, 10, 27, 9, 0));
        Long adminId = save(admin);

        mockMvc.perform(as(get("/api/v1/admin/gate-probe"), adminId, MemberRole.ADMIN))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("MEMBER_WITHDRAWN"));
    }

    // S15P31E101-361 플랜 T23. 기기 API는 게이트 안에 있어 온보딩 전 회원은 등록할 수 없다(U1 A안)
    @Test
    void 기기_API는_온보딩_전_회원을_막는다() throws Exception {
        Long memberId = save(registered());

        mockMvc.perform(as(deviceRegistration(), memberId))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("MEMBER_NOT_ONBOARDED"));
    }

    // S15P31E101-361 플랜 T24. 탈퇴한 회원의 남은 토큰으로는 기기를 등록할 수 없다
    @Test
    void 기기_API는_탈퇴_회원을_막는다() throws Exception {
        Member member = onboarded();
        member.withdraw(LocalDateTime.of(2026, 10, 27, 9, 0));
        Long memberId = save(member);

        mockMvc.perform(as(deviceRegistration(), memberId))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("MEMBER_WITHDRAWN"));
    }

    private static MockHttpServletRequestBuilder deviceRegistration() {
        return put("/api/v1/members/me/devices/install-x")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"fcmToken\":\"token-1\"}");
    }

    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, Long memberId) {
        return as(request, memberId, MemberRole.USER);
    }

    private MockHttpServletRequestBuilder as(
            MockHttpServletRequestBuilder request, Long memberId, MemberRole role) {
        String token =
                jwtTokenService.createAccessToken(
                        new AuthenticatedMember(memberId, role), UUID.randomUUID().toString());
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }

    private Long save(Member member) {
        return memberRepository.saveAndFlush(member).getId();
    }

    private static Member registered() {
        return Member.register(SocialProvider.KAKAO, UUID.randomUUID().toString(), null);
    }

    private static Member onboarded() {
        Member member = registered();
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
        return member;
    }

    @TestConfiguration
    @RestController
    static class ProbeController {

        @GetMapping("/api/v1/gate-probe")
        ResponseEntity<ApiResponse<String>> probe() {
            return ResponseEntity.ok(ApiResponse.ok("ok"));
        }

        @GetMapping("/api/v1/admin/gate-probe")
        ResponseEntity<ApiResponse<String>> adminProbe() {
            return ResponseEntity.ok(ApiResponse.ok("admin-ok"));
        }
    }
}
