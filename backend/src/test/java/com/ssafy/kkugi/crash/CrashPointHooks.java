package com.ssafy.kkugi.crash;

import com.ssafy.kkugi.domain.growth.model.MemberBadgeRepository;
import com.ssafy.kkugi.domain.meal.event.MealRecorded;
import com.ssafy.kkugi.global.event.DurableEventPublisher;
import org.aopalliance.intercept.MethodInterceptor;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 자식 서버에만 더하는 강제 종료 지점 연결이다. {@code @Configuration}을 붙이지 않는다. 붙이면 일반 테스트의 컴포넌트 스캔에 잡혀 모든 테스트 컨텍스트에
 * 지점이 생긴다. {@link RewardCrashChild}가 기본 소스로 직접 넘긴다.
 *
 * <p>운영 코드는 바꾸지 않고 빈을 한 겹 감싼다.
 *
 * <ul>
 *   <li>{@link DurableEventPublisher#publish}가 {@link MealRecorded}를 기록하면 그 트랜잭션에 커밋 뒤 콜백 두 개를 건다.
 *       가장 먼저 도는 것이 {@link CrashPoint#AFTER_MEAL_COMMIT}, 발행 장치의 즉시 전달 다음에 도는 것이 {@link
 *       CrashPoint#AFTER_PUBLISH}다.
 *   <li>{@link MemberBadgeRepository}로 획득 행을 저장하면 그 트랜잭션에서 가장 먼저 도는 커밋 뒤 콜백에 {@link
 *       CrashPoint#AFTER_REWARD}를 건다.
 * </ul>
 */
class CrashPointHooks {

    @Bean
    static BeanPostProcessor crashPointProxies() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String beanName) {
                if (bean instanceof DurableEventPublisher) {
                    ProxyFactory factory = new ProxyFactory(bean);
                    factory.setProxyTargetClass(true);
                    factory.addAdvice(
                            (MethodInterceptor)
                                    invocation -> {
                                        Object result = invocation.proceed();
                                        if ("publish".equals(invocation.getMethod().getName())
                                                && invocation.getArguments()[0]
                                                        instanceof MealRecorded) {
                                            afterCommit(
                                                    Ordered.HIGHEST_PRECEDENCE,
                                                    CrashPoint.AFTER_MEAL_COMMIT);
                                            afterCommit(
                                                    Ordered.LOWEST_PRECEDENCE,
                                                    CrashPoint.AFTER_PUBLISH);
                                        }
                                        return result;
                                    });
                    return factory.getProxy();
                }
                if (bean instanceof MemberBadgeRepository) {
                    ProxyFactory factory = new ProxyFactory(bean);
                    factory.addInterface(MemberBadgeRepository.class);
                    factory.addAdvice(
                            (MethodInterceptor)
                                    invocation -> {
                                        Object result = invocation.proceed();
                                        if (invocation.getMethod().getName().startsWith("save")) {
                                            afterCommit(
                                                    Ordered.HIGHEST_PRECEDENCE,
                                                    CrashPoint.AFTER_REWARD);
                                        }
                                        return result;
                                    });
                    return factory.getProxy();
                }
                return bean;
            }
        };
    }

    @Bean
    static ApplicationListener<ApplicationReadyEvent> crashChildReady() {
        return event -> {
            String port =
                    event.getApplicationContext().getEnvironment().getProperty("local.server.port");
            System.out.println("READY " + port);
            System.out.flush();
        };
    }

    private static void afterCommit(int order, CrashPoint point) {
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public int getOrder() {
                        return order;
                    }

                    @Override
                    public void afterCommit() {
                        point.pass();
                    }
                });
    }
}
