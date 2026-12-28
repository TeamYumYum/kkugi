package com.ssafy.kkugi.global.event;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.event.EventListener;
import org.springframework.core.MethodIntrospector;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.util.ClassUtils;
import org.springframework.util.ReflectionUtils;

/**
 * {@link DurableEventHandler}로 표시한 핸들러의 목록이다(S15P31E101-792 플랜 D2, D12).
 *
 * <p>서버 시작 때 모든 싱글턴 빈이 만들어진 뒤 표시된 메서드를 찾아 목록을 만든다. 이 장치는 도메인 패키지를 참조하지 않고, 발행 도메인도 구독자를 모른다
 * (ADR-0008). 발행할 때는 이벤트 클래스로, 다시 전달할 때는 발행 기록에 남은 {@code id}로 핸들러를 찾는다.
 *
 * <p>표시가 잘못 붙어 있으면 목록을 만들지 않고 서버 시작을 실패시킨다. 잘못된 핸들러가 조용히 빠지면 그 핸들러의 기록이 영원히 처리되지 않기 때문이다. 오류 문구에는
 * 클래스, 메서드, {@code id}를 밝힌다.
 */
@Component
class DurableEventHandlerRegistry implements SmartInitializingSingleton {

    static final Pattern ID_PATTERN = Pattern.compile("[a-z0-9.-]{1,100}");

    private final ConfigurableListableBeanFactory beanFactory;
    private Map<String, Handler> byId = Map.of();
    private Map<Class<?>, List<Handler>> byEventType = Map.of();
    private List<EventRoute> routes = List.of();

    DurableEventHandlerRegistry(ConfigurableListableBeanFactory beanFactory) {
        this.beanFactory = beanFactory;
    }

    @Override
    public void afterSingletonsInstantiated() {
        Map<String, Handler> ids = new LinkedHashMap<>();
        Map<Class<?>, List<Handler>> types = new LinkedHashMap<>();
        for (String beanName : beanFactory.getBeanNamesForType(Object.class, false, false)) {
            Class<?> beanType = beanFactory.getType(beanName, false);
            if (beanType == null) {
                continue;
            }
            Class<?> userType = ClassUtils.getUserClass(beanType);
            Map<Method, DurableEventHandler> methods =
                    MethodIntrospector.selectMethods(
                            userType,
                            (MethodIntrospector.MetadataLookup<DurableEventHandler>)
                                    method ->
                                            AnnotatedElementUtils.findMergedAnnotation(
                                                    method, DurableEventHandler.class));
            if (methods.isEmpty()) {
                continue;
            }
            Object bean = beanFactory.getBean(beanName);
            for (Map.Entry<Method, DurableEventHandler> entry : methods.entrySet()) {
                Handler handler = toHandler(userType, bean, entry.getKey(), entry.getValue().id());
                Handler duplicate = ids.putIfAbsent(handler.id(), handler);
                if (duplicate != null) {
                    throw new IllegalStateException(
                            "@DurableEventHandler id가 겹친다. id="
                                    + handler.id()
                                    + ", "
                                    + duplicate.describe()
                                    + ", "
                                    + handler.describe());
                }
                types.computeIfAbsent(handler.eventType(), type -> new ArrayList<>()).add(handler);
            }
        }
        types.replaceAll((type, handlers) -> List.copyOf(handlers));
        routes = connectRoutes(ids, types);
        byId = Collections.unmodifiableMap(ids);
        byEventType = Collections.unmodifiableMap(types);
    }

    /**
     * {@link EventTopic} 이벤트의 전달 경로를 만든다(ADR-0036). 토픽 앞으로 쓴 줄은 Kafka를 끈 뒤에도 남아 있을 수 있으므로, 그 ID는
     * 설정과 관계없이 등록한다.
     */
    private static List<EventRoute> connectRoutes(
            Map<String, Handler> ids, Map<Class<?>, List<Handler>> types) {
        List<EventRoute> connected = new ArrayList<>();
        for (Map.Entry<Class<?>, List<Handler>> entry : types.entrySet()) {
            EventTopic topic = entry.getKey().getAnnotation(EventTopic.class);
            if (topic == null) {
                continue;
            }
            EventRoute route = EventRoute.of(entry.getKey(), topic, entry.getValue());
            Handler fallback = fallback(route);
            if (ids.putIfAbsent(fallback.id(), fallback) != null) {
                throw new IllegalStateException("토픽의 id가 겹친다. id=" + fallback.id());
            }
            connected.add(route);
        }
        return List.copyOf(connected);
    }

