package com.ssafy.kkugi.domain.coaching.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.coaching.application.WeeklyReportNotifier;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportRepository;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

// 플랜 S15P31E101-520 T3. 설정을 켜지 않은 서버(기본)에는 경로가 없다.
@SpringBootTest
@AutoConfigureMockMvc
class WeeklyReportManualRunDisabledTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenService jwtTokenService;
    @MockitoBean private MemberOnboardingStatus onboardingStatus;
    @MockitoBean private WeeklyReportNotifier notifier;
    @Autowired private WeeklyReportRepository reports;

    @Test
    void 꺼지면_경로가_없다() throws Exception {
        given(onboardingStatus.isOnboarded(anyLong())).willReturn(true);
        String token =
                jwtTokenService.createAccessToken(
                        new AuthenticatedMember(1L, MemberRole.ADMIN),
                        UUID.randomUUID().toString());

        mockMvc.perform(
                        post(WeeklyReportManualRunControllerTest.PATH)
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        WeeklyReportManualRunControllerTest.body(
                                                95_401L, "2026-10-26")))
                .andExpect(status().isNotFound());
        verify(notifier, never()).notifyArrival(anyLong(), any());
        // 리뷰 X6: 꺼진 서버에서는 리포트도 만들지 않는다
        assertThat(reports.findByMemberIdAndWeekStartDate(95_401L, LocalDate.of(2026, 10, 26)))
                .isEmpty();
    }
}
