package com.ssafy.kkugi.global.event;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

/**
 * 유실되면 안 되는 이벤트 하나를 핸들러 하나에 전달할 기록이다(S15P31E101-792 플랜 D6, ADR-0035). 한 이벤트를 듣는 핸들러가 둘이면 두 줄이 생겨,
 * 한쪽만 실패해도 실패한 쪽에만 다시 전달한다.
 *
 * <p>발행한 쪽의 저장과 같은 트랜잭션에 쓰여 함께 커밋되거나 함께 롤백된다. {@code processedAt}이 비어 있고 {@code nextAttemptAt}이
 * 지났으면 릴레이가 다시 전달한다. {@code nextAttemptAt}이 비어 있으면 더 전달하지 않는 멈춘 줄이며, 사람이 볼 때까지 남는다. 탈퇴한 회원의 줄만
 * {@link MemberEventPublications}가 지운다.
 *
 * <p>{@code attempts}는 전달을 시작한 횟수다. 기록을 쓰는 순간 커밋 직후 전달을 맡기므로 1로 시작하고, 그 전달이 진행되는 5초 동안은 릴레이가 집지 않도록
 * {@code nextAttemptAt}을 미뤄 둔다(D8). 릴레이는 전달하기 전에 줄을 차지하면서 {@code attempts}를 1 늘리고 {@code
 * nextAttemptAt}을 그 시도가 실패했을 때의 다음 시각으로 미룬다(D9). 그래서 실패할 때마다 다음 시도까지의 간격은 5초, 30초, 5분, 30분으로
 * 늘어난다(D4). 다섯 번째 시도(처음 전달 포함)가 실패하면 줄을 멈춘다. 다섯 번째 시도를 차지할 때도 30분 뒤로 미뤄 두므로, 그 시도 도중 서버가 꺼지면 30분 뒤
 * 릴레이가 결과를 모르는 다섯 번째 시도로 보고 멈춘다.
 *
 * <p>{@code createdAt}은 처리 지연 지표(D5)와 릴레이의 시각 비교가 같은 시계를 쓰도록 {@link EventPublicationTime}의 값을 직접
 * 넣는다. JVM 시계를 쓰는 {@code @CreationTimestamp}를 쓰지 않는 이유다. {@code payload}는 핸들러 인자 타입으로 되읽으므로 이벤트
 * 클래스를 옮겨도 남은 기록이 깨지지 않는다.
 *
 * <p>행을 차지하거나 멈출 때 바뀐 열만 갱신한다. 조회 후 다른 트랜잭션이 완료 시각을 커밋하면 기존 조회 결과로 완료 시각을 덮어쓰지 않는다.
 */
@Entity
@DynamicUpdate
@Table(
        name = "event_publication",
        indexes =
                @Index(
                        name = "idx_event_publication_processed_at_next_attempt_at",
                        columnList = "processed_at, next_attempt_at"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EventPublication {

    /** 전달을 시작할 수 있는 최대 횟수. 처음 전달을 포함한다. 이 횟수째 시도가 실패하면 줄을 멈춘다. */
    static final int MAX_ATTEMPTS = 5;

    /**
     * n번째 시도가 실패했을 때 다음 시도까지의 간격이다(n은 1부터). 다섯 번째 시도는 실패하면 멈추므로 다음 간격이 없지만, 그 시도 도중 서버가 꺼졌을 때 다시
     * 집히도록 마지막 간격을 한 번 더 쓴다.
     */
    static final List<Duration> RETRY_DELAYS =
            List.of(
                    Duration.ofSeconds(5),
                    Duration.ofSeconds(30),
                    Duration.ofMinutes(5),
                    Duration.ofMinutes(30));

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
        this.nextAttemptAt = createdAt.plus(delayAfterAttempt(1));
        this.createdAt = createdAt;
    }

    /** 커밋 직후 전달을 맡길 새 기록. 첫 전달을 시작한 것으로 센다. */
    static EventPublication record(
            String eventType, String handlerId, String payload, LocalDateTime now) {
        return new EventPublication(eventType, handlerId, payload, now);
    }

    /** 토픽 앞으로 쓰는 기록. {@link KafkaOutboxPublisher}가 커밋 직후 바로 집을 수 있게 차례를 미루지 않는다(ADR-0039). */
    static EventPublication forTopic(
            String eventType, String routeId, String payload, LocalDateTime now) {
        EventPublication publication = new EventPublication(eventType, routeId, payload, now);
        publication.nextAttemptAt = now;
        return publication;
    }

    static Duration delayAfterAttempt(int attempt) {
        return RETRY_DELAYS.get(Math.min(attempt, RETRY_DELAYS.size()) - 1);
    }

    /** 릴레이가 전달하기 전에 줄을 차지한다. 시도 횟수를 늘리고, 이 시도가 실패했을 때 다시 집을 시각으로 미룬다(D9). */
    void claim(LocalDateTime now) {
        this.attempts++;
        this.nextAttemptAt = now.plus(delayAfterAttempt(attempts));
    }

    /** 다섯 번 모두 시작했다. 이 줄을 다시 집었다면 다섯 번째 시도의 결과를 모르는 채 서버가 꺼진 것이다. */
    boolean hasNoAttemptLeft() {
        return attempts >= MAX_ATTEMPTS;
    }

    /** 더 전달하지 않는다. 처리되지 않은 채 남아 사람이 볼 때까지 지우지 않는다(D11). 탈퇴한 회원의 줄은 예외다. */
    void stop() {
        this.nextAttemptAt = null;
    }

    boolean isStopped() {
        return processedAt == null && nextAttemptAt == null;
    }

    void markProcessed(LocalDateTime now) {
        this.processedAt = now;
    }

    boolean isProcessed() {
        return processedAt != null;
    }
}
