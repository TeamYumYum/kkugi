package com.ssafy.kkugi.domain.meal.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Duration;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

/**
 * 식사 수정·삭제 한 번의 멱등 키. 같은 회원이 같은 키로 다시 보내면 처음 성공한 응답을 그대로 돌려주고 내용을 다시 쓰지 않는다.
 *
 * <p>보관 기간은 {@link #TTL}이다. 지난 줄은 정해진 시각 작업이 지운다.
 *
 * <p>{@code created_at}은 지금 시작 줄을 차지한 요청이 시작한 시각이다. 서버가 쓰기 도중에 죽어 시작 줄이 남으면, 이 시각에서 정해진 시간이 지난 뒤 같은
 * 키의 재시도가 줄을 넘겨받으며 이 시각을 새로 쓴다. 완료와 취소는 이 시각이 자기가 시작한 시각과 같을 때만 한다.
 */
@Entity
@Table(
        name = "meal_idempotency_key",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_meal_idempotency_member_key",
                        columnNames = {"member_id", "idempotency_key"}),
        indexes = @Index(name = "idx_meal_idempotency_expires_at", columnList = "expires_at"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MealIdempotencyKey {

    public static final Duration TTL = Duration.ofHours(24);
    public static final int KEY_MAX_LENGTH = 255;

    public enum Status {
        STARTED,
        SUCCEEDED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "member_id", nullable = false)
    private long memberId;

    @Column(name = "idempotency_key", nullable = false, length = KEY_MAX_LENGTH)
    private String idempotencyKey;

    @Column(name = "request_fingerprint", nullable = false, length = 64)
    private String requestFingerprint;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private Status status;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "response_body")
    private String responseBody;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public static MealIdempotencyKey start(
            long memberId, String idempotencyKey, String requestFingerprint, LocalDateTime now) {
        MealIdempotencyKey row = new MealIdempotencyKey();
        row.memberId = memberId;
        row.idempotencyKey = idempotencyKey;
        row.requestFingerprint = requestFingerprint;
        row.status = Status.STARTED;
        row.createdAt = now;
        row.expiresAt = now.plus(TTL);
        return row;
    }

    public boolean isExpired(LocalDateTime now) {
        return !now.isBefore(expiresAt);
    }

    public boolean fingerprintMatches(String fingerprint) {
        return requestFingerprint.equals(fingerprint);
    }

    public boolean isSucceeded() {
        return status == Status.SUCCEEDED;
    }

    /** 시작 줄을 차지한 요청이 {@code lease} 넘게 끝나지 않았다. 죽은 요청으로 보고 다른 요청이 넘겨받을 수 있다. */
    public boolean isStaleStart(LocalDateTime now, Duration lease) {
        return status == Status.STARTED && !now.isBefore(createdAt.plus(lease));
    }

    /** 이 줄이 아직 {@code leaseStartedAt}에 시작한 요청의 시작 줄이다. */
    public boolean isHeldBy(LocalDateTime leaseStartedAt) {
        return status == Status.STARTED && createdAt.equals(leaseStartedAt);
    }

    public void succeed(String responseBody) {
        this.status = Status.SUCCEEDED;
        this.responseBody = responseBody;
    }
}
