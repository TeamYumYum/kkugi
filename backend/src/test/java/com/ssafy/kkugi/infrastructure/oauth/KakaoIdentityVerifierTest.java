package com.ssafy.kkugi.infrastructure.oauth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withUnauthorizedRequest;

import com.ssafy.kkugi.domain.member.application.SocialIdentity;
import com.ssafy.kkugi.domain.member.model.SocialProvider;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

// 플랜 T15~T16. 카카오 사용자 정보 API 응답을 신원으로 바꾸고, 카카오의 오류 본문은 밖으로 내보내지 않는다.
class KakaoIdentityVerifierTest {

    private static final String USER_INFO_URI = OAuthTestProperties.KAKAO_USER_INFO_URI;
    private static final String KAKAO_ERROR_BODY =
            "{\"msg\":\"this access token does not exist\",\"code\":-401}";

    private MockRestServiceServer server;
    private KakaoIdentityVerifier verifier;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        verifier = new KakaoIdentityVerifier(builder, OAuthTestProperties.with("client-1"));
    }

    @Test
    void returnsIdentityFromUserMe() {
        server.expect(requestTo(USER_INFO_URI))
                .andExpect(header("Authorization", "Bearer kakao-access"))
                .andRespond(
                        withSuccess(
                                "{\"id\":12345,\"kakao_account\":{\"email\":\"a@b.c\"}}",
                                MediaType.APPLICATION_JSON));

        SocialIdentity identity = verifier.verify("kakao-access");

        assertThat(identity).isEqualTo(new SocialIdentity(SocialProvider.KAKAO, "12345", "a@b.c"));
        server.verify();
    }

    @Test
    void emailIsNullWhenNotConsented() {
        server.expect(requestTo(USER_INFO_URI))
                .andRespond(
                        withSuccess(
                                "{\"id\":12345,\"kakao_account\":{}}", MediaType.APPLICATION_JSON));

        assertThat(verifier.verify("kakao-access").email()).isNull();
    }

    @Test
    void missingIdIsTokenError() {
        server.expect(requestTo(USER_INFO_URI))
                .andRespond(withSuccess("{\"kakao_account\":{}}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> verifier.verify("kakao-access"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.AUTH_SOCIAL_TOKEN_INVALID);
    }

    @Test
    void invalidTokenBecomesBusinessExceptionWithoutProviderBody() {
        server.expect(requestTo(USER_INFO_URI))
                .andRespond(
                        withUnauthorizedRequest()
                                .contentType(MediaType.APPLICATION_JSON)
                                .body(KAKAO_ERROR_BODY));

        assertThatThrownBy(() -> verifier.verify("expired"))
                .isInstanceOf(BusinessException.class)
                .satisfies(
                        e -> {
                            assertThat(((BusinessException) e).getErrorCode())
                                    .isEqualTo(ErrorCode.AUTH_SOCIAL_TOKEN_INVALID);
                            // provider의 오류 본문은 밖으로 나가지 않는다(API 규약 12장과 같은 원칙)
                            assertThat(e.getMessage()).doesNotContain("this access token");
                            assertThat(e.getMessage()).doesNotContain("-401");
                        });
    }

    @Test
    void providerOutageIsInternalErrorNotTokenError() {
        server.expect(requestTo(USER_INFO_URI)).andRespond(withServerError());

        assertThatThrownBy(() -> verifier.verify("kakao-access"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INTERNAL_ERROR);
    }
}
