package com.ssafy.kkugi.domain.workout.application;

import com.ssafy.kkugi.domain.workout.model.WorkoutRecordData;
import com.ssafy.kkugi.domain.workout.model.WorkoutSessionRepository;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class WorkoutSessionService {
    private final WorkoutSessionRepository repository;
    private final WorkoutMemberLocks memberLocks;
    private final WorkoutSessionWriter writer;
    private final Clock clock = Clock.system(WorkoutRecordData.SEOUL);

    /**
     * 완료한 운동 기록을 저장한다. 같은 회원의 저장은 한 번에 하나씩 처리하므로, 같은 UUID가 동시에 와도 하나만 저장하고 나머지는 재전송으로 판정한다.
     *
     * <p>잠금 행 준비와 저장은 서로 다른 트랜잭션이다. 바깥 트랜잭션 안에서 부르면 읽는 시점이 잠금보다 먼저 정해지므로 트랜잭션 밖에서만 부른다.
     *
     * <p>다른 회원이 같은 UUID를 동시에 처음 저장하면 한쪽은 유일 제약에 걸려 실패한다. 다시 보내면 회원 불일치로 판정한다.
     */
    public WorkoutSessionStoreResult store(long memberId, UUID clientUuid, WorkoutRecordData data) {
        checkIdentity(memberId, clientUuid);
        memberLocks.prepare(memberId);
        return writer.write(memberId, clientUuid, data);
    }

    @Transactional
    public WorkoutSessionDeleteResult delete(long memberId, UUID clientUuid) {
        checkIdentity(memberId, clientUuid);
        var existing = repository.findLockedByClientUuid(clientUuid.toString());
        if (existing.isEmpty()) {
            return new WorkoutSessionDeleteResult(WorkoutSessionDeleteResult.Status.NOT_FOUND);
        }
        var session = existing.get();
        if (!session.isOwnedBy(memberId)) {
            return new WorkoutSessionDeleteResult(WorkoutSessionDeleteResult.Status.OWNER_MISMATCH);
        }
        if (session.isDeleted()) {
            return new WorkoutSessionDeleteResult(
                    WorkoutSessionDeleteResult.Status.ALREADY_DELETED);
        }
        session.delete(now());
        repository.flush();
        return new WorkoutSessionDeleteResult(WorkoutSessionDeleteResult.Status.DELETED);
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock).truncatedTo(ChronoUnit.MICROS);
    }

    private static void checkIdentity(long memberId, UUID clientUuid) {
        if (memberId <= 0 || clientUuid == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "회원과 세션 UUID가 필요하다");
        }
    }
}
