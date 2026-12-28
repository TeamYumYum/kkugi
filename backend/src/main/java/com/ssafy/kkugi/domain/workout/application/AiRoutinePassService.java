package com.ssafy.kkugi.domain.workout.application;

import com.ssafy.kkugi.domain.workout.model.AiRoutinePass;
import com.ssafy.kkugi.domain.workout.model.AiRoutinePassEntry;
import com.ssafy.kkugi.domain.workout.model.AiRoutinePassEntryRepository;
import com.ssafy.kkugi.domain.workout.model.AiRoutinePassEntryType;
import com.ssafy.kkugi.domain.workout.model.AiRoutinePassRepository;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecordData;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * AI 루틴 추천 이용권의 지급, 사용, 복원(ADR-0038).
 *
 * <p>무료 5회를 먼저 쓰고, 다 쓴 뒤 등록하는 작업이 이용권을 한 장 쓴다. 추천을 받지 못하고 끝난 작업의 이용권은 돌려준다. 사용과 복원은 작업 상태를 바꾸는
 * 트랜잭션에 참여한다. 작업만 끝나고 이용권이 돌아오지 않는 일이 없게 하려는 것이다.
 */
@Service
@RequiredArgsConstructor
public class AiRoutinePassService {
    private final AiRoutinePassRepository passes;
    private final AiRoutinePassEntryRepository entries;

    /**
     * 결제한 이용권을 준다. 같은 주문으로 여러 번 불러도 한 번만 준다. 동시에 부르면 유일 키에 걸린 쪽이 예외로 롤백되고, 다시 전달된 이벤트는 이력을 보고 끝난다.
     *
     * <p>READ COMMITTED로 연다. 기본 격리 수준에서는 첫 지급의 UPDATE가 없는 줄 자리에 갭 잠금을 남긴다. 처음 사는 회원 둘이 동시에 받으면 이어지는
     * INSERT가 서로의 갭 잠금을 기다려 데드락이 난다.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void grant(Long memberId, Long paymentOrderId, int quantity) {
        if (entries.existsByTypeAndSourceId(AiRoutinePassEntryType.GRANT, paymentOrderId)) {
            return;
        }
        entries.saveAndFlush(
                AiRoutinePassEntry.of(
                        memberId, AiRoutinePassEntryType.GRANT, paymentOrderId, quantity, now()));
        if (passes.add(memberId, quantity) == 0) {
            passes.saveAndFlush(AiRoutinePass.first(memberId, quantity));
        }
    }

    /** 남은 이용권 수. */
    @Transactional(readOnly = true)
    public int balance(Long memberId) {
        return passes.findById(memberId).map(AiRoutinePass::getBalance).orElse(0);
    }

    /** 작업에 한 장 쓴다. 거짓이면 남은 이용권이 없다. */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean use(Long memberId, Long jobId) {
        if (passes.useOne(memberId) == 0) {
            return false;
        }
        entries.saveAndFlush(
                AiRoutinePassEntry.of(memberId, AiRoutinePassEntryType.USE, jobId, 1, now()));
        return true;
    }

    /** 이용권을 쓴 작업인가. */
    @Transactional(readOnly = true)
    public boolean isUsedBy(Long jobId) {
        return entries.existsByTypeAndSourceId(AiRoutinePassEntryType.USE, jobId);
    }

    /** 작업이 쓴 이용권을 돌려준다. 이용권을 쓰지 않았거나 이미 돌려준 작업이면 아무것도 하지 않는다. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void restore(Long jobId) {
        AiRoutinePassEntry used =
                entries.findByTypeAndSourceId(AiRoutinePassEntryType.USE, jobId).orElse(null);
        if (used == null
                || entries.existsByTypeAndSourceId(AiRoutinePassEntryType.RESTORE, jobId)) {
            return;
        }
        entries.saveAndFlush(
                AiRoutinePassEntry.of(
                        used.getMemberId(), AiRoutinePassEntryType.RESTORE, jobId, 1, now()));
        passes.add(used.getMemberId(), 1);
    }

    private static LocalDateTime now() {
        return LocalDateTime.now(WorkoutRecordData.SEOUL);
    }
}
