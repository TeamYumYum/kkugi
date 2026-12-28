package com.ssafy.kkugi.global.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.coaching.application.CoachingPlanService;
import com.ssafy.kkugi.domain.coaching.application.StartWeightService;
import com.ssafy.kkugi.domain.growth.application.GrowthService;
import com.ssafy.kkugi.domain.member.event.MemberOnboarded;
import com.ssafy.kkugi.global.event.DurableEventHandlerRegistry.Handler;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

// ADR-0039 T5. Kafka를 끈 서버의 전달 경로다. 켰을 때 토픽 앞으로 쓴 줄이 남아 있어도 처리할 수 있어야 되돌릴 수 있다.
@SpringBootTest
class EventRouteFallbackTest {

    @Autowired private DurableEventHandlerRegistry registry;
    @Autowired private EventPublicationRelay relay;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ThreadPoolTaskExecutor eventExecutor;
    @Autowired private ThreadPoolTaskExecutor eventRecoveryExecutor;
    @MockitoBean private GrowthService growth;
    @MockitoBean private CoachingPlanService plans;
    @MockitoBean private StartWeightService startWeight;

    // Runbook의 "끄기"와 "다시 보내기"가 이 경로에 기댄다
    @Test
    void 끈_서버의_릴레이는_토픽_앞의_줄을_세_핸들러에_전달한다() {
        EventExecutorIdle.waitFor(eventExecutor);
        jdbc.update("delete from event_publication");
        jdbc.update(
                "insert into event_publication"
                        + " (event_type, handler_id, payload, attempts, next_attempt_at,"
                        + " created_at, updated_at) values ('t', ?, ? format json, 1, ?, ?, ?)",
                "kafka.kkugi.member-onboarded",
                "{\"memberId\":77,\"onboardedOn\":\"2026-01-01\"}",
                LocalDateTime.of(2026, 1, 1, 0, 0),
                LocalDateTime.of(2026, 1, 1, 0, 0),
                LocalDateTime.of(2026, 1, 1, 0, 0));

        relay.relay();
        EventExecutorIdle.waitFor(eventRecoveryExecutor);

        LocalDate day = LocalDate.of(2026, 1, 1);
        verify(growth).start(77L, day);
        verify(plans).ensurePlan(77L);
        verify(startWeight).recordStartWeight(77L, day);
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from event_publication where processed_at is null",
                                Integer.class))
                .isZero();
        jdbc.update("delete from event_publication");
    }

    @Test
    void 끈_서버는_핸들러마다_기록하고_토픽_앞의_줄도_찾는다() {
        assertThat(registry.handlersFor(MemberOnboarded.class))
                .extracting(Handler::id)
                .containsExactlyInAnyOrder(
                        "growth.start-on-member-onboarded",
                        "coaching.create-plan-on-member-onboarded",
                        "coaching.record-start-weight-on-member-onboarded");
        assertThat(registry.find("kafka.kkugi.member-onboarded")).isPresent();
    }

    @Test
    void 토픽_앞의_줄은_핸들러를_모두_부르고_하나라도_실패하면_다시_전달되게_한다() throws Exception {
        List<String> called = new java.util.ArrayList<>();
        EventRoute route =
                new EventRoute(
                        "t", String.class, null, List.of(failing(called), recording(called)));

        Exception thrown = null;
        try {
            new EventRouteFallback(route).deliver("event");
        } catch (Exception e) {
            thrown = e;
        }

        assertThat(thrown).isInstanceOf(IllegalStateException.class);
        assertThat(called).containsExactly("failing", "recording");
    }

    private Handler failing(List<String> called) throws NoSuchMethodException {
        return handler(new Failing(called), called);
    }

    private Handler recording(List<String> called) throws NoSuchMethodException {
        return handler(new Recording(called), called);
    }

    private static Handler handler(Object bean, List<String> called) throws NoSuchMethodException {
        var method = bean.getClass().getDeclaredMethod("on", String.class);
        method.setAccessible(true);
        return new Handler("test", String.class, bean, method, bean.getClass());
    }

    private record Failing(List<String> called) {
        void on(String event) {
            called.add("failing");
            throw new IllegalStateException("테스트가 일부러 낸 실패");
        }
    }

    private record Recording(List<String> called) {
        void on(String event) {
            called.add("recording");
        }
    }
}
