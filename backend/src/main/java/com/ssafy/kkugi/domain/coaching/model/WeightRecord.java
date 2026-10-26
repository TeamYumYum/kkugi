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

    /** 이보다 이른 날짜는 잘못 들어온 값으로 본다. */
    public static final LocalDate EARLIEST_DATE = LocalDate.of(1900, 1, 1);

    /**
     * 기록 날짜를 확인한다. {@code today} 이후이면 {@link ErrorCode#WEIGHT_DATE_IN_FUTURE}, {@link
     * #EARLIEST_DATE} 이전이면 {@link ErrorCode#INVALID_INPUT}. 저장소를 조회하기 전에 부를 수 있도록 따로 둔다.
     *
     * @param today 한국 시간 기준 오늘(REQ-NF-06). 시계는 호출자가 읽는다
     */
    public static void checkRecordedOn(LocalDate recordedOn, LocalDate today) {
        if (recordedOn.isAfter(today)) {
            throw new BusinessException(ErrorCode.WEIGHT_DATE_IN_FUTURE);
        }
        if (recordedOn.isBefore(EARLIEST_DATE)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }
    }

    /**
     * 회원이 직접 입력한 그날 체중. 날짜 조건은 {@link #checkRecordedOn}을 따른다.
     *
     * @param today 한국 시간 기준 오늘(REQ-NF-06). 시계는 호출자가 읽는다
     */
    public static WeightRecord record(
            Long memberId, LocalDate recordedOn, WeightKg weight, LocalDate today) {
        checkRecordedOn(recordedOn, today);
        WeightRecord record = new WeightRecord();
        record.memberId = memberId;
        record.recordedOn = recordedOn;
        record.weight = weight;
        record.source = WeightSource.MANUAL;
        return record;
    }

    /**
     * 온보딩 때 입력한 시작 체중으로 만드는 첫 기록(S15P31E101-230). 회원의 현재 몸무게는 Coaching 체중 기록이 갖고, Member는 시작 체중만
     * 갖는다.
     *
     * @param today 한국 시간 기준 오늘(REQ-NF-06). 시계는 호출자가 읽는다
     */
    public static WeightRecord startWeight(Long memberId, WeightKg weight, LocalDate today) {
        WeightRecord record = record(memberId, today, weight, today);
        record.source = WeightSource.ONBOARDING;
        return record;
    }

    /**
     * 회원이 그날 체중을 다시 기록하거나 고친다. 범위는 {@link WeightKg}가 이미 확인했다. 값을 정한 것이 회원이므로 출처는 {@link
     * WeightSource#MANUAL}이 된다. 온보딩 시작 체중 기록을 그날 회원이 고친 경우도 같다(S15P31E101-230 리뷰 1).
     */
    public void changeWeight(WeightKg weight) {
        this.weight = weight;
        this.source = WeightSource.MANUAL;
    }
}
