package com.ssafy.kkugi.domain.member.application;

import com.ssafy.kkugi.global.event.MemberEventPublications;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 최근에 탈퇴한 회원의 이벤트 발행 기록을 매일 지운다(REQ-NF-09, ADR-0035).
 *
 * <p>대상은 {@link WithdrawnMembers}의 정리 창(최근 7일) 안에 탈퇴한 회원이다. 매일 한국 시간 04:00과 서버 시작 때 돌아 탈퇴 후 최대 2일
 * 안에 지운다. 탈퇴할 때 아직 전달 중이던 줄은 다음 날 지운다. 여러 번 돌아도 결과가 같다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WithdrawnMemberEventCleanupScheduler {

    static final String LOCK = "member.withdrawn-event-cleanup";

    /** 정기 실행과 이름을 나눠, 04:00 직전에 시작한 서버의 최소 잠금이 정기 실행을 막지 않게 한다. */
    static final String STARTUP_LOCK = LOCK + ".startup";

    private final WithdrawnMembers withdrawnMembers;
    private final MemberEventPublications publications;

    @SchedulerLock(name = LOCK)
    @Scheduled(cron = "0 0 4 * * *", zone = "Asia/Seoul")
    public void daily() {
        run();
    }

    @SchedulerLock(name = STARTUP_LOCK)
    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        run();
    }

    private void run() {
        try {
            List<Long> memberIds = withdrawnMembers.idsInCleanupWindow();
            int deleted = publications.erase(memberIds);
            log.info("탈퇴 회원의 발행 기록을 정리했다. 대상={}, deleted={}", memberIds.size(), deleted);
        } catch (RuntimeException e) {
            // 서버 시작을 막지 않는다
            log.error("탈퇴 회원의 발행 기록 정리에 실패했다. 다음 실행 때 다시 시도한다.", e);
        }
    }
}
