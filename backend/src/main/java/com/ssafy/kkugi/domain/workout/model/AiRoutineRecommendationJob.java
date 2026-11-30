package com.ssafy.kkugi.domain.workout.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * AI 루틴 추천 작업 하나(S15P31E101-807). 회원이 등록하면 {@code PENDING}으로 만들어지고, 워커가 집어 실행한 뒤 {@code SUCCEEDED}나
 * {@code FAILED}로 끝난다.
 *
 * <p>상태 전이(집기, 끝내기, 다시 대기로)는 이 entity가 아니라 {@link AiRoutineRecommendationJobLeaseRepository}가 모두
 * 맡는다. 전이는 임대 토큰과 상태를 조건으로 건 UPDATE 한 번이어야 경쟁하는 워커 사이에서 안전하기 때문이다. 끝나면 설문, 체중, 임대를 비우는 규칙도 그쪽에만 있다.
 * 그래서 이 entity는 만들기와 읽기만 한다.
 *
 * <p>H2 테스트 스키마는 이 entity로 만들어지므로 생성 열 {@code active_member_id}가 일반 열이 되고 늘 NULL이다. 그 열의 유일 키도 없다.
 * 그래서 H2 테스트에서 "진행 중이면 409"는 서비스가 등록 전에 진행 중 작업 수를 세는 사전 확인이 맡는다. DB 제약이 동시 등록을 막는지는 MySQL 통합
 * 테스트({@code AiRoutineRecommendationJobConcurrencyIT})가 본다.
 */
@Entity
@Table(
        name = "ai_routine_recommendation_job",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_ai_routine_recommendation_job_member_id_client_request_id",
                        columnNames = {"member_id", "client_request_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AiRoutineRecommendationJob {
    /** 한 작업의 실행 시도 상한. LLM 호출마다 비용이 들어 두 번까지만 한다(플랜 결정 9). */
    public static final int MAX_ATTEMPTS = 2;

    /** 시도가 다해 끝난 작업의 실패 코드. 기존 동기 경로의 503 코드와 같은 이름이다. */
    public static final String UNAVAILABLE = "WORKOUT_AI_RECOMMENDATION_UNAVAILABLE";

    private static final BigDecimal MIN_WEIGHT_KG = new BigDecimal("20");
    private static final BigDecimal MAX_WEIGHT_KG = new BigDecimal("300");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "member_id", nullable = false, updatable = false)
    private Long memberId;

    /** 앱이 만든 등록 키(UUID 문자열). 같은 값의 재등록은 같은 작업을 받는다. */
    @Column(name = "client_request_id", nullable = false, updatable = false, length = 36)
    private String clientRequestId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private AiRoutineRecommendationJobStatus status;

    /** 워커가 AI에 보낼 설문. 끝나면 NULL로 비운다(플랜 결정 10). */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "survey")
    private Map<String, Object> survey;

    /** 앱이 보낸 체중. 없으면 워커가 프로필의 시작 체중을 쓴다. 끝나면 NULL로 비운다. */
    @Column(name = "weight_kg", precision = 8, scale = 2)
    private BigDecimal weightKg;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "lease_token", length = 36)
    private String leaseToken;

    /** 임대가 끝나는 DB 시각. DB의 {@code NOW(6)}로 정하고 비교한다. */
    @Column(name = "lease_until")
    private LocalDateTime leaseUntil;

    @Column(name = "recommendation_id")
    private Long recommendationId;

    @Column(name = "failure_code", length = 50)
    private String failureCode;

    /** AI 설명. 추천 행에는 저장하지 않으므로 작업 결과로 돌려주려고 둔다. 길이 상한은 AI 쪽 스키마가 지키고 이 칸은 TEXT다. */
    @Column(columnDefinition = "TEXT")
    private String comment;

    /** MySQL 생성 열. 진행 중이면 {@code member_id}, 끝나면 NULL이다. entity는 쓰지 않는다. */
    @Column(name = "active_member_id", insertable = false, updatable = false)
    private Long activeMemberId;

    /** 한국 시간. JVM 시간대에 맡기지 않고 서비스의 시계 값을 넣는다. */
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    /** 한국 시간. 끝낸 쪽이 서비스의 시계 값을 넣는다. 7일 정리의 기준이다. */
    @Column(name = "finished_at")
    private LocalDateTime finishedAt;

    /**
     * 등록된 작업을 만든다.
     *
     * @param survey 워커가 AI에 보낼 설문. 비어 있으면 안 된다
     * @param weightKg 앱이 보낸 체중(20-300). 없으면 null
     */
    public static AiRoutineRecommendationJob register(
            Long memberId,
            UUID clientRequestId,
            Map<String, Object> survey,
            BigDecimal weightKg,
            LocalDateTime createdAt) {
        if (memberId == null
                || memberId <= 0
                || clientRequestId == null
                || survey == null
                || survey.isEmpty()
                || (weightKg != null
                        && (weightKg.compareTo(MIN_WEIGHT_KG) < 0
                                || weightKg.compareTo(MAX_WEIGHT_KG) > 0))
                || createdAt == null) {
            throw new IllegalArgumentException("AI 루틴 추천 작업 값이 올바르지 않다");
        }
        AiRoutineRecommendationJob job = new AiRoutineRecommendationJob();
        job.memberId = memberId;
        job.clientRequestId = clientRequestId.toString();
        job.status = AiRoutineRecommendationJobStatus.PENDING;
        job.survey = new LinkedHashMap<>(survey);
        job.weightKg = weightKg;
        job.attempts = 0;
        job.createdAt = createdAt;
        return job;
    }

    public boolean isActive() {
        return status.isActive();
    }
}
