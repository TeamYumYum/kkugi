package com.ssafy.kkugi.global.event;

import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 릴레이를 3초마다, 그리고 서버 시작이 끝나면 한 번 바로 돌린다(S15P31E101-792 플랜 D10).
 *
 * <p>cron은 매분 1초부터 3초마다다. 0초에 몰리는 다른 정기 작업을 피한다. 최소 잠금을 1초로 따로 정하는 이유는 기본 최소 잠금 30초({@code
 * SchedulingConfig})를 그대로 쓰면 릴레이가 30초에 한 번만 돌기 때문이다. 1초면 두 서버의 같은 회차가 몇 ms 차이로 시작해도 한쪽만 돈다. 최대 잠금
 * 1분은 실행 중 서버가 죽었을 때 잠금이 풀리는 시각이다. 릴레이는 차지만 하고 전달은 실행기에 넘기므로 1분이면 충분하다.
 *
 * <p>시작 실행은 다른 잠금 이름({@value #STARTUP_LOCK})을 쓴다. 같은 이름이면 시작 실행의 최소 잠금이 정기 회차를 막는다({@code
 * SchedulerLockRuleTest}). 시작 실행은 차지만 하는 짧은 작업이라 {@code ApplicationReadyEvent}에서 바로 돌려도 health 확인을
 * 늦추지 않는다.
 *
 * <p>설정 {@code kkugi.event.publication.relay-enabled}(기본 켜짐)로 끌 수 있다. 테스트 설정은 끈다. 캐시된 테스트 컨텍스트에서
 * 릴레이가 저절로 돌면 다른 테스트의 기록을 집기 때문이다. 테스트는 {@link EventPublicationRelay}를 직접 부른다.
 */
@Slf4j
@Component
@ConditionalOnProperty(
        name = "kkugi.event.publication.relay-enabled",
        havingValue = "true",
        matchIfMissing = true)
class EventPublicationRelayScheduler {

    static final String LOCK = "eventPublicationRelay";
    static final String STARTUP_LOCK = LOCK + ".startup";

    private final EventPublicationRelay relay;

    EventPublicationRelayScheduler(EventPublicationRelay relay) {
        this.relay = relay;
    }

    @Scheduled(cron = "1/3 * * * * *")
    @SchedulerLock(name = LOCK, lockAtLeastFor = "PT1S", lockAtMostFor = "PT1M")
    public void everyThreeSeconds() {
        run();
    }

    @EventListener(ApplicationReadyEvent.class)
    @SchedulerLock(name = STARTUP_LOCK, lockAtLeastFor = "PT1S", lockAtMostFor = "PT1M")
    public void onStartup() {
        run();
    }

    private void run() {
        try {
            relay.relay();
        } catch (RuntimeException e) {
            log.error("발행 기록 릴레이가 실패했다. 다음 회차에 다시 시도한다.", e);
        }
    }
}
