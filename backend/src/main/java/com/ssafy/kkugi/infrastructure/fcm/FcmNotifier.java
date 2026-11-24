package com.ssafy.kkugi.infrastructure.fcm;

import com.ssafy.kkugi.domain.member.application.MemberDevices;
import com.ssafy.kkugi.domain.member.application.MemberNotifications;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.Executor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 회원의 폰으로 알림을 보내는 진입점(모델 문서 2.2 발송 구조, 컨텍스트 맵 {@code infrastructure/fcm}, S15P31E101-362 플랜 D5-D8).
 *
 * <p>알림을 보낼지는 데이터를 가진 컨텍스트가 정한다(ADR-0022). 그 컨텍스트는 자기 {@code application}에 발송 포트를 두고, 이 패키지에 그 포트의
 * 구현을 두어 이 클래스를 부른다(ADR-0021). 토큰은 Member 공개 서비스로 읽고, FCM이 거절한 토큰은 같은 서비스로 버린다. Member 상태는 Member
 * 서비스만 바꾼다.
 *
 * <p>업무 트랜잭션 안에서 부르면 커밋된 뒤에 보내고 롤백되면 보내지 않는다. 실제 발송은 전용 실행기에서 비동기로 한다. 실패는 회원 ID와 예외 종류만 로그로 남기고 다시
 * 보내지 않는다(Q-MEMBER-17). 토큰과 키는 로그에 남기지 않는다.
 *
 * <p>{@link #send}는 토큰을 부른 스레드에서 먼저 읽고, 기기가 없는 회원의 발송은 실행기 대기열에 넣지 않는다. 주간 리포트처럼 한꺼번에 많이 부르면 기기 없는
 * 회원이 대기열을 채워 기기 있는 회원의 알림이 버려졌기 때문이다(S15P31E101-570). 발송은 먼저 읽은 토큰으로 한다. 토큰은 부른 쪽 트랜잭션과 따로 새 읽기 전용
 * 트랜잭션에서 읽는다. 부른 쪽 트랜잭션에 참여하면 조회마다 자동 플러시가 그 트랜잭션이 관리하는 엔티티 전체를 더티 체크하고, 조회 예외가 부른 쪽 트랜잭션을 롤백 전용으로
 * 만들기 때문이다.
 *
 * <p>결과는 토큰마다 카운터 {@value #DELIVERY_METRIC}(태그 {@code result}=success·failure, {@code error}=오류
 * 코드)로 낸다. 기동 때의 켜짐 게이지는 키를 읽었다는 뜻일 뿐이므로, 폐기된 키나 권한 없는 키는 이 카운터의 실패와 오류 코드로 알아본다(리뷰 V2).
 *
 * <p>{@link #send}는 알림을 Member 공개 서비스로 알림함에 남긴다(S15P31E101-603 D2-D5). 발송과 같이 커밋된 뒤에 남기고 롤백되면 남기지
 * 않는다. 기기가 없거나 발송이 꺼져 있어도 남긴다. 남기지 못하면 회원 ID와 예외 종류만 로그로 남기고 발송은 그대로 한다.
 */
@Slf4j
@Component
public class FcmNotifier {

    /** 지우는 오류 코드(플랜 U3 A). {@code INVALID_ARGUMENT}는 우리 메시지가 잘못된 경우에도 나오므로 지우지 않는다. */
    static final Set<String> REJECTED_TOKEN_ERRORS = Set.of("UNREGISTERED", "SENDER_ID_MISMATCH");

    static final String DELIVERY_METRIC = "kkugi.notification.fcm.deliveries";

    private final FcmClient client;
    private final MemberDevices memberDevices;
    private final MemberNotifications memberNotifications;
    private final Executor executor;
    private final MeterRegistry meterRegistry;
    private final TransactionOperations tokenReads;

    @Autowired
    FcmNotifier(
            FcmClient client,
            MemberDevices memberDevices,
            MemberNotifications memberNotifications,
            @Qualifier(FcmConfig.PUSH_EXECUTOR) Executor executor,
            MeterRegistry meterRegistry,
            PlatformTransactionManager transactionManager) {
        this(
                client,
                memberDevices,
                memberNotifications,
                executor,
                meterRegistry,
                newReadOnly(transactionManager));
    }

    FcmNotifier(
            FcmClient client,
            MemberDevices memberDevices,
            MemberNotifications memberNotifications,
            Executor executor,
            MeterRegistry meterRegistry,
            TransactionOperations tokenReads) {
        this.client = client;
        this.memberDevices = memberDevices;
        this.memberNotifications = memberNotifications;
        this.executor = executor;
        this.meterRegistry = meterRegistry;
        this.tokenReads = tokenReads;
    }

    /** 부른 쪽 트랜잭션을 잠시 멈추고 새로 여는 읽기 전용 트랜잭션(S15P31E101-570 D3). */
    static TransactionOperations newReadOnly(PlatformTransactionManager transactionManager) {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        template.setReadOnly(true);
        return template;
    }

    /** 알림함에 남기고 그 회원이 등록한 모든 폰에 보낸다. 발송이 꺼져 있거나 기기가 없으면 남기기만 한다. 이 메서드는 예외를 던지지 않는다. */
    public void send(Long memberId, PushMessage message) {
        afterCommit(() -> record(memberId, message));
        if (!client.enabled()) {
            return;
        }
        List<String> tokens = readTokens(memberId);
        if (!tokens.isEmpty()) {
            afterCommit(() -> executor.execute(() -> deliver(memberId, tokens, message)));
        }
    }

    /** 커밋 후 호출한다. 첫 기록 뱃지의 토큰 조회와 발송을 푸시 실행기에서 처리한다. */
    void enqueuePush(Long memberId, PushMessage message) {
        if (!client.enabled()) {
            return;
        }
        executor.execute(
                () -> {
                    List<String> tokens = readTokens(memberId);
                    if (!tokens.isEmpty()) {
                        deliver(memberId, tokens, message);
                    }
                });
    }

    private List<String> readTokens(Long memberId) {
        try {
            return List.copyOf(tokenReads.execute(status -> memberDevices.tokensOf(memberId)));
        } catch (RuntimeException e) {
            // 다시 보내지 않는다(Q-MEMBER-17). 예외 메시지에 토큰이 섞일 수 있어 종류만 남긴다
            log.error(
                    "알림 받을 기기를 읽지 못해 보내지 않았다. memberId={}, cause={}",
                    memberId,
                    e.getClass().getSimpleName());
            return List.of();
        }
    }

    /** 부른 쪽 트랜잭션이 있으면 커밋된 뒤에, 없으면 바로 실행한다. 롤백되면 실행하지 않는다. */
    private static void afterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            action.run();
                        }
                    });
            return;
        }
        action.run();
    }

    /** 알림함에 남긴다. 새 트랜잭션에서 쓰므로 커밋 뒤에도 부를 수 있다. 실패해도 발송을 막지 않는다(플랜 D4). */
    void record(Long memberId, PushMessage message) {
        try {
            memberNotifications.record(
                    memberId, message.key(), message.title(), message.body(), message.extra());
        } catch (RuntimeException e) {
            // 다시 남기지 않는다. 예외 메시지에 알림 내용이 섞일 수 있어 종류만 남긴다
            log.error(
                    "알림함에 남기지 못했다. memberId={}, cause={}", memberId, e.getClass().getSimpleName());
        }
    }

    void deliver(Long memberId, List<String> tokens, PushMessage message) {
        try {
            List<FcmClient.Delivery> deliveries = client.send(tokens, data(memberId, message));
            List<String> rejected =
                    deliveries.stream()
                            // 성공은 오류 코드가 null이고, Set.of의 contains(null)은 예외라 먼저 거른다
                            .filter(each -> !each.succeeded())
                            .filter(each -> REJECTED_TOKEN_ERRORS.contains(each.errorCode()))
                            .map(FcmClient.Delivery::token)
                            .toList();
            Map<String, Integer> failures = new TreeMap<>();
            for (FcmClient.Delivery each : deliveries) {
                count(each.errorCode(), 1);
                if (!each.succeeded()) {
                    failures.merge(each.errorCode(), 1, Integer::sum);
                }
            }
            if (!failures.isEmpty()) {
                log.warn(
                        "알림 일부를 보내지 못했다. memberId={}, errors={}, rejected={}",
                        memberId,
                        failures,
                        rejected.size());
            }
            memberDevices.discardRejected(rejected);
        } catch (FcmClient.FcmException e) {
            count(e.errorCode(), 1);
            // 다시 보내지 않는다(Q-MEMBER-17). 오류 코드만 남긴다
            log.error("알림을 보내지 못했다. memberId={}, error={}", memberId, e.errorCode());
        } catch (Exception e) {
            // 예외 메시지에 토큰이 섞일 수 있어 종류만 남긴다
            log.error("알림을 보내지 못했다. memberId={}, cause={}", memberId, e.getClass().getSimpleName());
        }
    }

    private void count(String errorCode, int amount) {
        Counter.builder(DELIVERY_METRIC)
                .description("FCM 알림 발송 결과(토큰 단위). 요청 전체가 실패하면 한 번 센다")
                .tag("result", errorCode == null ? "success" : "failure")
                .tag("error", errorCode == null ? "none" : errorCode)
                .register(meterRegistry)
                .increment(amount);
    }

    private static Map<String, String> data(Long memberId, PushMessage message) {
        Map<String, String> data = new HashMap<>(message.extra());
        data.put(PushMessage.FIELD_MEMBER_ID, String.valueOf(memberId));
        data.put(PushMessage.FIELD_KEY, message.key());
        data.put(PushMessage.FIELD_TITLE, message.title());
        data.put(PushMessage.FIELD_BODY, message.body());
        return data;
    }
}
