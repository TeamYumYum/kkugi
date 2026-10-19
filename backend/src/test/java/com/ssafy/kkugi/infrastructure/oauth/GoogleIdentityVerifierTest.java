package com.ssafy.kkugi.infrastructure.oauth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.ssafy.kkugi.domain.member.application.SocialIdentity;
import com.ssafy.kkugi.domain.member.model.SocialProvider;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

// 플랜 T17~T18. 구글 ID 토큰 검증 응답의 aud가 우리 클라이언트 ID와 같을 때만 신원으로 인정한다.
class GoogleIdentityVerifierTest {

    private static final String TOKEN_INFO_URI = OAuthTestProperties.GOOGLE_TOKEN_INFO_URI;
    private static final String CLIENT_ID = "client-1.apps.googleusercontent.test";

    private MockRestServiceServer server;
    private RestClient.Builder builder;

    @BeforeEach
    void setUp() {
        builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
    }

    @Test
    void returnsIdentityWhenAudienceMatches() {
        GoogleIdentityVerifier verifier = verifier(CLIENT_ID);
        server.expect(requestTo(Matchers.startsWith(TOKEN_INFO_URI)))
                .andExpect(queryParam("id_token", "google-id-token"))
                .andRespond(
                        withSuccess(
                                "{\"aud\":\""
                                        + CLIENT_ID
                                        + "\",\"sub\":\"1089\",\"email\":\"g@b.c\"}",
                                MediaType.APPLICATION_JSON));

        SocialIdentity identity = verifier.verify("google-id-token");

        assertThat(identity).isEqualTo(new SocialIdentity(SocialProvider.GOOGLE, "1089", "g@b.c"));
        server.verify();
    }

    @Test
    void rejectsWrongAudience() {
        GoogleIdentityVerifier verifier = verifier(CLIENT_ID);
        server.expect(requestTo(Matchers.startsWith(TOKEN_INFO_URI)))
                .andRespond(
                        withSuccess(
                                "{\"aud\":\"someone-else\",\"sub\":\"1089\"}",
                                MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> verifier.verify("google-id-token"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.AUTH_SOCIAL_TOKEN_INVALID);
    }

    @Test
    void invalidTokenResponseBecomesBusinessException() {
        GoogleIdentityVerifier verifier = verifier(CLIENT_ID);
        server.expect(requestTo(Matchers.startsWith(TOKEN_INFO_URI)))
                .andRespond(
                        withBadRequest()
                                .contentType(MediaType.APPLICATION_JSON)
                                .body("{\"error\":\"invalid_token\"}"));

        assertThatThrownBy(() -> verifier.verify("garbage"))
                .isInstanceOf(BusinessException.class)
                .satisfies(
                        e -> {
                            assertThat(((BusinessException) e).getErrorCode())
                                    .isEqualTo(ErrorCode.AUTH_SOCIAL_TOKEN_INVALID);
                            assertThat(e.getMessage()).doesNotContain("invalid_token");
                        });
    }

    @Test
    void rejectsWhenClientIdIsNotConfigured() {
        GoogleIdentityVerifier verifier = verifier("");

        assertThatThrownBy(() -> verifier.verify("google-id-token"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.AUTH_SOCIAL_TOKEN_INVALID);
        server.verify();
    }

    private GoogleIdentityVerifier verifier(String clientId) {
        return new GoogleIdentityVerifier(builder, OAuthTestProperties.with(clientId));
    }
}
