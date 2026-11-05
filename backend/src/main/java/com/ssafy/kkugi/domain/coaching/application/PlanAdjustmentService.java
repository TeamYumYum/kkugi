package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.PlanAdjustmentRepository;
import java.time.LocalDate;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 회원 한 명의 주간 목표 재조정(REQ-COACH-14, S15P31E101-498).
 *
 * <p>② 세 단계로 나눴다(D2). 스냅숏 읽기(읽기 전용) → 트랜잭션 밖 계산 요청 → 쓰기({@link PlanAdjustmentWriter}). 계산 서버를 기다리는
 * 동안 잠금과 DB 커넥션을 쥐지 않는다. 바깥 트랜잭션 안에서 불리면 이 이점이 사라지므로 {@code NEVER}로 막는다(리뷰 U7).
 *
 * <p>③ 같은 주를 두 실행이 동시에 처리하면 조정 기록의 유일 키가 늦은 쪽을 막는다(D5). 이 위반은 오류가 아니라 "이미 처리됨"이다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PlanAdjustmentService {

    private final PlanAdjustmentRepository adjustments;
    private final AdjustmentSnapshotReader reader;
    private final PlanAdjuster adjuster;
    private final PlanAdjustmentWriter writer;
    private final CoachingToday today;

    @Transactional(propagation = Propagation.NEVER)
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
        if (outcome instanceof AdjustOutcome.Failed failed) {
            // 사유 코드로 계약 어긋남(HTTP_422)과 장애(UNREACHABLE)를 구분한다. 오류 본문과 건강 정보는 남기지 않는다(리뷰 U3)
            log.warn(
                    "주간 목표 재조정 계산이 실패했다. 다음 실행 때 다시 시도한다. memberId={}, reason={}",
                    memberId,
                    failed.reason());
            return WeeklyAdjustResult.FAILED;
        }
        try {
            return writer.apply(snapshot.get(), outcome, day, week);
        } catch (DataIntegrityViolationException e) {
            // 같은 주를 다른 실행이 먼저 썼다면 유일 키가 막은 것이다. 이 쓰기는 통째로 롤백되어 새 버전도 남지 않는다.
            // 기록이 없는데 위반이 났다면 다른 제약(열린 버전 유일 키 등)이므로 숨기지 않는다(리뷰 U7)
            if (adjustments.existsByMemberIdAndWeekStartDate(memberId, week)) {
                log.info("같은 주를 다른 실행이 먼저 처리했다. memberId={}", memberId);
                return WeeklyAdjustResult.SKIPPED;
            }
            throw e;
        }
    }
}
