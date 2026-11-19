package com.ssafy.kkugi.global.event;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 유실되면 안 되는 도메인 이벤트를 받는 핸들러 메서드를 표시한다(S15P31E101-792 플랜 D2, ADR-0035).
 *
 * <p>{@link DurableEventPublisher#publish(Object)}로 발행한 이벤트는 표시된 핸들러마다 발행 기록이 저장과 같은 트랜잭션에 남는다. 그래서
 * 서버가 꺼지거나 핸들러가 실패해도 릴레이가 다시 전달한다. 핸들러가 정상으로 끝나면 처리됨이고, 예외를 던지면 다시 전달한다. 같은 이벤트가 두 번 이상 올 수 있으므로
 * 핸들러는 업무 키로 멱등해야 한다(ADR-0008).
 *
 * <p>구독 도메인 {@code event/} 패키지에 있는 Spring 빈의 public 메서드에 붙이고, 인자는 이벤트 record 하나다. 실행 스레드와 시점은 이 장치가
 * 정하므로 {@code @Async}, {@code @EventListener}, {@code @TransactionalEventListener}와 함께 붙이지 않는다. 함께
 * 붙이거나, {@link #id()}가 겹치거나 규칙에 어긋나거나, 인자가 하나가 아니면 서버가 뜨지 않는다.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface DurableEventHandler {

    /**
     * 핸들러를 가리키는 이름이다. {@code <컨텍스트>.<목적>} 형식이며 소문자·숫자·{@code .}·{@code -}로 100자 이하다. 예: {@code
     * growth.badge-award-on-meal-recorded}.
     *
     * <p>처리되지 않은 기록이 이 이름으로 핸들러를 찾으므로 배포한 뒤에는 바꾸지 않는다. 이름을 바꿔야 하면 새 이름의 핸들러를 더하고, 옛 핸들러의 기록이 모두 처리된
     * 뒤에 지운다.
     */
    String id();
}
