package com.ssafy.kkugi.global.event;

import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

/** 발행 기록 저장소(S15P31E101-792 플랜 D6). */
interface EventPublicationRepository extends JpaRepository<EventPublication, Long> {

    /** Hibernate가 {@code SKIP LOCKED}로 바꾸는 잠금 대기 값이다. */
    String SKIP_LOCKED = "-2";

    /**
     * 다시 전달할 차례가 된 처리되지 않은 줄이다(D9). 멈춘 줄은 {@code nextAttemptAt}이 비어 있어 비교에서 빠진다. 인덱스 {@code
     * (processed_at, next_attempt_at)}를 쓴다. 테스트(H2)와 운영(MySQL)에서 모두 도는 문법만 쓴다.
     */
    @Query(
            "select p from EventPublication p"
                    + " where p.processedAt is null and p.nextAttemptAt <= :now"
                    + " order by p.nextAttemptAt, p.id")
    List<EventPublication> findDue(@Param("now") LocalDateTime now, Pageable page);

    /** {@link #findDue}에서 다른 장치가 보내는 줄을 뺀다(ADR-0039). {@code excluded}는 비어 있으면 안 된다. */
    @Query(
            "select p from EventPublication p"
                    + " where p.processedAt is null and p.nextAttemptAt <= :now"
                    + " and p.handlerId not in :excluded"
                    + " order by p.nextAttemptAt, p.id")
    List<EventPublication> findDueExcept(
            @Param("now") LocalDateTime now,
            @Param("excluded") Collection<String> excluded,
            Pageable page);

    /**
     * 토픽 앞으로 쓴 줄 가운데 차례가 된 것을 잠가 가져온다(ADR-0039). 다른 서버가 잠근 줄은 기다리지 않고 건너뛴다. 부르는 쪽이 같은 트랜잭션에서 {@link
     * #postpone}으로 차례를 미뤄야 한다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = SKIP_LOCKED))
    @Query(
            "select p from EventPublication p"
                    + " where p.processedAt is null and p.nextAttemptAt <= :now"
                    + " and p.handlerId in :routeIds"
                    + " order by p.nextAttemptAt, p.id")
    List<EventPublication> lockDueForTopics(
            @Param("routeIds") Collection<String> routeIds,
            @Param("now") LocalDateTime now,
            Pageable page);

    @Modifying
    @Query("update EventPublication p set p.nextAttemptAt = :until where p.id in :ids")
    void postpone(@Param("ids") Collection<Long> ids, @Param("until") LocalDateTime until);

    @Modifying
    @Query(
            "update EventPublication p set p.processedAt = :now"
                    + " where p.id in :ids and p.processedAt is null")
    void markProcessed(@Param("ids") Collection<Long> ids, @Param("now") LocalDateTime now);

    /**
     * 이 시각보다 먼저 처리된 줄의 ID다(D11). 처리되지 않은 줄과 멈춘 줄은 {@code processedAt}이 비어 있어 빠진다. MySQL의 {@code
     * LIMIT}가 있는 {@code DELETE}는 H2에서 돌지 않으므로, ID를 먼저 고르고 {@code IN}으로 지운다.
     */
    @Query(
            "select p.id from EventPublication p"
                    + " where p.processedAt < :before"
                    + " order by p.processedAt, p.id")
    List<Long> findProcessedIdsBefore(@Param("before") LocalDateTime before, Pageable page);

    /** 더 전달하지 않는 줄(처리된 줄과 멈춘 줄)을 ID 순으로 읽는다. 탈퇴 회원의 줄을 고르는 {@link MemberEventPublications}가 쓴다. */
    @Query(
            "select p.id as id, p.payload as payload from EventPublication p"
                    + " where p.id > :after"
                    + " and (p.processedAt is not null or p.nextAttemptAt is null)"
                    + " order by p.id")
    List<FinishedPayload> findFinishedAfter(@Param("after") long after, Pageable page);

    interface FinishedPayload {
        Long getId();

        String getPayload();
    }

    /** 읽은 뒤에 사람이 되살린 줄은 지우지 않도록 조건을 다시 확인한다. */
    @Modifying
    @Query(
            "delete from EventPublication p where p.id in :ids"
                    + " and (p.processedAt is not null or p.nextAttemptAt is null)")
    int deleteFinished(@Param("ids") Collection<Long> ids);
}
