package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.WeeklyReport;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 주간 리포트 하나를 저장하는 짧은 트랜잭션(S15P31E101-460 D7). 회원마다 새 트랜잭션을 열어 한 회원의 실패가 다른 회원을 막지 않게 한다. 같은 회원·주가
 * 동시에 저장되면 유일 키에 걸린 쪽이 롤백되고, 그 예외는 이 트랜잭션 밖의 {@link WeeklyReportService}가 판단한다.
 */
@Component
@RequiredArgsConstructor
public class WeeklyReportWriter {

    private final WeeklyReportRepository repository;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public WeeklyReport write(WeeklyReport report) {
        return repository.saveAndFlush(report);
    }
}
