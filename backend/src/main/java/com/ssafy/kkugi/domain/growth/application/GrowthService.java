package com.ssafy.kkugi.domain.growth.application;

import com.ssafy.kkugi.domain.growth.model.DailyJudgmentRepository;
import com.ssafy.kkugi.domain.growth.model.GrowthRecordRepository;
import com.ssafy.kkugi.domain.growth.model.WeeklyJudgment;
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
 * 부른다(S15P31E101-167, ADR-0008). 주간 운동 목표 판정 결과는 {@code WeeklyWorkoutGoalJudgedHandler}가 {@link
 * #applyWeeklyResult}를 부른다(S15P31E101-259). 회원 탈퇴는 {@code GrowthWithdrawalHandler}가 {@link #erase}를
 * 부른다 (S15P31E101-285).
 *
 * <p>이 클래스는 트랜잭션을 열지 않는다. 쓰기는 {@link GrowthRecorder}의 한 번짜리 트랜잭션에서 일어나고, 그 트랜잭션이 롤백된 뒤에 여기서 재시도하거나
 * 경합 결과를 판단한다. 재조회가 새 트랜잭션이라 상대가 커밋한 행이 보인다.
 *
 * <p>호출자에게 트랜잭션이 있어도 {@code NOT_SUPPORTED}로 멈춰 두고 이 전제를 지킨다. 바깥 트랜잭션에 참여하면 버전 충돌을 다시 시도하지 못하고,
 * {@code @TransactionalEventListener(AFTER_COMMIT)} 핸들러에서는 이미 끝난 트랜잭션에 참여해 저장이 되지 않기 때문이다(리뷰 C1).
 *
 * <p>모든 쓰기는 회원별 잠금 행을 준비한 뒤에 시작한다(S15P31E101-225 설계 9·10). 잠금 행 생성 경합은 성장 기록 생성 경합과 같은 방식으로 판단한다.
 * 유일 제약에 걸린 쪽은 새 트랜잭션에서 다시 읽어 상대가 만들어 둔 것을 확인한다.
 */
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.NOT_SUPPORTED)
public class GrowthService {

    /** 버전 충돌 뒤 다시 시도하는 횟수. 최초 시도까지 합해 한 판정 결과를 최대 4번 처리한다(U10). */
    static final int MAX_RETRIES = 3;

    private final GrowthRecorder recorder;
    private final GrowthMemberLocks memberLocks;
    private final GrowthRecordRepository growthRecordRepository;
    private final DailyJudgmentRepository dailyJudgmentRepository;
    private final WeeklyJudgmentRepository weeklyJudgmentRepository;

    /** 성장을 시작한다(REQ-GROWTH-01). 같은 회원의 시작이 동시에 두 번 오면 유일 제약에 걸린 쪽은 이미 시작된 것으로 본다. */
    public void start(Long memberId, LocalDate startedOn) {
        prepareLock(memberId);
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
        prepareLock(memberId);
        applyWithRetry(
                () -> recorder.applyDaily(memberId, goalDate, achieved),
                () -> dailyJudgmentRepository.existsByMemberIdAndGoalDate(memberId, goalDate));
    }

    /** Coaching의 주간 운동 목표 판정 결과를 반영한다(REQ-GROWTH-07·13, REQ-COACH-16). */
    public void applyWeeklyResult(Long memberId, LocalDate weekStartDate, boolean achieved) {
        WeeklyJudgment.requireValid(memberId, weekStartDate);
        prepareLock(memberId);
        applyWithRetry(
                () -> recorder.applyWeekly(memberId, weekStartDate, achieved),
                () ->
                        weeklyJudgmentRepository.existsByMemberIdAndWeekStartDate(
                                memberId, weekStartDate));
    }

    /**
     * 운영이 확인한 주간 운동 목표의 문의 복구를 반영한다(REQ-GROWTH-13, Q-GROWTH-13, W15).
     *
     * <p>복구는 미달성을 달성으로 바로잡는 일이므로 달성 여부를 인자로 받지 않는다(설계 4·6, 2.2절 15번). 같은 복구를 몇 번 보내도 결과가 같다.
     *
     * <p>Coaching의 주간 판정 이벤트({@code WeeklyWorkoutGoalJudged}) 핸들러는 이 메서드가 아니라 {@link
     * #applyWeeklyResult}를 부른다(S15P31E101-259). 이 메서드를 부르는 운영 복구 경로는 아직 없으며 문의 복구 절차 작업에서 붙인다.
     */
    public void recoverWeeklyResult(Long memberId, LocalDate weekStartDate) {
        WeeklyJudgment.requireValid(memberId, weekStartDate);
        prepareLock(memberId);
        applyWithRetry(
                () -> recorder.recoverWeekly(memberId, weekStartDate),
                () -> isAchieved(memberId, weekStartDate));
    }

    /**
     * 탈퇴한 회원의 Growth 데이터를 지운다(REQ-MEMBER-10, Q-NF-04, S15P31E101-285 D7). 판정 반영과 같은 방식으로 잠금 행을 준비하고
     * 잡은 뒤 지운다. Growth 행이 하나도 없던 회원이면 잠금 행을 만들어 커밋한 뒤 삭제 트랜잭션에서 지운다. 삭제가 실패해 잠금 행이 남으면 정리 작업이 다시
     * 지운다(S15P31E101-290). 같은 회원을 두 번 지워도 결과가 같다.
     */
    public void erase(Long memberId) {
        prepareLock(memberId);
        recorder.erase(memberId);
    }

    /**
     * 업무 쓰기 전에 회원별 잠금 행을 준비한다(설계 10). 같은 회원의 첫 요청 둘이 겹치면 한쪽이 유일 제약에 걸리는데, 그 예외는 생성 트랜잭션을 롤백 전용으로
     * 만들므로 여기서만 판단할 수 있다. 상대가 만들어 두었으면 준비된 것으로 본다.
     */
    private void prepareLock(Long memberId) {
        try {
            memberLocks.create(memberId);
        } catch (DataIntegrityViolationException e) {
            if (!memberLocks.exists(memberId)) {
                throw e;
            }
        }
    }

    /**
     * 복구가 실제로 반영되었는지 본다. 그 주가 달성이면 복구의 목적이 이미 이루어진 것이다.
     *
     * <p>단순한 행 존재 여부로 보지 않는다. 미달성 행이 남아 있는데 저장이 실패한 경우를 "이미 반영됨"으로 오인하면 복구가 조용히 사라진다(설계 11).
     */
    private boolean isAchieved(Long memberId, LocalDate weekStartDate) {
        return weeklyJudgmentRepository
                .findByMemberIdAndWeekStartDate(memberId, weekStartDate)
                .filter(WeeklyJudgment::isAchieved)
                .isPresent();
    }

    /**
     * 버전 충돌이면 다시 읽어 다시 센다. 상한을 넘기면 마지막 충돌을 그대로 올려 보낸 쪽이 다시 보내게 한다(설계 결정 9). 같은 날짜·주가 동시에 들어와 유일 제약에
     * 걸렸고 그 기록이 이미 커밋되어 있으면 반영된 것으로 보고 조용히 끝낸다(규칙 7).
     *
     * <p>잠금 획득 실패({@code PessimisticLockingFailureException})는 여기서 잡지 않는다. 대기 시간을 넘겼거나 교착이 난 것은 정상
     * 경합이 아니므로 호출자가 보게 둔다(T17, 플랜 4장 U3).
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
