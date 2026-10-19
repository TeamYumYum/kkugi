package com.ssafy.kkugi.global.security.jwt;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.nimbusds.jose.proc.SecurityContext;
import com.ssafy.kkugi.global.properties.AuthProperties;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.List;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/**
 * JWT 발급·검증 빈(ADR-0019). HS256 대칭키 하나로 발급하고 검증한다.
 *
 * <p>리소스 서버가 쓰는 {@link JwtDecoder}는 {@code typ=access}만 통과시킨다. 리프레시 토큰은 {@link JwtTokenService}가 별도
 * 디코더로 읽는다.
 */
@Configuration
@EnableConfigurationProperties(AuthProperties.class)
public class JwtConfig {

    static final String HMAC_ALGORITHM = "HmacSHA256";

    /** HS256 키의 최소 길이(바이트). 메시지에 키 값을 싣지 않는다(Secret 규칙 2장). */
    static final int MIN_SECRET_BYTES = 32;

    @Bean
    public SecretKey jwtSecretKey(AuthProperties properties) {
        byte[] secret = properties.jwtSecret().getBytes(StandardCharsets.UTF_8);
        if (secret.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException(
                    "kkugi.auth.jwt-secret(AUTH_JWT_SECRET)은 " + MIN_SECRET_BYTES + "바이트 이상이어야 한다");
        }
        return new SecretKeySpec(secret, HMAC_ALGORITHM);
    }

    @Bean
    public JwtEncoder jwtEncoder(SecretKey jwtSecretKey) {
        return new NimbusJwtEncoder(new ImmutableSecret<SecurityContext>(jwtSecretKey));
    }

    /** 보호 API용 디코더. 서명·만료와 함께 {@code typ=access}를 확인해 리프레시 토큰으로는 API를 부르지 못하게 한다. */
    @Bean
    public JwtDecoder jwtDecoder(SecretKey jwtSecretKey) {
        return decoderFor(jwtSecretKey, JwtClaims.TYPE_ACCESS);
    }

    @Bean
    public Clock authClock() {
        return Clock.systemUTC();
    }

    static NimbusJwtDecoder decoderFor(SecretKey secretKey, String tokenType) {
        NimbusJwtDecoder decoder =
                NimbusJwtDecoder.withSecretKey(secretKey).macAlgorithm(MacAlgorithm.HS256).build();
        List<OAuth2TokenValidator<Jwt>> validators =
                List.of(new JwtClaimValidator<String>(JwtClaims.TYPE, tokenType::equals));
        decoder.setJwtValidator(JwtValidators.createDefaultWithValidators(validators));
        return decoder;
    }
}
