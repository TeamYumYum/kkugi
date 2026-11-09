package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.member.application.WithdrawnMembers;
import java.util.List;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 최근에 탈퇴한 회원의 Coaching 데이터를 매일 다시 정리한다(REQ-MEMBER-10, Q-NF-04, S15P31E101-290). 탈퇴 커밋 전에 시작한 체중 기록,
 * 목표 설정, 하루 목표 생성, 주간 판정이 탈퇴 삭제보다 늦게 커밋되면 그 행이 남고, 삭제가 실패해도 다시 시도할 수단이 없어서다.
 *
 * <p>대상은 Member 공개 조회가 돌려주는 정리 창(최근 7일) 안의 탈퇴 회원이다. 회원마다 {@link CoachingMemberEraser}를 부르고, 그 부품이 새
 * 트랜잭션 하나에서 그 회원의 행을 정리한다. 부품은 회원 ID 조건의 일괄 문장이라 여러 번 불러도 결과가 같다. 한 회원이 실패해도 그 회원만 롤백되고 다음 회원을 계속
 * 처리하며, 실패한 회원은 창 안에 있는 동안 다음 날 다시 시도된다.
 *
 * <p>매일 한국 시간 04:00과 서버 시작 때 돈다. 04:00은 판정 작업(00:00, 00:01)과 겹치지 않는 시각이고, 시작 때 실행은 04:00에 서버가 꺼져
 * 있었던 날을 바로 메운다. 이렇게 해서 "탈퇴 후 최대 2일"(REQ-NF-09)을 지킨다. 서버가 여러 대여도 작업 잠금(S15P31E101-509)이 한 대만 돌린다.
 * 겹쳐 돌아도 일을 두 번 할 뿐 결과는 같다.
 *
 * <p>서버 시작 실행은 시작 리스너가 아니라 1분 뒤 한 번 도는 {@code @Scheduled}다. 이유와 지연 설정은 {@link StartupJob}에
 * 있다(S15P31E101-579).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CoachingWithdrawalCleanupScheduler {

    /** 정기 실행의 잠금 이름. 서버가 여러 대여도 한 대만 돌린다(S15P31E101-509). */
    static final String LOCK = "coaching.withdrawal-cleanup";

    /**
     * 서버 시작 실행의 잠금 이름. 정기 실행과 나눈다. 같은 이름이면 정기 시각 30초 전 안에 시작한 서버의 최소 잠금이 그 회차의 정기 실행을 막는다(리뷰 U1).
     * 시작 실행과 정기 실행이 겹치면 작업 자체가 이미 한 것을 건너뛰므로 한 번만 남는다.
     */
    static final String STARTUP_LOCK = LOCK + ".startup";

    static final String CRON = "0 0 4 * * *";
    static final String ZONE = "Asia/Seoul";

    private final WithdrawnMembers withdrawnMembers;
    private final CoachingMemberEraser eraser;

    @SchedulerLock(name = LOCK)
    @Scheduled(cron = CRON, zone = ZONE)
    public void daily() {
        run();
    }

    @SchedulerLock(name = STARTUP_LOCK)
    @Scheduled(initialDelayString = StartupJob.DELAY, timeUnit = TimeUnit.MINUTES)
    public void onStartup() {
        run();
    }

    private void run() {
        List<Long> memberIds;
        try {
            memberIds = withdrawnMembers.idsInCleanupWindow();
        } catch (RuntimeException e) {
            // 대상 조회 같은 전체 실패다. 서버 시작을 막지 않고 다음 실행 때 다시 시도한다
            log.error("탈퇴 회원의 Coaching 데이터 정리 작업이 대상을 읽지 못했다. 다음 실행 때 다시 시도한다.", e);
            return;
        }
        int failed = 0;
        for (Long memberId : memberIds) {
            try {
                eraser.erase(memberId);
            } catch (RuntimeException e) {
                failed++;
                log.error(
                        "탈퇴 회원의 Coaching 데이터 정리에 실패했다. 다음 실행 때 다시 시도한다. memberId={}", memberId, e);
            }
        }
        log.info("탈퇴 회원의 Coaching 데이터 정리 작업을 마쳤다. 대상={}, 실패={}", memberIds.size(), failed);
    }
}
