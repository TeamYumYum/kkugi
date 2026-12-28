package com.ssafy.kkugi.domain.payment.application;

import static com.ssafy.kkugi.global.config.SchedulingConfig.PAYMENT_SCHEDULER;

import com.ssafy.kkugi.domain.payment.application.PaymentGateway.Provider;
import java.time.Duration;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 결제 복구와 대사의 정기 실행(ADR-0038). 결제를 끈 서버에서는 결제사를 부르지 않는다.
 *
 * <ul>
 *   <li>복구: 5초마다. 확인할 때가 된 주문만 집으므로 평소에는 조회 한 번으로 끝난다.
 *   <li>짧은 대사: 10분마다 최근 2시간. 회원이 돈만 내고 기다리는 시간을 줄인다.
 *   <li>긴 대사: 매일 05:10에 최근 3일. 결제사나 서버가 오래 멈춰 짧은 대사가 놓친 거래를 찾는다.
 * </ul>
 *
 * <p>서버가 작업 도중에 죽으면 잠금은 {@code lockAtMostFor}까지 남아 다른 서버의 복구를 막는다. 그래서 짧게 둔다. 작업이 잠금보다 오래 걸려 두 서버가
 * 겹쳐 돌아도, 주문은 조건부 UPDATE로 한 서버만 집고 불일치는 유일 키로 한 번만 남는다.
 *
 * <p>설정 {@code kkugi.payment.scheduler-enabled}(기본 켜짐)로 끈다. 테스트는 끄고 서비스를 직접 부른다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
        name = "kkugi.payment.scheduler-enabled",
        havingValue = "true",
        matchIfMissing = true)
public class PaymentScheduler {
    static final String RECOVERY_LOCK = "payment.recovery";
    static final String RECONCILIATION_LOCK = "payment.reconciliation";
    static final String DAILY_RECONCILIATION_LOCK = "payment.reconciliation.daily";

    /** 방금 끝난 승인은 원장 커밋이 아직 진행 중일 수 있다. 이만큼 지난 거래까지만 비교한다. */
    static final Duration SETTLE_DELAY = Duration.ofMinutes(2);

    private final PaymentRecoveryService recovery;
    private final PaymentReconciliationService reconciliation;
    private final PaymentGateway gateway;
    private final PaymentClock clock;
    private final PaymentSettlementService settlement;

    /** 결제를 끄면 이미 승인을 부른 주문도 확인하지 못한다. 남은 주문이 있으면 알린다. */
    @EventListener(ApplicationReadyEvent.class)
    @SchedulerLock(name = "payment.unresolved-when-off.startup", lockAtMostFor = "PT1M")
    public void warnUnresolvedWhenOff() {
        if (gateway.provider() == Provider.OFF) {
            long unresolved = settlement.countUnresolved();
            if (unresolved > 0) {
                log.error("결제를 껐는데 결과를 모르는 주문이 남아 있다. 다시 켜야 확정된다. count={}", unresolved);
            }
        }
    }

    @Scheduled(cron = "2/5 * * * * *", zone = "Asia/Seoul", scheduler = PAYMENT_SCHEDULER)
    @SchedulerLock(name = RECOVERY_LOCK, lockAtLeastFor = "PT1S", lockAtMostFor = "PT1M")
    public void recover() {
        if (gateway.provider() == Provider.OFF) {
            return;
        }
        try {
            recovery.recoverDue();
        } catch (RuntimeException e) {
            log.error("결제 복구 작업이 실패했다. 다음 회차에 다시 시도한다.", e);
        }
    }

    @Scheduled(cron = "20 3/10 * * * *", zone = "Asia/Seoul", scheduler = PAYMENT_SCHEDULER)
    @SchedulerLock(name = RECONCILIATION_LOCK, lockAtMostFor = "PT10M")
    public void reconcileRecent() {
        reconcile(Duration.ofHours(2));
    }

    @Scheduled(cron = "0 10 5 * * *", zone = "Asia/Seoul", scheduler = PAYMENT_SCHEDULER)
    @SchedulerLock(name = DAILY_RECONCILIATION_LOCK, lockAtMostFor = "PT30M")
    public void reconcileDaily() {
        reconcile(Duration.ofDays(3));
    }

    private void reconcile(Duration window) {
        if (gateway.provider() == Provider.OFF) {
            return;
        }
        try {
            LocalDateTime to = clock.now().minus(SETTLE_DELAY);
            log.info("결제 대사를 마쳤다. {}", reconciliation.reconcile(to.minus(window), to));
        } catch (RuntimeException e) {
            log.error("결제 대사 작업이 실패했다. 다음 회차에 다시 시도한다.", e);
        }
    }
}
