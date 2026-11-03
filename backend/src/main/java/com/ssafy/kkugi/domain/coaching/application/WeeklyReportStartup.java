package com.ssafy.kkugi.domain.coaching.application;

import java.time.LocalTime;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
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
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WeeklyReportStartup {

    static final LocalTime CREATE_AFTER = LocalTime.of(0, 30);
    static final LocalTime NOTIFY_AFTER = LocalTime.of(9, 0);

    private final DailyGoalJudgmentService dailyGoalJudgments;
    private final WeeklyWorkoutJudgmentService weeklyWorkoutJudgments;
    private final WeeklyReportService reports;
    private final WeeklyReportNotificationService notifications;
    private final CoachingToday today;

    @EventListener(ApplicationReadyEvent.class)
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
