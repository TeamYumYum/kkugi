package com.ssafy.kkugi.domain.member.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.member.model.ActivityLevel;
import com.ssafy.kkugi.domain.member.model.BirthDate;
import com.ssafy.kkugi.domain.member.model.BodyInfo;
import com.ssafy.kkugi.domain.member.model.Gender;
import com.ssafy.kkugi.domain.member.model.HealthGoal;
import com.ssafy.kkugi.domain.member.model.HeightCm;
import com.ssafy.kkugi.domain.member.model.Member;
import com.ssafy.kkugi.domain.member.model.MemberNotification;
import com.ssafy.kkugi.domain.member.model.MemberNotificationRepository;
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
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

// S15P31E101-603 플랜 T9~T15. /api/v1/members/me/notifications의 응답 형식(API 규약 4장), 남의 알림 차단, 온보딩 게이트.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class MemberNotificationControllerTest {

    private static final String PATH = "/api/v1/members/me/notifications";

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenService jwtTokenService;
    @Autowired private MemberRepository memberRepository;
    @Autowired private MemberNotificationRepository notificationRepository;

    // T9
    @Test
    void 목록은_최신순으로_페이지를_나눈다() throws Exception {
        Long memberId = onboarded();
        save(memberId, "WEEKLY_REPORT:2026-11-02", LocalDateTime.of(2026, 11, 9, 9, 0));
        save(memberId, "LAST_MEAL:2026-11-09", LocalDateTime.of(2026, 11, 9, 18, 0));
        save(memberId, "LAST_MEAL:2026-11-10", LocalDateTime.of(2026, 11, 10, 18, 0));

        mockMvc.perform(as(get(PATH).param("size", "2"), memberId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.items.length()").value(2))
                .andExpect(jsonPath("$.data.items[0].type").value("LAST_MEAL"))
                .andExpect(jsonPath("$.data.items[0].title").value("제목"))
                .andExpect(jsonPath("$.data.items[0].body").value("본문"))
                .andExpect(jsonPath("$.data.items[0].data.date").value("2026-11-10"))
                .andExpect(jsonPath("$.data.items[0].sentAt").value("2026-11-10T18:00:00+09:00"))
                .andExpect(jsonPath("$.data.items[0].read").value(false))
                .andExpect(jsonPath("$.data.items[1].sentAt").value("2026-11-09T18:00:00+09:00"))
                .andExpect(jsonPath("$.data.page").value(0))
                .andExpect(jsonPath("$.data.size").value(2))
                .andExpect(jsonPath("$.data.totalElements").value(3));
    }

    // T10
    @Test
    void 목록에는_내_알림만_보인다() throws Exception {
        Long memberId = onboarded();
        Long otherId = onboarded();
        save(otherId, "LAST_MEAL:2026-11-10", LocalDateTime.of(2026, 11, 10, 18, 0));

        mockMvc.perform(as(get(PATH), memberId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(0))
                .andExpect(jsonPath("$.data.totalElements").value(0));
    }

    @Test
    void 범위_밖_size는_400() throws Exception {
        Long memberId = onboarded();

        mockMvc.perform(as(get(PATH).param("size", "101"), memberId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
    }

    // T11
    @Test
    void 안_읽은_수() throws Exception {
        Long memberId = onboarded();
        save(memberId, "LAST_MEAL:2026-11-09", LocalDateTime.of(2026, 11, 9, 18, 0));
        save(memberId, "LAST_MEAL:2026-11-10", LocalDateTime.of(2026, 11, 10, 18, 0));
        save(memberId, "WEEKLY_REPORT:2026-11-02", LocalDateTime.of(2026, 11, 9, 9, 0))
                .markRead(LocalDateTime.of(2026, 11, 9, 10, 0));
        notificationRepository.flush();

        mockMvc.perform(as(get(PATH + "/unread-count"), memberId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.unreadCount").value(2));
    }

    // T12
    @Test
    void 읽음_처리() throws Exception {
        Long memberId = onboarded();
        Long id =
                save(memberId, "LAST_MEAL:2026-11-10", LocalDateTime.of(2026, 11, 10, 18, 0))
                        .getId();

        mockMvc.perform(as(post(PATH + "/" + id + "/read"), memberId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").doesNotExist());
        // 다시 불러도 그대로 성공한다
        mockMvc.perform(as(post(PATH + "/" + id + "/read"), memberId)).andExpect(status().isOk());

        assertThat(notificationRepository.findById(id)).get().matches(MemberNotification::isRead);
    }

    // T13
    @Test
    void 남의_알림을_읽음으로_하면_404() throws Exception {
        Long memberId = onboarded();
        Long otherId = onboarded();
        Long id =
                save(otherId, "LAST_MEAL:2026-11-10", LocalDateTime.of(2026, 11, 10, 18, 0))
                        .getId();

        mockMvc.perform(as(post(PATH + "/" + id + "/read"), memberId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"));

        assertThat(notificationRepository.findById(id)).get().matches(each -> !each.isRead());
    }

    // T14
    @Test
    void 모두_읽음() throws Exception {
        Long memberId = onboarded();
        Long otherId = onboarded();
        save(memberId, "LAST_MEAL:2026-11-09", LocalDateTime.of(2026, 11, 9, 18, 0));
        save(memberId, "LAST_MEAL:2026-11-10", LocalDateTime.of(2026, 11, 10, 18, 0));
        Long otherNotification =
                save(otherId, "LAST_MEAL:2026-11-10", LocalDateTime.of(2026, 11, 10, 18, 0))
                        .getId();

        mockMvc.perform(as(post(PATH + "/read-all"), memberId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").doesNotExist());

        mockMvc.perform(as(get(PATH + "/unread-count"), memberId))
                .andExpect(jsonPath("$.data.unreadCount").value(0));
        assertThat(notificationRepository.findById(otherNotification))
                .get()
                .matches(each -> !each.isRead());
    }

    // T15
    @Test
    void 온보딩_전_회원은_403() throws Exception {
        Member member = Member.register(SocialProvider.KAKAO, UUID.randomUUID().toString(), null);
        Long memberId = memberRepository.saveAndFlush(member).getId();

        mockMvc.perform(as(get(PATH), memberId))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("MEMBER_NOT_ONBOARDED"));
    }

    @Test
    void 토큰_없으면_401() throws Exception {
        mockMvc.perform(get(PATH + "/unread-count"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
    }

    private MemberNotification save(Long memberId, String key, LocalDateTime sentAt) {
        String date = key.substring(key.indexOf(':') + 1);
        return notificationRepository.saveAndFlush(
                MemberNotification.sent(memberId, key, "제목", "본문", Map.of("date", date), sentAt));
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
