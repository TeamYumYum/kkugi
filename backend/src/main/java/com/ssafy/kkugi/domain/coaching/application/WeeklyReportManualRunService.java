package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.CommentSource;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportRepository;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 관리자 수동 실행(S15P31E101-520). 한 회원·한 주의 주간 리포트를 지금 기록으로 다시 만들고 도착 알림을 바로 보낸다. 월요일을 기다리지 않고 실서버에서
 * 생성·AI 코멘트·알림을 확인하려는 시험용이다. backend 서버는 운영 겸용 한 대뿐이라 확인하는 동안만 켜고 바로 끈다(리뷰 X2, 배포 Runbook). "만든 뒤
 * 바뀌지 않는다"는 리포트 규칙의 예외는 이 실행뿐이다(D10).
 *
 * <p>순서는 대상 확인 → 지우기 → 다시 만들기 → 알림이다(D4). 단계마다 따로 커밋한다. 다시 만들기는 AI 호출을 트랜잭션 밖에서 하는 기존 {@link
 * WeeklyReportService#create}를 그대로 쓴다(D6). 하루 목표·주간 운동 판정은 다시 하지 않는다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WeeklyReportManualRunService {
    private final WeeklyReportService reports;
    private final WeeklyReportWriter writer;
    private final WeeklyReportNotificationService notifications;
    private final WeeklyReportRepository repository;
    private final CoachingToday today;

    /**
     * 실행 결과. 리포트 숫자와 코멘트 문장은 싣지 않는다(D9).
     *
     * @param commentSource 다시 만든 리포트의 코멘트 출처. FIXED는 그 주 기록이 없거나 AI가 실패한 경우다
     * @param notified 도착 알림 발송을 요청했는가. 기기에 실제로 갔는지는 뜻하지 않는다
     */
    public record Result(
            long memberId,
            LocalDate weekStartDate,
            CommentSource commentSource,
            boolean notified) {}

    /**
     * 다시 만들고 알린다. 월요일이 아니거나 지난주보다 늦거나 대상 회원이 아니면 400 INVALID_INPUT이고 아무것도 지우지 않는다. 지운 뒤 다른 실행이 먼저
     * 만들었으면 409 CONFLICT다(D7·D8). 이번 주는 막는다. 미완성 리포트가 그 주 정기 리포트와 알림을 대신해 버리기 때문이다(리뷰 X1).
     *
     * <p>지운 뒤 다시 만들기에서 예외가 나면 리포트가 없는 채로 500이다. 같은 요청을 다시 부르면 된다(리뷰 X3).
     */
    public Result run(long memberId, LocalDate weekStart) {
        if (weekStart.getDayOfWeek() != DayOfWeek.MONDAY) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "weekStartDate: 월요일이어야 한다");
        }
        if (!weekStart.isBefore(today.weekStart())) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "weekStartDate: 지난주 이전이어야 한다");
        }
        if (!reports.isTarget(memberId, weekStart)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "그 주에는 리포트 대상 회원이 아니다");
        }
        writer.delete(memberId, weekStart);
        boolean created;
        try {
            created = reports.create(memberId, weekStart);
        } catch (RuntimeException e) {
            log.error(
                    "주간 리포트 수동 실행: 지운 뒤 다시 만들지 못했다. 같은 요청을 다시 부른다. memberId={}, weekStart={}",
                    memberId,
                    weekStart,
                    e);
            throw e;
        }
        if (!created) {
            throw new BusinessException(ErrorCode.CONFLICT, "같은 주 리포트를 다른 실행이 먼저 만들었다. 다시 부른다");
        }
        boolean notified = notifications.notifyNow(memberId, weekStart);
        CommentSource source =
                repository
                        .findByMemberIdAndWeekStartDate(memberId, weekStart)
                        .map(report -> report.getContent().comment().source())
                        .orElse(null);
        // 응답이 nginx 대기 시간에 걸려 504로 끝나도 결과를 로그로 확인한다(리뷰 X7)
        log.info(
                "주간 리포트 수동 실행 끝. memberId={}, weekStart={}, commentSource={}, notified={}",
                memberId,
                weekStart,
                source,
                notified);
        return new Result(memberId, weekStart, source, notified);
    }
}
