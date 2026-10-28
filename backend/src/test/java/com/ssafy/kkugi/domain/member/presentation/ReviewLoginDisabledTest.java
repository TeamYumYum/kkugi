package com.ssafy.kkugi.domain.member.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.then;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.member.model.MemberRepository;
import com.ssafy.kkugi.global.security.jwt.AuthTokenService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

// 플랜 S15P31E101-312 T4. 비밀번호 설정이 없는 환경(테스트 기본 설정)에서는 심사용 로그인이 404로 닫힌다(docs/design/auth.md 5.7절)
@SpringBootTest
@AutoConfigureMockMvc
class ReviewLoginDisabledTest {

    @Autowired private MockMvc mockMvc;
    @MockitoBean private AuthTokenService authTokenService;
    @Autowired private MemberRepository memberRepository;

    // T4
    @Test
    void 비밀번호_설정이_없으면_404다() throws Exception {
        long before = memberRepository.count();

        mockMvc.perform(
                        post("/api/v1/auth/login/review")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"loginId\":\"test\",\"password\":\"test\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"));

        assertThat(memberRepository.count()).isEqualTo(before);
        then(authTokenService).shouldHaveNoInteractions();
    }
}
