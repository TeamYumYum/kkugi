package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.PlanAdjustmentRepository;
import java.time.LocalDate;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 회원 한 명의 주간 목표 재조정(REQ-COACH-14, S15P31E101-498).
 *
 * <p>② 세 단계로 나눴다(D2). 스냅숏 읽기(읽기 전용) → 트랜잭션 밖 계산 요청 → 쓰기({@link PlanAdjustmentWriter}). 계산 서버를 기다리는
 * 동안 잠금과 DB 커넥션을 쥐지 않는다. 그래서 이 메서드에는 트랜잭션을 두지 않는다.
 */
@Service
@RequiredArgsConstructor
public class PlanAdjustmentService {

    private final PlanAdjustmentRepository adjustments;
    private final AdjustmentSnapshotReader reader;
    private final PlanAdjuster adjuster;
    private final PlanAdjustmentWriter writer;
    private final CoachingToday today;

    public WeeklyAdjustResult adjustWeekly(long memberId) {
        LocalDate day = today.get();
        LocalDate week = today.weekStart();
        if (adjustments.existsByMemberIdAndWeekStartDate(memberId, week)) {
            return WeeklyAdjustResult.SKIPPED;
        }
        Optional<AdjustmentSnapshot> snapshot = reader.read(memberId, day);
        if (snapshot.isEmpty()) {
            return WeeklyAdjustResult.SKIPPED;
        }
        AdjustOutcome outcome = adjuster.adjust(snapshot.get().request());
        if (outcome instanceof AdjustOutcome.Failed) {
            return WeeklyAdjustResult.FAILED;
        }
        return writer.apply(snapshot.get(), outcome, day, week);
    }
}
