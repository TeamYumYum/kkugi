package com.ssafy.kkugi.domain.payment;

import com.ssafy.kkugi.NyamnyamApplication;
import com.ssafy.kkugi.domain.workout.application.AiRoutinePassService;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.aop.MethodBeforeAdvice;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.context.annotation.Bean;

/**
 * {@link PaymentCrashTest}가 띄웠다 죽이는 서버 프로세스. 운영과 같은 애플리케이션에 준비 알림과 멈춤 지점 하나만 더한다.
 *
 * <p>{@code -Dcrash.grant=N}이면 N번째 이용권 지급 직전에 멈추고 알린다. 결제는 PAID로 커밋됐고 이용권은 아직 없는 순간이다.
 */
public final class PaymentCrashChild {
    static final String READY = "READY ";
    static final String GRANTING = "GRANTING";

    private PaymentCrashChild() {}

    public static void main(String[] args) {
        new SpringApplication(NyamnyamApplication.class, Hooks.class).run(args);
    }

    /** {@code @Configuration}을 붙이지 않는다. 붙이면 일반 테스트의 컴포넌트 스캔에 잡힌다. */
    static class Hooks {
        @Bean
        static ApplicationListener<ApplicationReadyEvent> paymentCrashReady() {
            return event -> {
                System.out.println(
                        READY
                                + event.getApplicationContext()
                                        .getEnvironment()
                                        .getProperty("local.server.port"));
                System.out.flush();
            };
        }

        @Bean
        static BeanPostProcessor stopBeforeGrant() {
            int stopAt = Integer.getInteger("crash.grant", 0);
            AtomicInteger grants = new AtomicInteger();
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(Object bean, String name) {
                    if (stopAt == 0 || !(bean instanceof AiRoutinePassService)) {
                        return bean;
                    }
                    ProxyFactory proxy = new ProxyFactory(bean);
                    proxy.setProxyTargetClass(true);
                    proxy.addAdvice(
                            (MethodBeforeAdvice)
                                    (method, args, target) -> {
                                        if (method.getName().equals("grant")
                                                && grants.incrementAndGet() == stopAt) {
                                            System.out.println(GRANTING);
                                            System.out.flush();
                                            Thread.sleep(60_000);
                                        }
                                    });
                    return proxy.getProxy();
                }
            };
        }
    }
}
