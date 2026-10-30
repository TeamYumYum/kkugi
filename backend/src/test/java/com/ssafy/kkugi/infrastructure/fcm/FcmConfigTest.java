package com.ssafy.kkugi.infrastructure.fcm;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.global.properties.FcmProperties;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

// S15P31E101-362 플랜 T1-T4. 키가 없거나 잘못되면 발송을 끄고 기동하며(U2 A), 켜짐 여부를 로그와 지표로 알린다. 키 값은 어디에도 남기지 않는다.
@ExtendWith(OutputCaptureExtension.class)
class FcmConfigTest {

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();

    @Test
    void toString은_키를_가린다() {
        String key = FcmTestKeys.serviceAccountJsonBase64();

        String text = new FcmProperties(key, false).toString();

        assertThat(text).doesNotContain(key).contains("(가림)");
    }

    @Test
    void 값이_없으면_꺼진_발송기다(CapturedOutput output) {
        FcmClient client = new FcmConfig().fcmClient(new FcmProperties("", false), registry);

        assertThat(client.enabled()).isFalse();
        assertThat(gauge()).isZero();
        assertThat(output).contains("FCM 알림 발송: 꺼짐");
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-base64-%%%", "eyJ0eXBlIjoiYXV0aG9yaXplZF91c2VyIn0="})
    void 값이_잘못되면_끄고_기동하며_값을_남기지_않는다(String value, CapturedOutput output) {
        FcmClient client = new FcmConfig().fcmClient(new FcmProperties(value, false), registry);

        assertThat(client.enabled()).isFalse();
        assertThat(gauge()).isZero();
        assertThat(output).contains("알림 발송을 끈다").contains("FCM 알림 발송: 꺼짐");
        assertThat(output.getAll()).doesNotContain(value);
    }

    @Test
    void 키_JSON의_내용을_로그에_남기지_않는다(CapturedOutput output) {
        String broken = "{\"type\":\"service_account\",\"private_key\":\"SECRET-PART\"}";
        String value = Base64.getEncoder().encodeToString(broken.getBytes(StandardCharsets.UTF_8));

        new FcmConfig().fcmClient(new FcmProperties(value, false), registry);

        assertThat(output.getAll()).doesNotContain("SECRET-PART").doesNotContain(value);
    }

    @Test
    void 올바른_키면_켜진_발송기다(CapturedOutput output) {
        String key = FcmTestKeys.serviceAccountJsonBase64();

        FcmClient client = new FcmConfig().fcmClient(new FcmProperties(key, false), registry);

        assertThat(client.enabled()).isTrue();
        assertThat(client).isInstanceOf(FirebaseFcmClient.class);
        assertThat(gauge()).isEqualTo(1.0);
        assertThat(output).contains("FCM 알림 발송: 켜짐");
        assertThat(output.getAll()).doesNotContain(key);
        ((FirebaseFcmClient) client).close();
    }

    private double gauge() {
        return registry.get(FcmConfig.ENABLED_METRIC).gauge().value();
    }
}
