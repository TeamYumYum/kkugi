package com.ssafy.kkugi.global.event;

import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 발행 기록 저장소(S15P31E101-792 플랜 D6). */
interface EventPublicationRepository extends JpaRepository<EventPublication, Long> {

    /**
     * 다시 전달할 차례가 된 처리되지 않은 줄이다(D9). 멈춘 줄은 {@code nextAttemptAt}이 비어 있어 비교에서 빠진다. 인덱스 {@code
     * (processed_at, next_attempt_at)}를 쓴다. 테스트(H2)와 운영(MySQL)에서 모두 도는 문법만 쓴다.
     */
    @Query(
            "select p from EventPublication p"
                    + " where p.processedAt is null and p.nextAttemptAt <= :now"
                    + " order by p.nextAttemptAt, p.id")
    List<EventPublication> findDue(@Param("now") LocalDateTime now, Pageable page);

    /**
     * 이 시각보다 먼저 처리된 줄의 ID다(D11). 처리되지 않은 줄과 멈춘 줄은 {@code processedAt}이 비어 있어 빠진다. MySQL의 {@code
     * LIMIT}가 있는 {@code DELETE}는 H2에서 돌지 않으므로, ID를 먼저 고르고 {@code IN}으로 지운다.
     */
    @Query(
            "select p.id from EventPublication p"
                    + " where p.processedAt < :before"
                    + " order by p.processedAt, p.id")
    List<Long> findProcessedIdsBefore(@Param("before") LocalDateTime before, Pageable page);
}
