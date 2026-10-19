package com.ssafy.kkugi.domain.coaching.model;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/**
 * 체중 기록(ERD 5장 {@code weight_record}, 모델 문서 2.2). 회원·날짜당 하나이고, 같은 날 다시 기록하면 {@link #changeWeight}로
 * 그날 체중을 바꾼다. 날짜와 회원은 바꾸지 않고 지우지 않는다(Q-COACH-15). 규칙은 이 객체가 지킨다(ADR-0016).
 */
@Entity
@Table(
        name = "weight_record",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_weight_record_member_id_recorded_on",
                        columnNames = {"member_id", "recorded_on"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WeightRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Member ID 참조. 다른 컨텍스트라 객체로 들지 않는다. */
    @Column(name = "member_id", nullable = false)
    private Long memberId;

    @Column(name = "recorded_on", nullable = false)
    private LocalDate recordedOn;

    @Embedded private WeightKg weight;

    @Enumerated(EnumType.STRING)
    @Column(name = "source", nullable = false, length = 30)
    private WeightSource source;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    /** 같은 날 다시 기록하거나 체중을 고치면 바뀐다(Q-COACH-15). */
    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    /**
     * 회원이 직접 입력한 그날 체중. 기록 날짜가 {@code today} 이후이면 {@link ErrorCode#WEIGHT_DATE_IN_FUTURE}.
     *
     * @param today 한국 시간 기준 오늘(REQ-NF-06). 시계는 호출자가 읽는다
     */
    public static WeightRecord record(
            Long memberId, LocalDate recordedOn, WeightKg weight, LocalDate today) {
        if (recordedOn.isAfter(today)) {
            throw new BusinessException(ErrorCode.WEIGHT_DATE_IN_FUTURE);
        }
        WeightRecord record = new WeightRecord();
        record.memberId = memberId;
        record.recordedOn = recordedOn;
        record.weight = weight;
        record.source = WeightSource.MANUAL;
        return record;
    }

    /** 체중만 바꾼다. 범위는 {@link WeightKg}가 이미 확인했다. */
    public void changeWeight(WeightKg weight) {
        this.weight = weight;
    }
}
