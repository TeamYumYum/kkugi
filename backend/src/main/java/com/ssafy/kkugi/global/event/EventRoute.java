package com.ssafy.kkugi.global.event;

import com.ssafy.kkugi.global.event.DurableEventHandlerRegistry.Handler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.List;

/** 이벤트 하나가 지나는 토픽과, 그 토픽을 읽는 핸들러다(ADR-0039). */
record EventRoute(String topic, Class<?> eventType, Method keyAccessor, List<Handler> handlers) {

    private static final String ID_PREFIX = "kafka.";

    static EventRoute of(Class<?> eventType, EventTopic topic, List<Handler> handlers) {
        String id = ID_PREFIX + topic.name();
        if (!DurableEventHandlerRegistry.ID_PATTERN.matcher(id).matches()) {
            throw new IllegalStateException(
                    "@EventTopic 이름은 소문자·숫자·'.'·'-'로 "
                            + (100 - ID_PREFIX.length())
                            + "자 이하여야 한다. "
                            + eventType.getName());
        }
        RecordComponent[] components =
                eventType.isRecord() ? eventType.getRecordComponents() : new RecordComponent[0];
        Method accessor =
                Arrays.stream(components)
                        .filter(component -> component.getName().equals(topic.key()))
                        .map(RecordComponent::getAccessor)
                        .findFirst()
                        .orElseThrow(
                                () ->
                                        new IllegalStateException(
                                                "@EventTopic key가 record의 칸이 아니다. "
                                                        + eventType.getName()
                                                        + "."
                                                        + topic.key()));
        accessor.setAccessible(true);
        return new EventRoute(topic.name(), eventType, accessor, List.copyOf(handlers));
    }

    /** 토픽 앞으로 쓴 발행 기록의 핸들러 ID다. */
    String id() {
        return ID_PREFIX + topic;
    }

    String keyOf(Object event) {
        try {
            return String.valueOf(keyAccessor.invoke(event));
        } catch (IllegalAccessException | InvocationTargetException e) {
            throw new IllegalStateException("이벤트의 key를 읽지 못했다. topic=" + topic, e);
        }
    }
}
