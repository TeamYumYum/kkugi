package com.ssafy.kkugi.global.event;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 내구 이벤트를 Kafka 토픽으로 전달한다고 표시한다(ADR-0036).
 *
 * <p>표시한 이벤트는 발행 기록을 핸들러마다 쓰지 않고 토픽 앞으로 한 줄만 쓴다. 토픽에 전달한 뒤에는 {@link DurableEventHandler}마다 있는
 * consumer group이 따로 읽는다. {@code kkugi.event.kafka.enabled}가 꺼져 있으면 이 표시는 효과가 없고, 핸들러마다 발행 기록을 쓰는
 * 기존 방식으로 전달한다.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface EventTopic {

    /** 토픽 이름. 소문자·숫자·{@code .}·{@code -}만 쓴다. 처리되지 않은 발행 기록이 이 이름을 담으므로 배포한 뒤에는 바꾸지 않는다. */
    String name();

    /** 파티션을 고르는 record 칸의 이름. 같은 값의 이벤트는 같은 파티션에 들어간다. */
    String key();
}
