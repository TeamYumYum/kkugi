package com.ssafy.kkugi.infrastructure.fcm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.member.application.MemberDevices;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

// S15P31E101-362 플랜 T5-T12. 실행기는 바로 실행하는 것으로 바꿔 순서를 정해 둔다.
@ExtendWith(OutputCaptureExtension.class)
class FcmNotifierTest {

    private static final Long MEMBER_ID = 7L;
    private static final PushMessage MESSAGE =
            new PushMessage("MEAL_REMINDER:2026-10-30", "제목", "본문", Map.of("screen", "meal"));

    private final FakeClient client = new FakeClient(true);
    private final MemberDevices memberDevices = mock(MemberDevices.class);
    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final FcmNotifier notifier =
            new FcmNotifier(client, memberDevices, Runnable::run, registry);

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
                new FcmNotifier(new FakeClient(false), memberDevices, Runnable::run, registry);

        disabled.send(MEMBER_ID, MESSAGE);

        verify(memberDevices, never()).tokensOf(anyLong());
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

    private double count(String result, String error) {
        return registry.get(FcmNotifier.DELIVERY_METRIC)
                .tag("result", result)
                .tag("error", error)
                .counter()
                .count();
    }

    record Call(List<String> tokens, Map<String, String> data) {}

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
