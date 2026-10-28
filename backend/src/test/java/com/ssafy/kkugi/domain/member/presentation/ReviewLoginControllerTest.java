package com.ssafy.kkugi.domain.member.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.member.application.MemberWithdrawer;
import com.ssafy.kkugi.domain.member.model.MemberRepository;
import com.ssafy.kkugi.domain.member.model.SocialProvider;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.AuthTokenService;
import com.ssafy.kkugi.global.security.jwt.TokenPair;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// 플랜 S15P31E101-312 T1~T3, T5~T7. 보안 필터를 켠 채 실제 DB(H2)로 심사용 로그인을 부른다(docs/design/auth.md 5.7절).
// 토큰 발급은 Redis를 쓰므로 가짜로 둔다. 심사 계정은 한 개라 테스트끼리 회원 행을 나눠 쓰고, 탈퇴 테스트가 있으므로
// 회원 ID의 절대값이 아니라 같음과 다름만 본다.
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "kkugi.auth.review-login-password=pw-1234")
class ReviewLoginControllerTest {

    private static final String PATH = "/api/v1/auth/login/review";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired private MockMvc mockMvc;
    @Autowired private MemberRepository memberRepository;
    @Autowired private MemberWithdrawer memberWithdrawer;
    @MockitoBean private AuthTokenService authTokenService;

    @BeforeEach
    void tokens() {
        given(authTokenService.issue(any()))
                .willReturn(new TokenPair("access", "refresh", MemberRole.USER));
    }

    // T1
    @Test
    void 맞는_아이디와_비밀번호면_토큰을_준다() throws Exception {
        login("test", "pw-1234")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").value("access"))
                .andExpect(jsonPath("$.data.refreshToken").value("refresh"))
                .andExpect(jsonPath("$.data.onboarded").value(false))
                .andExpect(jsonPath("$.data.memberId").isNumber());

        assertThat(memberRepository.findBySocialIdentity(SocialProvider.REVIEW, "test"))
                .isPresent();
    }

    // T2
    @Test
    void 비밀번호가_틀리면_401이다() throws Exception {
        long before = memberRepository.count();

        login("test", "wrong")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("AUTH_REVIEW_LOGIN_INVALID"));

        assertThat(memberRepository.count()).isEqualTo(before);
    }

    // T3
    @Test
    void 아이디가_틀리면_401이다() throws Exception {
        login("admin", "pw-1234")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("AUTH_REVIEW_LOGIN_INVALID"));
    }

    // T5
    @Test
    void 같은_계정으로_다시_로그인하면_같은_회원이다() throws Exception {
        long first = memberId(login("test", "pw-1234"));
        long second = memberId(login("test", "pw-1234"));

        assertThat(second).isEqualTo(first);
    }

    // T6. 탈퇴는 API 대신 같은 유스케이스(MemberWithdrawer)를 부른다. 탈퇴 API는 온보딩 게이트를 지나야 해서 온보딩까지 거쳐야 한다
    @Test
    void 탈퇴한_뒤_다시_로그인하면_새_회원이다() throws Exception {
        long before = memberId(login("test", "pw-1234"));
        memberWithdrawer.withdraw(before);

        ResultActions again = login("test", "pw-1234");

        again.andExpect(status().isOk()).andExpect(jsonPath("$.data.onboarded").value(false));
        assertThat(memberId(again)).isNotEqualTo(before);
    }

    // T7
    @Test
    void 빈_값이면_400이다() throws Exception {
        login("", "")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
    }

    private ResultActions login(String loginId, String password) throws Exception {
        String body =
                JSON.writeValueAsString(
                        JSON.createObjectNode().put("loginId", loginId).put("password", password));
        return mockMvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static long memberId(ResultActions result) throws Exception {
        JsonNode root = JSON.readTree(result.andReturn().getResponse().getContentAsString());
        return root.path("data").path("memberId").asLong();
    }
}
