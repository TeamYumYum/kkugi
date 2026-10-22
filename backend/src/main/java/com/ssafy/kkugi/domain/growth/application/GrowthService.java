package com.ssafy.kkugi.domain.growth.application;

import com.ssafy.kkugi.domain.growth.model.DailyJudgmentRepository;
import com.ssafy.kkugi.domain.growth.model.GrowthRecordRepository;
import com.ssafy.kkugi.domain.growth.model.WeeklyJudgmentRepository;
import java.time.LocalDate;
import java.util.function.BooleanSupplier;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Growth가 받는 사실을 처리하는 유스케이스(플랜 설계 결정 4). 온보딩 완료는 {@code MemberOnboardedHandler}가 {@link #start}를
 * 부른다(S15P31E101-154). 하루 판정 결과는 {@code DailyGoalJudgedHandler}가 {@link #applyDailyResult}를
 * 부른다(S15P31E101-167, ADR-0008).
 *
 * <p>이 클래스는 트랜잭션을 열지 않는다. 쓰기는 {@link GrowthRecorder}의 한 번짜리 트랜잭션에서 일어나고, 그 트랜잭션이 롤백된 뒤에 여기서 재시도하거나
 * 경합 결과를 판단한다. 재조회가 새 트랜잭션이라 상대가 커밋한 행이 보인다.
 *
 * <p>호출자에게 트랜잭션이 있어도 {@code NOT_SUPPORTED}로 멈춰 두고 이 전제를 지킨다. 바깥 트랜잭션에 참여하면 버전 충돌을 다시 시도하지 못하고,
 * {@code @TransactionalEventListener(AFTER_COMMIT)} 핸들러에서는 이미 끝난 트랜잭션에 참여해 저장이 되지 않기 때문이다(리뷰 C1).
 */
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.NOT_SUPPORTED)
public class GrowthService {

    /** 버전 충돌 뒤 다시 시도하는 횟수. 최초 시도까지 합해 한 판정 결과를 최대 4번 처리한다(U10). */
    static final int MAX_RETRIES = 3;

    private final GrowthRecorder recorder;
    private final GrowthRecordRepository growthRecordRepository;
    private final DailyJudgmentRepository dailyJudgmentRepository;
    private final WeeklyJudgmentRepository weeklyJudgmentRepository;

    /** 성장을 시작한다(REQ-GROWTH-01). 같은 회원의 시작이 동시에 두 번 오면 유일 제약에 걸린 쪽은 이미 시작된 것으로 본다. */
    public void start(Long memberId, LocalDate startedOn) {
        try {
            recorder.start(memberId, startedOn);
        } catch (DataIntegrityViolationException e) {
            if (!growthRecordRepository.existsByMemberId(memberId)) {
                throw e;
            }
        }
    }

    /** Coaching의 하루 목표 판정 결과를 반영한다(REQ-GROWTH-06·07, REQ-COACH-11). */
    public void applyDailyResult(Long memberId, LocalDate goalDate, boolean achieved) {
        applyWithRetry(
                () -> recorder.applyDaily(memberId, goalDate, achieved),
                () -> dailyJudgmentRepository.existsByMemberIdAndGoalDate(memberId, goalDate));
    }

    /** Coaching의 주간 운동 목표 판정 결과를 반영한다(REQ-GROWTH-07·13, REQ-COACH-16). */
    public void applyWeeklyResult(Long memberId, LocalDate weekStartDate, boolean achieved) {
        applyWithRetry(
                () -> recorder.applyWeekly(memberId, weekStartDate, achieved),
                () ->
                        weeklyJudgmentRepository.existsByMemberIdAndWeekStartDate(
                                memberId, weekStartDate));
    }

    /**
     * 버전 충돌이면 다시 읽어 다시 센다. 상한을 넘기면 마지막 충돌을 그대로 올려 보낸 쪽이 다시 보내게 한다(설계 결정 9). 같은 날짜·주가 동시에 들어와 유일 제약에
     * 걸렸고 그 기록이 이미 커밋되어 있으면 반영된 것으로 보고 조용히 끝낸다(규칙 7).
     */
    private void applyWithRetry(Runnable attempt, BooleanSupplier alreadyStored) {
        for (int retries = 0; ; retries++) {
            try {
                attempt.run();
                return;
            } catch (OptimisticLockingFailureException e) {
                if (retries >= MAX_RETRIES) {
                    throw e;
                }
            } catch (DataIntegrityViolationException e) {
                if (alreadyStored.getAsBoolean()) {
                    return;
                }
                throw e;
            }
        }
    }
}
