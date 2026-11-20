package com.ssafy.kkugi.global.event;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.transaction.event.TransactionalEventListener;

// 플랜 S15P31E101-792 T15. 표시가 잘못 붙으면 컨텍스트 구성(서버 시작)이 실패하고, 오류 문구가 클래스·메서드·id를 밝힌다.
// 잘못된 핸들러가 다른 테스트의 컨텍스트에 들어가지 않도록 필요한 빈만 올린 작은 컨텍스트로 확인한다.
class DurableEventHandlerRegistryTest {

    private final ApplicationContextRunner runner =
            new ApplicationContextRunner().withBean(DurableEventHandlerRegistry.class);

    // T15
    @Test
    void validHandlersAreFoundByEventTypeAndId() {
        runner.withBean(Valid.class)
                .run(
                        context -> {
                            assertThat(context).hasNotFailed();
                            DurableEventHandlerRegistry registry =
                                    context.getBean(DurableEventHandlerRegistry.class);
                            assertThat(registry.handlersFor(TestDurableEvent.class))
                                    .extracting(DurableEventHandlerRegistry.Handler::id)
                                    .containsExactly("test.valid-1");
                            assertThat(registry.find("test.valid-1")).isPresent();
                            assertThat(registry.find("test.none")).isEmpty();
                            assertThat(registry.handlersFor(Object.class)).isEmpty();
                        });
    }

    // T15
    @Test
    void duplicateIdFailsStartup() {
        runner.withBean(Valid.class)
                .withBean(DuplicateOfValid.class)
                .run(
                        context ->
                                assertFailure(
                                        context.getStartupFailure(),
                                        "겹친다",
                                        "test.valid-1",
                                        Valid.class.getName() + ".on",
                                        DuplicateOfValid.class.getName() + ".again"));
    }

    // T15
    @Test
    void asyncOnMethodFailsStartup() {
        runner.withBean(WithAsync.class)
                .run(
                        context ->
                                assertFailure(
                                        context.getStartupFailure(),
                                        "@Async",
                                        WithAsync.class.getName() + ".on",
                                        "test.async"));
    }

    // T15
    @Test
    void asyncOnClassFailsStartup() {
        runner.withBean(AsyncClass.class)
                .run(
                        context ->
                                assertFailure(
                                        context.getStartupFailure(),
                                        "@Async",
                                        AsyncClass.class.getName() + ".on",
                                        "test.async-class"));
    }

    // T15
    @Test
    void transactionalEventListenerFailsStartup() {
        runner.withBean(WithTransactionalEventListener.class)
                .run(
                        context ->
                                assertFailure(
                                        context.getStartupFailure(),
                                        "@TransactionalEventListener",
                                        WithTransactionalEventListener.class.getName() + ".on",
                                        "test.tx-listener"));
    }

    // T15
    @Test
    void eventListenerFailsStartup() {
        runner.withBean(WithEventListener.class)
                .run(
                        context ->
                                assertFailure(
                                        context.getStartupFailure(),
                                        "@EventListener",
                                        WithEventListener.class.getName() + ".on",
                                        "test.listener"));
    }

    // T15
    @Test
    void twoParametersFailStartup() {
        runner.withBean(TwoParameters.class)
                .run(
                        context ->
                                assertFailure(
                                        context.getStartupFailure(),
                                        "인자 2개",
                                        TwoParameters.class.getName() + ".on",
                                        "test.two-params"));
    }

    // T15
    @Test
    void uppercaseIdFailsStartup() {
        runner.withBean(UppercaseId.class)
                .run(
                        context ->
                                assertFailure(
                                        context.getStartupFailure(),
                                        "100자 이하",
                                        UppercaseId.class.getName() + ".on",
                                        "Test.Upper"));
    }

    // T15
    @Test
    void idLongerThan100FailsStartup() {
        runner.withBean(TooLongId.class)
                .run(
                        context ->
                                assertFailure(
                                        context.getStartupFailure(),
                                        "100자 이하",
                                        TooLongId.class.getName() + ".on"));
    }

    // T15
    @Test
    void idOf100CharactersIsAccepted() {
        runner.withBean(LongestId.class).run(context -> assertThat(context).hasNotFailed());
    }

    // T15
    @Test
    void nonPublicMethodFailsStartup() {
        runner.withBean(NonPublicMethod.class)
                .run(
                        context ->
                                assertFailure(
                                        context.getStartupFailure(),
                                        "public이어야 한다",
                                        NonPublicMethod.class.getName() + ".on",
                                        "test.non-public"));
    }

    private static void assertFailure(Throwable failure, String... fragments) {
        assertThat(failure).isNotNull();
        Throwable root = failure;
        while (root.getCause() != null) {
            root = root.getCause();
        }
        assertThat(root).isInstanceOf(IllegalStateException.class);
        assertThat(root.getMessage()).contains(fragments);
    }

    static class Valid {
        @DurableEventHandler(id = "test.valid-1")
        public void on(TestDurableEvent event) {}
    }

    static class DuplicateOfValid {
        @DurableEventHandler(id = "test.valid-1")
        public void again(TestDurableEvent event) {}
    }

    static class WithAsync {
        @Async
        @DurableEventHandler(id = "test.async")
        public void on(TestDurableEvent event) {}
    }

    @Async
    static class AsyncClass {
        @DurableEventHandler(id = "test.async-class")
        public void on(TestDurableEvent event) {}
    }

    static class WithTransactionalEventListener {
        @TransactionalEventListener
        @DurableEventHandler(id = "test.tx-listener")
        public void on(TestDurableEvent event) {}
    }

    static class WithEventListener {
        @EventListener
        @DurableEventHandler(id = "test.listener")
        public void on(TestDurableEvent event) {}
    }

    static class TwoParameters {
        @DurableEventHandler(id = "test.two-params")
        public void on(TestDurableEvent event, String extra) {}
    }

    static class UppercaseId {
        @DurableEventHandler(id = "Test.Upper")
        public void on(TestDurableEvent event) {}
    }

    static class TooLongId {
        // 101자
        @DurableEventHandler(
                id =
                        "a1234567890123456789012345678901234567890123456789"
                                + "012345678901234567890123456789012345678901234567890")
        public void on(TestDurableEvent event) {}
    }

    static class LongestId {
        // 100자
        @DurableEventHandler(
                id =
                        "a1234567890123456789012345678901234567890123456789"
                                + "01234567890123456789012345678901234567890123456789")
        public void on(TestDurableEvent event) {}
    }

    static class NonPublicMethod {
        @DurableEventHandler(id = "test.non-public")
        void on(TestDurableEvent event) {}
    }
}
