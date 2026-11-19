package com.ssafy.kkugi.global.event;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

/**
 * 유실되면 안 되는 이벤트 하나를 핸들러 하나에 전달할 기록이다(S15P31E101-792 플랜 D6, ADR-0035). 한 이벤트를 듣는 핸들러가 둘이면 두 줄이 생겨,
 * 한쪽만 실패해도 실패한 쪽에만 다시 전달한다.
 *
 * <p>발행한 쪽의 저장과 같은 트랜잭션에 쓰여 함께 커밋되거나 함께 롤백된다. {@code processedAt}이 비어 있고 {@code nextAttemptAt}이
 * 지났으면 릴레이가 다시 전달한다. {@code nextAttemptAt}이 비어 있으면 더 전달하지 않는 멈춘 줄이며, 사람이 볼 때까지 남는다.
 *
 * <p>{@code attempts}는 전달을 시작한 횟수다. 기록을 쓰는 순간 커밋 직후 전달을 맡기므로 1로 시작하고, 그 전달이 진행되는 5초 동안은 릴레이가 집지 않도록
 * {@code nextAttemptAt}을 미뤄 둔다(D8).
 *
 * <p>{@code createdAt}은 처리 지연 지표(D5)와 릴레이의 시각 비교가 같은 시계를 쓰도록 {@link EventPublicationTime}의 값을 직접
 * 넣는다. JVM 시계를 쓰는 {@code @CreationTimestamp}를 쓰지 않는 이유다. {@code payload}는 핸들러 인자 타입으로 되읽으므로 이벤트
 * 클래스를 옮겨도 남은 기록이 깨지지 않는다.
 */
@Entity
@Table(
        name = "event_publication",
        indexes =
                @Index(
                        name = "idx_event_publication_processed_at_next_attempt_at",
                        columnList = "processed_at, next_attempt_at"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EventPublication {

    /** 커밋 직후 전달이 진행되는 동안 릴레이가 같은 줄을 집지 않도록 미루는 시간(초). */
    static final long FIRST_RELAY_DELAY_SECONDS = 5;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 이벤트 클래스 이름. 진단용이며 핸들러를 찾는 데 쓰지 않는다. */
    @Column(name = "event_type", nullable = false, length = 255)
    private String eventType;

    @Column(name = "handler_id", nullable = false, length = 100)
    private String handlerId;

    /** 이벤트 본문. 조회 조건으로 쓰지 않으므로 JSON 하나로 둔다(스키마 규칙 2장). */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload", nullable = false)
    private String payload;

    @Column(name = "attempts", nullable = false)
    private int attempts;

    @Column(name = "next_attempt_at")
    private LocalDateTime nextAttemptAt;

    @Column(name = "processed_at")
    private LocalDateTime processedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    private EventPublication(
            String eventType, String handlerId, String payload, LocalDateTime createdAt) {
        this.eventType = eventType;
        this.handlerId = handlerId;
        this.payload = payload;
        this.attempts = 1;
        this.nextAttemptAt = createdAt.plusSeconds(FIRST_RELAY_DELAY_SECONDS);
        this.createdAt = createdAt;
    }

    /** 커밋 직후 전달을 맡길 새 기록. 첫 전달을 시작한 것으로 센다. */
    static EventPublication record(
            String eventType, String handlerId, String payload, LocalDateTime now) {
        return new EventPublication(eventType, handlerId, payload, now);
    }

    void markProcessed(LocalDateTime now) {
        this.processedAt = now;
    }

    boolean isProcessed() {
        return processedAt != null;
    }
}
