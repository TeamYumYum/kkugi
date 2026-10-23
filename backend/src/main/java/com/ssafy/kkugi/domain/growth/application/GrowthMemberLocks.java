package com.ssafy.kkugi.domain.growth.application;

import com.ssafy.kkugi.domain.growth.model.GrowthMemberLock;
import com.ssafy.kkugi.domain.growth.model.GrowthMemberLockRepository;
import lombok.RequiredArgsConstructor;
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
}
