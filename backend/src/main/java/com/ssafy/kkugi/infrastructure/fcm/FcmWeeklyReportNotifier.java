package com.ssafy.kkugi.infrastructure.fcm;

import com.ssafy.kkugi.domain.coaching.application.WeeklyReportNotifier;
import java.time.LocalDate;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 주간 리포트 도착 알림을 {@link FcmNotifier}로 보낸다(S15P31E101-460 D8, ADR-0021·0022). 알림 키는 {@code
 * WEEKLY_REPORT:<주 월요일>}이고, 폰은 추가 데이터 {@code weekStartDate}로 그 리포트를 연다. 본문에는 숫자를 넣지 않는다.
 */
@Component
@RequiredArgsConstructor
class FcmWeeklyReportNotifier implements WeeklyReportNotifier {

    static final String KEY_PREFIX = "WEEKLY_REPORT:";
    static final String FIELD_WEEK_START_DATE = "weekStartDate";
    static final String TITLE = "지난주 리포트가 도착했어요";
    static final String BODY = "지난주 식단과 운동을 한눈에 확인해 보세요.";

    private final FcmNotifier notifier;

    @Override
    public void notifyArrival(Long memberId, LocalDate weekStartDate) {
        notifier.send(memberId, messageOf(weekStartDate));
    }

    static PushMessage messageOf(LocalDate weekStartDate) {
        return new PushMessage(
                KEY_PREFIX + weekStartDate,
                TITLE,
                BODY,
                Map.of(FIELD_WEEK_START_DATE, weekStartDate.toString()));
    }
}
