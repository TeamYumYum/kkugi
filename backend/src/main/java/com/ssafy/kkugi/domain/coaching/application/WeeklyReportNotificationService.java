package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.WeeklyReport;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 지난주 주간 리포트의 도착 알림을 보낸다(REQ-COACH-09·12, S15P31E101-460 D8). 알림을 보내지 않은 리포트를 잠가 읽고, 보낸 시각을 적고, 같은
 * 트랜잭션에서 발송 포트를 부른다. 발송 구현은 커밋된 뒤에 보내므로 롤백되면 보내지 않는다. 그래서 리포트마다 알림은 많아야 한 번이다. 발송이 실패해도 다시 보내지
 * 않는다(Q-MEMBER-17). 알림 끄기(Q-COACH-13)는 미결이라 모두에게 보낸다.
 */
@Service
@RequiredArgsConstructor
public class WeeklyReportNotificationService {

    private final WeeklyReportRepository reports;
    private final WeeklyReportNotifier notifier;
    private final CoachingToday today;

    /** 지난주 리포트 중 알림을 보내지 않은 것에 보낸다. 보낸 수를 돌려준다. */
    @Transactional
    public int notifyLastWeek() {
        LocalDateTime now = today.now().toLocalDateTime();
        List<WeeklyReport> pending =
                reports.findUnnotifiedForUpdate(today.weekStart().minusWeeks(1));
        int sent = 0;
        for (WeeklyReport report : pending) {
            if (report.markNotified(now)) {
                notifier.notifyArrival(report.getMemberId(), report.getWeekStartDate());
                sent++;
            }
        }
        return sent;
    }

    /**
     * 한 회원·한 주 리포트의 도착 알림을 지금 보낸다. 관리자 수동 실행이 다시 만든 직후에 쓴다(S15P31E101-520 D6). 보낸 시각을 적은 트랜잭션이 커밋된
     * 뒤 발송한다. 리포트가 없거나 이미 보냈으면 거짓이다.
     */
    @Transactional
    public boolean notifyNow(long memberId, LocalDate weekStart) {
        LocalDateTime now = today.now().toLocalDateTime();
        // 잠가 읽는다. 월요일 9시 정기 알림과 겹쳐도 보낸 시각이 한쪽에만 적힌다(리뷰 X4)
        return reports.findOneForUpdate(memberId, weekStart)
                .filter(report -> report.markNotified(now))
                .map(
                        report -> {
                            notifier.notifyArrival(report.getMemberId(), report.getWeekStartDate());
                            return true;
                        })
                .orElse(false);
    }
}
