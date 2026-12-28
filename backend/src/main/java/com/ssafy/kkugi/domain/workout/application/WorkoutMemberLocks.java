package com.ssafy.kkugi.domain.workout.application;

import com.ssafy.kkugi.domain.workout.model.WorkoutMemberLock;
import com.ssafy.kkugi.domain.workout.model.WorkoutMemberLockRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

/**
 * 회원별 저장 잠금 행을 준비한다. 저장 트랜잭션을 열기 전에 부른다.
 *
 * <p>같은 회원의 첫 저장 둘이 겹치면 한쪽의 INSERT가 유일 제약에 걸리고 그 트랜잭션은 롤백된다. 저장 트랜잭션 안에서 만들면 저장까지 롤백되므로 저장소의 짧은
 * 트랜잭션에서 따로 만든다.
 */
@Component
@RequiredArgsConstructor
class WorkoutMemberLocks {

    private final WorkoutMemberLockRepository repository;

    /** 잠금 행이 없으면 만든다. 다른 요청이 먼저 만들었으면 그 행을 쓴다. */
    void prepare(long memberId) {
        if (repository.existsByMemberId(memberId)) {
            return;
        }
        try {
            repository.saveAndFlush(WorkoutMemberLock.forMember(memberId));
        } catch (DataIntegrityViolationException e) {
            if (!repository.existsByMemberId(memberId)) {
                throw e;
            }
        }
    }
}
