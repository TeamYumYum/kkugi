package com.ssafy.kkugi.global.event;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.member.event.MemberOnboarded;
import com.ssafy.kkugi.global.event.DurableEventHandlerRegistry.Handler;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

// ADR-0036 T7. Kafka를 끈 서버의 전달 경로다. 켰을 때 토픽 앞으로 쓴 줄이 남아 있어도 처리할 수 있어야 되돌릴 수 있다.
@SpringBootTest
class EventRouteFallbackTest {

    @Autowired private DurableEventHandlerRegistry registry;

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
