package com.ssafy.kkugi.infrastructure.oauth;

import com.ssafy.kkugi.domain.member.application.SocialIdentity;
import com.ssafy.kkugi.domain.member.application.SocialIdentityVerifier;
import com.ssafy.kkugi.domain.member.model.SocialProvider;
import com.ssafy.kkugi.global.properties.OAuthProperties;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;

/**
 * 카카오 사용자 정보 API로 액세스 토큰을 확인한다. 응답의 {@code id}가 회원 번호, {@code kakao_account.email}이 이메일(동의한 경우)이다.
 */
@Component
public class KakaoIdentityVerifier implements SocialIdentityVerifier {

    private final RestClient client;
    private final String userInfoUri;

    public KakaoIdentityVerifier(
            RestClient.Builder oauthRestClientBuilder, OAuthProperties properties) {
        this.client = oauthRestClientBuilder.build();
        this.userInfoUri = properties.kakao().userInfoUri();
    }

    @Override
    public SocialProvider provider() {
        return SocialProvider.KAKAO;
    }

    @Override
    public SocialIdentity verify(String providerToken) {
        JsonNode body;
        try {
            body =
                    client.get()
                            .uri(userInfoUri)
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + providerToken)
                            .retrieve()
                            .body(JsonNode.class);
        } catch (RestClientException e) {
            throw ProviderResponses.translate(e);
        }
        String providerUserId = ProviderResponses.requiredText(body, "id");
        String email = ProviderResponses.optionalText(body.path("kakao_account").path("email"));
        return new SocialIdentity(SocialProvider.KAKAO, providerUserId, email);
    }
}
