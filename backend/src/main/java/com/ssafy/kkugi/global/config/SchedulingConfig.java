package com.ssafy.kkugi.global.config;

import javax.sql.DataSource;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.provider.jdbctemplate.JdbcTemplateLockProvider;
import net.javacrumbs.shedlock.spring.annotation.EnableSchedulerLock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

/**
 * 정해진 시각에 도는 작업을 켜고, 그 작업이 서버 여러 대에서 한 번만 돌게 잠근다. 첫 사용처는 Coaching의 자정 하루 목표 판정이다(S15P31E101-167).
 *
 * <p>블루그린 배포 중에는 backend 두 인스턴스가 약 90초 함께 돈다(S15P31E101-508). 그래서 {@code @Scheduled} 메서드와 서버 시작
 * 작업에는 {@code @SchedulerLock}을 붙인다(S15P31E101-509). 잠금은 업무 DB의 {@code shedlock} 테이블에 두고, 만료는 DB 시계로
 * 비교한다. 다른 인스턴스가 잠금을 쥐고 있으면 이쪽은 기다리지 않고 그 회차를 건너뛴다. 모든 작업이 아직 하지 않은 것만 처리하므로 건너뛰어도 빠지는 일이 없다. 배포로
 * 멈추는 인스턴스는 하던 작업을 끝낸 뒤 꺼진다(Spring 종료 단계 기본 30초). 30초 넘게 도는 작업만 도중에 끊기고, 그 회차는 최대 잠금 동안 아무도 돌리지
 * 않는다(배포 Runbook).
 *
 * <p>잠금 이름은 메서드마다 하나다. 정기 실행과 서버 시작 실행이 한 클래스에 있으면 시작 실행은 {@code <이름>.startup}을 쓴다. 같은 이름이면 정기 시각
 * 직전에 시작한 서버의 최소 잠금이 그 회차를 막기 때문이다(S15P31E101-509 리뷰 U1). {@code SchedulerLockRuleTest}가 검사한다.
 *
 * <p>최대 잠금은 실행 중 인스턴스가 죽었을 때 잠금이 풀리는 시각이다. 최소 잠금은 두 인스턴스의 같은 회차가 몇 ms 차이로 시작할 때, 먼저 끝난 쪽 뒤에 다른 쪽이 또
 * 도는 것을 막는다. 테스트는 같은 컨텍스트에서 작업을 여러 번 부르므로 최소 잠금을 0으로 둔다.
 *
 * <p>잠금을 손으로 풀 때는 {@code shedlock} 행을 지우지 않고 {@code lock_until}을 과거로 바꾼다. ShedLock은 본 적 있는 잠금 이름의
 * 행이 있다고 보고 UPDATE만 시도하므로, 행을 지우면 그 작업은 서버를 다시 시작할 때까지 계속 건너뛰어진다.
 */
@Configuration
@EnableScheduling
@EnableSchedulerLock(
        defaultLockAtMostFor = "PT10M",
        defaultLockAtLeastFor = "${kkugi.scheduler-lock.lock-at-least-for:PT30S}")
public class SchedulingConfig {
    public static final String PAYMENT_SCHEDULER = "paymentTaskScheduler";

    /**
     * 결제 복구와 대사만 도는 스레드다(ADR-0038). 결제사가 느리면 한 회차가 수십 초 걸리는데, 기본 스케줄러는 스레드가 하나라 이벤트 릴레이와 자정 판정까지
     * 멈춘다. 기본 후보에서 빼서 다른 {@code @Scheduled}는 그대로 Boot의 기본 스케줄러를 쓴다.
     */
    @Bean(name = PAYMENT_SCHEDULER, defaultCandidate = false)
    ThreadPoolTaskScheduler paymentTaskScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(2);
        scheduler.setThreadNamePrefix("payment-scheduling-");
        return scheduler;
    }

    @Bean
    LockProvider lockProvider(DataSource dataSource) {
        return new JdbcTemplateLockProvider(
                JdbcTemplateLockProvider.Configuration.builder()
                        .withJdbcTemplate(new JdbcTemplate(dataSource))
                        .usingDbTime()
                        .build());
    }
}
