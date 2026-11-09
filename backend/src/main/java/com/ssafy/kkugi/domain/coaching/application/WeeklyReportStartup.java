package com.ssafy.kkugi.domain.coaching.application;

import java.time.LocalTime;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 서버가 시작될 때 주간 리포트에 필요한 작업을 정해진 순서로 부른다(S15P31E101-460 리뷰 V1·V2).
 *
 * <ol>
 *   <li>하루 목표 판정: 일요일 달성 여부를 리포트가 읽는다
 *   <li>주간 운동 마감: 목표를 놓친 주의 미달성 판정을 리포트가 읽는다. 없으면 운동 항목이 목표 없음으로 굳는다
 *   <li>리포트 생성: 이번 주 월요일 00:30이 지났을 때만
 *   <li>도착 알림: 이번 주 월요일 09:00이 지났을 때만. 시작 때 만든 리포트에도 알림이 간다
 * </ol>
 *
 * <p>하루 목표와 주간 운동 스케줄러도 각자 시작 때 한 번 돈다. 두 판정은 이미 판정한 날·주를 건너뛰므로 여기서 한 번 더 불러도 결과가 같다. 각 단계의 실패는 로그만
 * 남기고 다음 단계로 간다. 서버 시작을 막지 않는다.
 *
 * <p>네 단계를 잠금 하나로 묶는다(S15P31E101-509). 단계마다 잠그면 다른 서버가 쥔 잠금 때문에 판정 단계만 건너뛰고 리포트를 먼저 만들 수 있어 순서가
 * 깨진다. 다른 서버의 정기 작업과 겹치는 경우는 판정 행 잠금과 알림 보냄 표시가 한 번만 남긴다.
 *
 * <p>서버 시작 실행은 시작 리스너가 아니라 1분 뒤 한 번 도는 {@code @Scheduled}다. 이유와 지연 설정은 {@link StartupJob}에
 * 있다(S15P31E101-579).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WeeklyReportStartup {

    /** 작업 잠금 이름. 서버가 여러 대여도 한 대만 돌린다(S15P31E101-509). */
    static final String LOCK = "coaching.weekly-report-startup";

    static final LocalTime CREATE_AFTER = LocalTime.of(0, 30);
    static final LocalTime NOTIFY_AFTER = LocalTime.of(9, 0);

    private final DailyGoalJudgmentService dailyGoalJudgments;
    private final WeeklyWorkoutJudgmentService weeklyWorkoutJudgments;
    private final WeeklyReportService reports;
    private final WeeklyReportNotificationService notifications;
    private final CoachingToday today;

    @SchedulerLock(name = LOCK)
    @Scheduled(initialDelayString = StartupJob.DELAY, timeUnit = TimeUnit.MINUTES)
    public void onStartup() {
        step("하루 목표 판정", dailyGoalJudgments::judgeUnjudgedDays);
        step("주간 운동 마감", weeklyWorkoutJudgments::closeUnjudgedWeeks);
        step(
                "주간 리포트 생성",
                () -> {
                    if (opened(CREATE_AFTER)) {
                        reports.createLastWeek();
                    }
                });
        step(
                "주간 리포트 알림",
                () -> {
                    if (opened(NOTIFY_AFTER)) {
                        notifications.notifyLastWeek();
                    }
                });
    }

    /** 이번 주 월요일의 그 시각이 지났는가(한국 시간). */
    private boolean opened(LocalTime at) {
        return !today.now().toLocalDateTime().isBefore(today.weekStart().atTime(at));
    }

    private static void step(String name, Runnable work) {
        try {
            work.run();
        } catch (RuntimeException e) {
            // 시계를 읽지 못한 경우도 여기서 잡는다. 다음 단계는 계속한다
            log.error("서버 시작 때 {} 작업이 실패했다. 다음 정기 실행 때 다시 시도한다.", name, e);
        }
    }
}
