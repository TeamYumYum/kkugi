package com.ssafy.kkugi.domain.growth.application;

import com.ssafy.kkugi.domain.growth.model.GrowthMemberLock;
import com.ssafy.kkugi.domain.growth.model.GrowthMemberLockRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 회원별 처리 잠금 행을 준비한다(플랜 S15P31E101-225 설계 10). 업무 쓰기와 같은 트랜잭션에 두지 않는다.
 *
 * <p>같은 회원의 첫 요청 둘이 겹치면 한쪽이 유일 제약에 걸린다. 그 예외는 트랜잭션을 롤백 전용으로 만들기 때문에 같은 트랜잭션 안에서 잡아 넘길 수 없다. 그래서 만드는
 * 일만 짧은 트랜잭션으로 떼어 두고, 경합 판단은 트랜잭션 밖의 {@link GrowthService}가 새 트랜잭션으로 다시 읽어서 한다.
 */
@Service
@RequiredArgsConstructor
public class GrowthMemberLocks {

    private final GrowthMemberLockRepository repository;

    /** 잠금 행이 없으면 만든다. 동시 생성 경합에서 진 쪽은 유일 제약 위반을 그대로 올려 보낸다. */
    @Transactional
    public void create(Long memberId) {
        if (repository.existsByMemberId(memberId)) {
            return;
        }
        repository.saveAndFlush(GrowthMemberLock.forMember(memberId));
    }

    /** 새 트랜잭션에서 다시 읽는다. 경합에서 진 쪽이 상대의 커밋을 보기 위해서다. */
    @Transactional(readOnly = true)
    public boolean exists(Long memberId) {
        return repository.existsByMemberId(memberId);
    }

    /**
     * 뱃지 지급 전에 잠금 행을 준비한다. 상대가 먼저 만들었으면 그것을 쓴다.
     *
     * <p>생성 경합에서 진 뒤 다시 읽었는데도 행이 없으면, 그 사이에 탈퇴 정리가 잠금 행까지 지운 것이다. 지급은 기록 저장 요청과 기록 이벤트 처리에 얹혀 돈다.
     * 여기서 예외를 올리면 탈퇴 경합 때문에 멀쩡한 요청이 실패하거나 이벤트가 헛되이 다시 전달된다. 그래서 줄 것이 없다고 보고 조용히 끝낸다(리뷰 R1 F1).
     *
     * <p>두 지급기({@link BadgeAwarder}, {@link FirstRecordBadgeAwarder})가 같은 규칙을 쓰므로 여기에 한 번만 둔다.
     *
     * @return 잠금 행이 준비됐으면 true
     */
    public boolean prepare(Long memberId) {
        try {
            create(memberId);
            return true;
        } catch (DataIntegrityViolationException e) {
            return exists(memberId);
        }
    }
}
