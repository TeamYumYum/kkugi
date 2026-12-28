package com.ssafy.kkugi.global.event;

import com.ssafy.kkugi.global.event.DurableEventHandlerRegistry.Handler;

/**
 * Kafka를 끈 서버에서, 토픽 앞으로 쓴 발행 기록을 처리한다(ADR-0039). 켰을 때 쓴 줄이 남아 있어도 설정만 되돌리면 릴레이가 처리하게 하기 위해서다.
 *
 * <p>이 토픽의 핸들러를 같은 프로세스에서 차례로 부른다. 하나라도 실패하면 줄 전체를 다시 전달하며, 이미 끝난 핸들러는 멱등이라 결과가 같다.
 */
final class EventRouteFallback {

    private final EventRoute route;

    EventRouteFallback(EventRoute route) {
        this.route = route;
    }

    void deliver(Object event) throws Exception {
        Exception failure = null;
        for (Handler handler : route.handlers()) {
            try {
                handler.invoke(event);
            } catch (Exception e) {
                if (failure == null) {
                    failure = e;
                } else {
                    failure.addSuppressed(e);
                }
            }
        }
        if (failure != null) {
            throw failure;
        }
    }
}