    private static Handler fallback(EventRoute route) {
        Method deliver =
                ReflectionUtils.findMethod(EventRouteFallback.class, "deliver", Object.class);
        ReflectionUtils.makeAccessible(deliver);
        return new Handler(
                route.id(),
                route.eventType(),
                new EventRouteFallback(route),
                deliver,
                EventRouteFallback.class);
    }

    /** {@link EventTopic}으로 표시한 이벤트의 전달 경로다. */
    List<EventRoute> routes() {
        return routes;
    }

    List<String> routeIds() {
        return routes.stream().map(EventRoute::id).toList();
    }

    EventRoute route(String id) {
        return routes.stream()
                .filter(route -> route.id().equals(id))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("등록되지 않은 토픽이다. id=" + id));
    }

    Optional<EventRoute> routeFor(Class<?> eventType) {
        return routes.stream().filter(route -> route.eventType() == eventType).findFirst();
    }

    private static Handler toHandler(Class<?> userType, Object bean, Method method, String id) {
        String where = userType.getName() + "." + method.getName() + ", id=" + id;
        if (!ID_PATTERN.matcher(id).matches()) {
            throw new IllegalStateException(
                    "@DurableEventHandler id는 소문자·숫자·'.'·'-'로 100자 이하여야 한다. " + where);
        }
        if (method.getParameterCount() != 1) {
            throw new IllegalStateException(
                    "@DurableEventHandler 메서드는 이벤트 인자를 하나만 받아야 한다. 인자 "
                            + method.getParameterCount()
                            + "개. "
                            + where);
        }
        if (!Modifier.isPublic(method.getModifiers())) {
            throw new IllegalStateException("@DurableEventHandler 메서드는 public이어야 한다. " + where);
        }
        if (AnnotatedElementUtils.hasAnnotation(method, Async.class)
                || AnnotatedElementUtils.hasAnnotation(userType, Async.class)) {
            throw new IllegalStateException(
                    "@DurableEventHandler는 @Async와 함께 붙일 수 없다. 실행 스레드는 이 장치가 정한다. " + where);
        }
        if (AnnotatedElementUtils.hasAnnotation(method, TransactionalEventListener.class)) {
            throw new IllegalStateException(
                    "@DurableEventHandler는 @TransactionalEventListener와 함께 붙일 수 없다. 전달 시점은 이 장치가"
                            + " 정한다. "
                            + where);
        }
        if (AnnotatedElementUtils.hasAnnotation(method, EventListener.class)) {
            throw new IllegalStateException(
                    "@DurableEventHandler는 @EventListener와 함께 붙일 수 없다. 전달 시점은 이 장치가 정한다. " + where);
        }
        Method invocable = AopUtils.selectInvocableMethod(method, bean.getClass());
        // 핸들러 클래스가 public이 아니어도 부를 수 있게 한다. Spring의 이벤트 리스너도 같은 방식으로 부른다
        ReflectionUtils.makeAccessible(invocable);
        return new Handler(id, method.getParameterTypes()[0], bean, invocable, userType);
    }

    /** 이 이벤트 클래스를 받는 핸들러다. 상위 타입이나 인터페이스로는 연결하지 않는다(플랜 D1). */
    List<Handler> handlersFor(Class<?> eventType) {
        return byEventType.getOrDefault(eventType, List.of());
    }

    Optional<Handler> find(String id) {
        return Optional.ofNullable(byId.get(id));
    }

    /** 표시된 핸들러 하나. 빈이 프록시이면 프록시의 메서드를 불러 빈의 부가 기능이 그대로 돈다. */
    record Handler(
            String id, Class<?> eventType, Object bean, Method method, Class<?> declaringType) {

        /**
         * 핸들러를 부른다. 핸들러가 던진 예외는 반사 호출의 포장을 벗겨 그대로 던진다. {@link Error}는 다시 전달로 회복할 실패가 아니므로 감싸지 않고
         * 그대로 올려 보낸다.
         */
        void invoke(Object event) throws Exception {
            try {
                method.invoke(bean, event);
            } catch (InvocationTargetException e) {
                Throwable target = e.getTargetException();
                if (target instanceof Exception exception) {
                    throw exception;
                }
                if (target instanceof Error error) {
                    throw error;
                }
                throw e;
            }
        }

        String describe() {
            return declaringType.getName() + "." + method.getName();
        }
    }
}
