package com.ssafy.kkugi.infrastructure.fcm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.growth.event.FirstRecordBadgeAwarded;
import com.ssafy.kkugi.domain.member.application.MemberDevices;
import com.ssafy.kkugi.domain.member.application.MemberNotifications;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

// S15P31E101-362 플랜 T5-T12, S15P31E101-570 플랜 T1-T4. 실행기는 바로 실행하는 것으로 바꿔 순서를 정해 둔다(T3만 운영 실행기).
@ExtendWith(OutputCaptureExtension.class)
class FcmNotifierTest {

    private static final Long MEMBER_ID = 7L;
    private static final PushMessage MESSAGE =
            new PushMessage("MEAL_REMINDER:2026-10-30", "제목", "본문", Map.of("screen", "meal"));

    private static final TransactionOperations NO_TRANSACTION =
            TransactionOperations.withoutTransaction();

    private final FakeClient client = new FakeClient(true);
    private final MemberDevices memberDevices = mock(MemberDevices.class);
    private final MemberNotifications memberNotifications = mock(MemberNotifications.class);
    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final FcmNotifier notifier =
            new FcmNotifier(
                    client,
                    memberDevices,
                    memberNotifications,
                    Runnable::run,
                    registry,
                    NO_TRANSACTION);

    @BeforeEach
    void tokens() {
        given(memberDevices.tokensOf(MEMBER_ID)).willReturn(List.of("token-a", "token-b"));
    }

    @AfterEach
    void clearSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void 토큰이_없으면_보내지_않는다() {
        given(memberDevices.tokensOf(MEMBER_ID)).willReturn(List.of());

        notifier.send(MEMBER_ID, MESSAGE);

        assertThat(client.calls).isEmpty();
    }

    @Test
    void 데이터_메시지로_모든_토큰에_보낸다() {
        notifier.send(MEMBER_ID, MESSAGE);

        assertThat(client.calls).hasSize(1);
        Call call = client.calls.getFirst();
        assertThat(call.tokens()).containsExactly("token-a", "token-b");
        assertThat(call.data())
                .containsEntry("memberId", "7")
                .containsEntry("key", "MEAL_REMINDER:2026-10-30")
                .containsEntry("title", "제목")
                .containsEntry("body", "본문")
                .containsEntry("screen", "meal");
    }

    @Test
    void 거절된_토큰만_버린다() {
        given(memberDevices.tokensOf(MEMBER_ID))
                .willReturn(List.of("ok", "gone", "other-project", "bad-format", "busy"));
        client.errors =
                Map.of(
                        "gone", "UNREGISTERED",
                        "other-project", "SENDER_ID_MISMATCH",
                        "bad-format", "INVALID_ARGUMENT",
                        "busy", "UNAVAILABLE");

        notifier.send(MEMBER_ID, MESSAGE);

        verify(memberDevices).discardRejected(List.of("gone", "other-project"));
    }

