package com.ssafy.kkugi.infrastructure.oauth;

import com.ssafy.kkugi.domain.member.application.SocialIdentity;
import com.ssafy.kkugi.domain.member.application.SocialIdentityVerifier;
import com.ssafy.kkugi.domain.member.model.SocialProvider;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import com.ssafy.kkugi.global.properties.OAuthProperties;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;

/**
 * 구글 ID 토큰 검증 엔드포인트로 토큰을 확인한다. 응답의 {@code aud}가 우리 클라이언트 ID와 같아야 하고, {@code sub}가 사용자 ID다. 클라이언트
 * ID가 설정되지 않은 환경에서는 구글 로그인을 거부한다.
 */
@Component
public class GoogleIdentityVerifier implements SocialIdentityVerifier {

    private final RestClient client;
    private final String tokenInfoUri;
    private final String clientId;

    public GoogleIdentityVerifier(
            RestClient.Builder oauthRestClientBuilder, OAuthProperties properties) {
        this.client = oauthRestClientBuilder.build();
        this.tokenInfoUri = properties.google().tokenInfoUri();
        this.clientId = properties.google().clientId();
    }

    @Override
    public SocialProvider provider() {
        return SocialProvider.GOOGLE;
    }

    @Override
    public SocialIdentity verify(String providerToken) {
        if (clientId == null || clientId.isBlank()) {
            throw new BusinessException(ErrorCode.AUTH_SOCIAL_TOKEN_INVALID);
        }
        JsonNode body;
        try {
            body =
                    client.get()
                            .uri(
                                    tokenInfoUri,
                                    uri -> uri.queryParam("id_token", providerToken).build())
                            .retrieve()
                            .body(JsonNode.class);
        } catch (RestClientException e) {
            throw ProviderResponses.translate(e);
        }
        String audience = ProviderResponses.requiredText(body, "aud");
        if (!clientId.equals(audience)) {
            throw new BusinessException(ErrorCode.AUTH_SOCIAL_TOKEN_INVALID);
        }
        String providerUserId = ProviderResponses.requiredText(body, "sub");
        String email = ProviderResponses.optionalText(body.path("email"));
        return new SocialIdentity(SocialProvider.GOOGLE, providerUserId, email);
    }
}
