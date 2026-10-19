package com.ssafy.kkugi.global.properties;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.global.security.jwt.JwtConfig;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

// 플랜 T19. 서명 키가 없거나 짧으면 기동이 실패한다(Secret 규칙 2장: Secret 없이는 실행하지 않는다).
class AuthPropertiesTest {

    private final ApplicationContextRunner runner =
            new ApplicationContextRunner().withUserConfiguration(JwtConfig.class);

    @Test
    void failsWithoutJwtSecret() {
        runner.withPropertyValues("kkugi.auth.jwt-secret=")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void failsWithShortJwtSecret() {
        runner.withPropertyValues("kkugi.auth.jwt-secret=too-short")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void bindsDefaultsWhenOnlySecretIsGiven() {
        runner.withPropertyValues(
                        "kkugi.auth.jwt-secret=test-only-jwt-secret-not-for-production-0123456789")
                .run(
                        context -> {
                            assertThat(context).hasNotFailed();
                            AuthProperties properties = context.getBean(AuthProperties.class);
                            assertThat(properties.accessTtlMinutes()).isEqualTo(30);
                            assertThat(properties.refreshTtlDays()).isEqualTo(14);
                            assertThat(properties.devLoginEnabled()).isFalse();
                        });
    }
}