    @Test
    void 발송_예외를_삼키고_다시_보내지_않는다() {
        client.failure = new FcmClient.FcmException("down", null);

        assertThatCode(() -> notifier.send(MEMBER_ID, MESSAGE)).doesNotThrowAnyException();

        assertThat(client.calls).hasSize(1);
        verify(memberDevices, never()).discardRejected(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void 로그에_토큰을_남기지_않는다(CapturedOutput output) {
        client.errors = Map.of("token-b", "UNREGISTERED");
        notifier.send(MEMBER_ID, MESSAGE);
        client.runtimeFailure = new IllegalStateException("token-a token-b");
        notifier.send(MEMBER_ID, MESSAGE);

        assertThat(output.getAll())
                .contains("memberId=7")
                .doesNotContain("token-a")
                .doesNotContain("token-b");
    }

    @Test
    void 커밋된_뒤에_보낸다() {
        TransactionSynchronizationManager.initSynchronization();

        notifier.send(MEMBER_ID, MESSAGE);
        assertThat(client.calls).isEmpty();

        for (TransactionSynchronization each :
                TransactionSynchronizationManager.getSynchronizations()) {
            each.afterCommit();
        }
        assertThat(client.calls).hasSize(1);
    }

    @Test
    void 롤백되면_보내지_않는다() {
        TransactionSynchronizationManager.initSynchronization();

        notifier.send(MEMBER_ID, MESSAGE);
        for (TransactionSynchronization each :
                TransactionSynchronizationManager.getSynchronizations()) {
            each.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
        }

        assertThat(client.calls).isEmpty();
    }

    @Test
    void 꺼진_발송기는_토큰도_읽지_않는다() {
        FcmNotifier disabled =
                new FcmNotifier(
                        new FakeClient(false),
                        memberDevices,
                        memberNotifications,
                        Runnable::run,
                        registry,
                        NO_TRANSACTION);

        disabled.send(MEMBER_ID, MESSAGE);

        verify(memberDevices, never()).tokensOf(anyLong());
    }

    // S15P31E101-603 T7. 기기가 없거나 발송이 꺼져 있어도 알림함에는 남긴다
    @Test
    void 기기가_없거나_발송이_꺼져도_알림함에_남긴다() {
        given(memberDevices.tokensOf(MEMBER_ID)).willReturn(List.of());
        FcmNotifier disabled =
                new FcmNotifier(
                        new FakeClient(false),
                        memberDevices,
                        memberNotifications,
                        Runnable::run,
                        registry,
                        NO_TRANSACTION);

        notifier.send(MEMBER_ID, MESSAGE);
        disabled.send(MEMBER_ID, MESSAGE);

        verify(memberNotifications, times(2))
                .record(MEMBER_ID, MESSAGE.key(), MESSAGE.title(), MESSAGE.body(), MESSAGE.extra());
        assertThat(client.calls).isEmpty();
    }

    // S15P31E101-603 T8. 알림함 저장이 실패해도 예외를 밖으로 내지 않고 발송은 한다. 로그에 내용을 남기지 않는다
    @Test
    void 알림함_저장이_실패해도_발송은_한다(CapturedOutput output) {
        org.mockito.BDDMockito.willThrow(new IllegalStateException("본문 db down"))
                .given(memberNotifications)
                .record(MEMBER_ID, MESSAGE.key(), MESSAGE.title(), MESSAGE.body(), MESSAGE.extra());

        assertThatCode(() -> notifier.send(MEMBER_ID, MESSAGE)).doesNotThrowAnyException();

        assertThat(client.calls).hasSize(1);
        assertThat(output).contains("알림함에 남기지 못했다").doesNotContain("본문 db down");
    }

    // S15P31E101-603 D3. 트랜잭션 안이면 커밋 뒤에 남기고, 롤백되면 남기지 않는다
    @Test
    void 트랜잭션_안에서는_커밋_뒤에_알림함에_남긴다() {
        TransactionSynchronizationManager.initSynchronization();

        notifier.send(MEMBER_ID, MESSAGE);
        verify(memberNotifications, never())
                .record(MEMBER_ID, MESSAGE.key(), MESSAGE.title(), MESSAGE.body(), MESSAGE.extra());

        for (TransactionSynchronization each :
                TransactionSynchronizationManager.getSynchronizations()) {
            each.afterCommit();
        }
        verify(memberNotifications, times(1))
                .record(MEMBER_ID, MESSAGE.key(), MESSAGE.title(), MESSAGE.body(), MESSAGE.extra());
    }

    // 리뷰 V2. 켜짐 게이지만으로는 폐기된 키를 알 수 없으므로, 토큰마다 결과와 오류 코드를 지표로 센다
    @Test
    void 발송_결과를_오류_코드별로_센다() {
        client.errors = Map.of("token-b", "UNREGISTERED");
        notifier.send(MEMBER_ID, MESSAGE);
        client.failure = new FcmClient.FcmException("PERMISSION_DENIED", null);
        notifier.send(MEMBER_ID, MESSAGE);

        assertThat(count("success", "none")).isEqualTo(1.0);
        assertThat(count("failure", "UNREGISTERED")).isEqualTo(1.0);
        assertThat(count("failure", "PERMISSION_DENIED")).isEqualTo(1.0);
    }

    @Test
    void 요청_실패는_오류_코드를_로그에_남긴다(CapturedOutput output) {
        client.failure = new FcmClient.FcmException("PERMISSION_DENIED", null);

        notifier.send(MEMBER_ID, MESSAGE);

        assertThat(output.getAll()).contains("error=PERMISSION_DENIED");
    }

    // S15P31E101-570 T1
    @Test
    void 토큰이_없는_회원은_대기열에_넣지_않는다() {
        CountingExecutor executor = new CountingExecutor();
        FcmNotifier counted =
                new FcmNotifier(
                        client,
                        memberDevices,
                        memberNotifications,
                        executor,
                        registry,
                        NO_TRANSACTION);
        given(memberDevices.tokensOf(MEMBER_ID)).willReturn(List.of());

        counted.send(MEMBER_ID, MESSAGE);

        assertThat(executor.count).isZero();
        assertThat(client.calls).isEmpty();
    }

    // S15P31E101-570 T2
    @Test
    void 트랜잭션_안에서는_토큰을_먼저_읽고_커밋_뒤에_넣는다() {
        CountingExecutor executor = new CountingExecutor();
        FcmNotifier counted =
                new FcmNotifier(
                        client,
                        memberDevices,
                        memberNotifications,
                        executor,
                        registry,
                        NO_TRANSACTION);
        TransactionSynchronizationManager.initSynchronization();

        counted.send(MEMBER_ID, MESSAGE);
        verify(memberDevices, times(1)).tokensOf(MEMBER_ID);
        assertThat(executor.count).isZero();

        for (TransactionSynchronization each :
                TransactionSynchronizationManager.getSynchronizations()) {
            each.afterCommit();
        }
        assertThat(executor.count).isEqualTo(1);
        assertThat(client.calls).hasSize(1);
        assertThat(client.calls.getFirst().tokens()).containsExactly("token-a", "token-b");
        verify(memberDevices, times(1)).tokensOf(MEMBER_ID);
    }

    // 일반 알림에서 기기 없는 계정과 첫 기록 알림에서 인공 계정은 푸시 대기열에 들어가지 않는다.
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void 전송_제외_대상이_몰려도_일반_푸시를_보낸다(boolean firstBadge, CapturedOutput output)
            throws InterruptedException {
        ThreadPoolTaskExecutor executor = new FcmConfig().pushExecutor();
        executor.initialize();
        BlockingClient blocking = new BlockingClient();
        FcmNotifier real =
                new FcmNotifier(
                        blocking,
                        memberDevices,
                        memberNotifications,
                        executor,
                        registry,
                        NO_TRANSACTION);
        FcmBadgeNotifier badges = new FcmBadgeNotifier(real);
        given(memberDevices.tokensOf(anyLong())).willReturn(List.of());
        given(memberDevices.tokensOf(1L)).willReturn(List.of("token-1"));
        given(memberDevices.tokensOf(2L)).willReturn(List.of("token-2"));
        given(memberDevices.tokensOf(3L)).willReturn(List.of("token-3"));
        try {
            real.send(1L, MESSAGE);
            real.send(2L, MESSAGE);
            assertThat(blocking.started.await(5, TimeUnit.SECONDS)).isTrue();
            for (long memberId = 100; memberId < 1_100; memberId++) {
                if (firstBadge) {
                    badges.pushFirstRecord(
                            new FirstRecordBadgeAwarded(memberId, 42L, "첫 식사", true));
                } else {
                    real.send(memberId, MESSAGE);
                }
            }
            assertThat(executor.getThreadPoolExecutor().getQueue()).isEmpty();
            real.send(3L, MESSAGE);

            blocking.release.countDown();
            executor.shutdown();
            assertThat(executor.getThreadPoolExecutor().awaitTermination(5, TimeUnit.SECONDS))
                    .isTrue();
        } finally {
            blocking.release.countDown();
            executor.shutdown();
        }

        if (firstBadge) {
            verify(memberDevices, never()).tokensOf(100L);
        }
        assertThat(blocking.tokens).containsExactlyInAnyOrder("token-1", "token-2", "token-3");
        assertThat(output.getAll()).doesNotContain("알림 대기열이 가득 차");
    }

    // S15P31E101-570 T4
    @Test
    void 토큰_조회가_실패하면_던지지_않고_보내지_않는다(CapturedOutput output) {
        CountingExecutor executor = new CountingExecutor();
        FcmNotifier counted =
                new FcmNotifier(
                        client,
                        memberDevices,
                        memberNotifications,
                        executor,
                        registry,
                        NO_TRANSACTION);
        given(memberDevices.tokensOf(MEMBER_ID))
                .willThrow(new IllegalStateException("token-a db down"));

        assertThatCode(() -> counted.send(MEMBER_ID, MESSAGE)).doesNotThrowAnyException();

        assertThat(executor.count).isZero();
        assertThat(client.calls).isEmpty();
        assertThat(output.getAll())
                .contains("memberId=7, cause=IllegalStateException")
                .doesNotContain("token-a");
    }

    private double count(String result, String error) {
        return registry.get(FcmNotifier.DELIVERY_METRIC)
                .tag("result", result)
                .tag("error", error)
                .counter()
                .count();
    }

    record Call(List<String> tokens, Map<String, String> data) {}

    /** 넘겨받은 작업을 바로 실행하고 몇 번 받았는지 센다. */
    static final class CountingExecutor implements Executor {

        int count;

        @Override
        public void execute(Runnable command) {
            count++;
            command.run();
        }
    }

    /** 처음 두 발송을 {@link #release}가 열릴 때까지 막아 두는 발송기. 여러 발송 스레드가 부르므로 기록은 동기화한다. */
    static final class BlockingClient implements FcmClient {

        final CountDownLatch started = new CountDownLatch(2);
        final CountDownLatch release = new CountDownLatch(1);
        final List<String> tokens = Collections.synchronizedList(new ArrayList<>());

        @Override
        public boolean enabled() {
            return true;
        }

        @Override
        public List<Delivery> send(List<String> tokens, Map<String, String> data) {
            started.countDown();
            try {
                release.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            this.tokens.addAll(tokens);
            return tokens.stream().map(token -> new Delivery(token, null)).toList();
        }
    }

    static final class FakeClient implements FcmClient {

        private final boolean enabled;
        final List<Call> calls = new ArrayList<>();
        Map<String, String> errors = Map.of();
        FcmException failure;
        RuntimeException runtimeFailure;

        FakeClient(boolean enabled) {
            this.enabled = enabled;
        }

        @Override
        public boolean enabled() {
            return enabled;
        }

        @Override
        public List<Delivery> send(List<String> tokens, Map<String, String> data)
                throws FcmException {
            calls.add(new Call(tokens, data));
            if (failure != null) {
                throw failure;
            }
            if (runtimeFailure != null) {
                throw runtimeFailure;
            }
            return tokens.stream().map(token -> new Delivery(token, errors.get(token))).toList();
        }
    }
}
