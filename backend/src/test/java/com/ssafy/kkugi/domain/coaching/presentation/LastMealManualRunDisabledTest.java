package com.ssafy.kkugi.domain.coaching.presentation;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.coaching.application.LastMealManualRunService;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

// 플랜 S15P31E101-671 T1. 설정을 켜지 않은 서버(기본)에는 경로가 없고 추천도 만들지 않는다.
@SpringBootTest
@AutoConfigureMockMvc
class LastMealManualRunDisabledTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenService jwtTokenService;
    @MockitoBean private MemberOnboardingStatus onboardingStatus;
    @MockitoBean private LastMealManualRunService service;

    @Test
    void 꺼지면_경로가_없다() throws Exception {
        given(onboardingStatus.isOnboarded(anyLong())).willReturn(true);
        String token =
                jwtTokenService.createAccessToken(
                        new AuthenticatedMember(1L, MemberRole.ADMIN),
                        UUID.randomUUID().toString());

        mockMvc.perform(
                        post(LastMealManualRunControllerTest.PATH)
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(LastMealManualRunControllerTest.body(96_201L)))
                .andExpect(status().isNotFound());
        verify(service, never()).run(anyLong());
    }
}
