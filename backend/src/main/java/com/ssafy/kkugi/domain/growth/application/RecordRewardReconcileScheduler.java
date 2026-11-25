package com.ssafy.kkugi.domain.growth.application;

import java.time.Duration;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 기록 보상 대사({@link RecordRewardReconciler})를 매시 17분(한국 시간)에 돌린다(S15P31E101-804).
 *
 * <p>범위는 지금보다 {@value #LAG_HOURS}시간 전까지의 {@value #WINDOW_HOURS}시간이다. 발행 기록 장치의 재시도는 처음 전달부터 약
 * 36분(5초, 30초, 5분, 30분)이면 끝나거나 멈춘다(ADR-0035). 그래서 1시간 전까지만 보면 아직 정상 경로가 처리 중인 기록을 빠진 것으로 세지 않는다.
 * 범위를 매시간 2시간씩 겹쳐 보므로 한 번 실패한 회차가 있어도 다음 회차가 같은 시간대를 다시 본다.
 *
 * <p>blue/green 배포 중 두 서버가 함께 떠도 작업 잠금으로 한 대만 돌린다(S15P31E101-509). 겹쳐 돌아도 지급과 알림 저장이 멱등이라 결과는 같다.
 *
 * <p>설정 {@code kkugi.growth.reconcile.enabled}(기본 켜짐)로 끈다. 테스트 설정은 끈다. 캐시된 테스트 컨텍스트에서 돌면 다른 테스트의
 * 회원에게 뱃지를 주기 때문이다. 테스트는 {@link RecordRewardReconciler}를 직접 부른다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
        name = "kkugi.growth.reconcile.enabled",
        havingValue = "true",
        matchIfMissing = true)
public class RecordRewardReconcileScheduler {

    static final String LOCK = "growthRecordRewardReconcile";
    static final String CRON = "0 17 * * * *";
    static final String ZONE = "Asia/Seoul";
    static final long LAG_HOURS = 1;
    static final long WINDOW_HOURS = 2;

    private final RecordRewardReconciler reconciler;
    private final GrowthAwardTime time;

    @SchedulerLock(name = LOCK, lockAtMostFor = "PT30M")
    @Scheduled(cron = CRON, zone = ZONE)
    public void hourly() {
        LocalDateTime to = time.now().minus(Duration.ofHours(LAG_HOURS));
        try {
            reconciler.reconcile(to.minus(Duration.ofHours(WINDOW_HOURS)), to);
        } catch (RuntimeException e) {
            log.error("기록 보상 대사가 중단되었다. 다음 회차가 같은 시간대를 다시 본다.", e);
        }
    }
}
