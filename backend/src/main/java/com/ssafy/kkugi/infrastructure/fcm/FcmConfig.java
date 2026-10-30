package com.ssafy.kkugi.infrastructure.fcm;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.auth.oauth2.ServiceAccountCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.ssafy.kkugi.global.properties.FcmProperties;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * FCM 발송 설정(ADR-0030 결정 4, S15P31E101-362 플랜 D2-D4·D7).
 *
 * <p>서비스 계정 키가 비어 있으면 아무것도 보내지 않는 발송기를 쓴다. 로컬·CI·테스트가 이 경우다. 값이 있는데 base64나 서비스 계정 JSON으로 읽을 수 없으면
 * 발송만 끄고 기동은 한다(플랜 U2 A). 어느 쪽이든 기동 로그 한 줄과 게이지 {@value #ENABLED_METRIC}로 켜짐 여부를 알린다. 키 값과 디코딩한 내용,
 * 그리고 그 내용이 섞일 수 있는 예외 메시지는 로그에 남기지 않는다.
 */
@Slf4j
@Configuration
@EnableConfigurationProperties(FcmProperties.class)
public class FcmConfig {

    /** 발송 실행기 이름. 이벤트 실행기와 나눠 FCM 지연이 이벤트 처리를 막지 않게 한다. */
    public static final String PUSH_EXECUTOR = "pushExecutor";

    static final String ENABLED_METRIC = "kkugi.notification.fcm.enabled";
    static final int THREADS = 2;
    static final int QUEUE_CAPACITY = 200;
    static final int CONNECT_TIMEOUT_MILLIS = 5_000;
    static final int READ_TIMEOUT_MILLIS = 10_000;

    @Bean
    FcmClient fcmClient(FcmProperties properties, MeterRegistry meterRegistry) {
        FcmClient client = create(properties);
        log.info("FCM 알림 발송: {}", client.enabled() ? "켜짐" : "꺼짐");
        Gauge.builder(ENABLED_METRIC, client, each -> each.enabled() ? 1 : 0)
                .description("FCM 알림 발송이 켜졌으면 1, 꺼졌으면 0")
                .register(meterRegistry);
        return client;
    }

    @Bean(PUSH_EXECUTOR)
    ThreadPoolTaskExecutor pushExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(THREADS);
        executor.setMaxPoolSize(THREADS);
        executor.setQueueCapacity(QUEUE_CAPACITY);
        executor.setThreadNamePrefix("push-");
        // 대기열이 차면 그 알림은 버린다. 알림은 다시 보내지 않으므로(Q-MEMBER-17) 업무 스레드가 FCM을 기다리지 않게 한다
        executor.setRejectedExecutionHandler(
                (task, pool) ->
                        log.warn(
                                pool.isShutdown()
                                        ? "서버가 종료 중이라 알림 하나를 버렸다."
                                        : "알림 대기열이 가득 차 알림 하나를 버렸다."));
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(5);
        return executor;
    }

    static FcmClient create(FcmProperties properties) {
        if (!properties.hasServiceAccount()) {
            return DisabledFcmClient.INSTANCE;
        }
        byte[] json;
        try {
            json = Base64.getMimeDecoder().decode(properties.serviceAccountJsonBase64().trim());
        } catch (IllegalArgumentException e) {
            log.error("FCM 서비스 계정 키를 base64로 읽지 못해 알림 발송을 끈다.");
            return DisabledFcmClient.INSTANCE;
        }
        GoogleCredentials credentials;
        try {
            // 서비스 계정 키만 받는다. 다른 종류의 자격 증명 JSON이면 예외다
            credentials = ServiceAccountCredentials.fromStream(new ByteArrayInputStream(json));
        } catch (IOException | RuntimeException e) {
            log.error("FCM 서비스 계정 키 JSON을 읽지 못해 알림 발송을 끈다. cause={}", e.getClass().getSimpleName());
            return DisabledFcmClient.INSTANCE;
        }
        // SDK 기본 타임아웃은 0(무한)이라 FCM이 멈추면 발송 스레드가 묶인다(리뷰 V1)
        FirebaseOptions options =
                FirebaseOptions.builder()
                        .setCredentials(credentials)
                        .setConnectTimeout(CONNECT_TIMEOUT_MILLIS)
                        .setReadTimeout(READ_TIMEOUT_MILLIS)
                        .build();
        // 이름을 붙여 따로 만든다. 다른 기본 앱이나 테스트 문맥의 앱과 섞이지 않게 하기 위해서다
        FirebaseApp app = FirebaseApp.initializeApp(options, "kkugi-fcm-" + UUID.randomUUID());
        return new FirebaseFcmClient(app);
    }

    /** 서비스 계정 키가 없거나 읽지 못했을 때의 발송기. 보내지 않는다. */
    enum DisabledFcmClient implements FcmClient {
        INSTANCE;

        @Override
        public boolean enabled() {
            return false;
        }

        @Override
        public List<Delivery> send(List<String> tokens, Map<String, String> data) {
            return List.of();
        }
    }
}
