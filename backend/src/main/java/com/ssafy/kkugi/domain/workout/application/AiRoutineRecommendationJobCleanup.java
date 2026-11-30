package com.ssafy.kkugi.domain.workout.application;

import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJobLeaseRepository;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecordData;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 끝난 지 7일이 지난 AI 루틴 추천 작업을 지운다(S15P31E101-807 플랜 결정 10). 진행 중 작업은 지우지 않는다. 언제 도는지는 {@link
 * AiRoutineRecommendationJobCleanupScheduler}가 정한다.
 */
@Slf4j
@Service
public class AiRoutineRecommendationJobCleanup {
    static final Duration RETENTION = Duration.ofDays(7);

    private final AiRoutineRecommendationJobLeaseRepository leases;
    private final Clock clock;

    @Autowired
    public AiRoutineRecommendationJobCleanup(AiRoutineRecommendationJobLeaseRepository leases) {
        this(leases, Clock.system(WorkoutRecordData.SEOUL));
    }

    AiRoutineRecommendationJobCleanup(
            AiRoutineRecommendationJobLeaseRepository leases, Clock clock) {
        this.leases = leases;
        this.clock = clock.withZone(WorkoutRecordData.SEOUL);
    }

    /** 지운 작업 수를 돌려준다. 기준은 한국 시간 {@code finished_at}이다. */
    @Transactional
    public int cleanUp() {
        int deleted = leases.deleteFinishedBefore(LocalDateTime.now(clock).minus(RETENTION));
        log.info("끝난 지 7일이 지난 AI 루틴 추천 작업을 지웠다. deleted={}", deleted);
        return deleted;
    }
}
