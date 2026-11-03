package com.ssafy.kkugi.domain.coaching.application;

import java.time.LocalDate;

/**
 * 주간 리포트 도착 알림을 보내는 포트(S15P31E101-460 D8, ADR-0021·0022). 구현은 {@code infrastructure/fcm}이 한다. 업무
 * 트랜잭션 안에서 부르면 커밋된 뒤에 보내고, 롤백되면 보내지 않는다. 예외를 던지지 않는다.
 */
public interface WeeklyReportNotifier {

    void notifyArrival(Long memberId, LocalDate weekStartDate);
}
