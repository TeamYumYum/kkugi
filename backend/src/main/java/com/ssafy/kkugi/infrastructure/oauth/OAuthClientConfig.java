package com.ssafy.kkugi.infrastructure.oauth;

import com.ssafy.kkugi.global.properties.OAuthProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * provider 호출용 HTTP 클라이언트 빌더. 연결·응답 타임아웃을 둬 provider가 멈춰도 요청 스레드가 묶이지 않게 한다. 테스트는 같은 빌더에 {@code
 * MockRestServiceServer}를 묶는다.
 */
@Configuration
@EnableConfigurationProperties(OAuthProperties.class)
public class OAuthClientConfig {

    @Bean
    public RestClient.Builder oauthRestClientBuilder(OAuthProperties properties) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(properties.connectTimeout());
        requestFactory.setReadTimeout(properties.readTimeout());
        return RestClient.builder().requestFactory(requestFactory);
    }
}
