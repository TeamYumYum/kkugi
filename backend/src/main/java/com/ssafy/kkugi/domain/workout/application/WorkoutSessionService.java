package com.ssafy.kkugi.domain.workout.application;

import com.ssafy.kkugi.domain.workout.model.WorkoutRecordData;
import com.ssafy.kkugi.domain.workout.model.WorkoutSession;
import com.ssafy.kkugi.domain.workout.model.WorkoutSessionRepository;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WorkoutSessionService {
    private final WorkoutSessionRepository repository;
    private final Clock clock;

    @Autowired
    public WorkoutSessionService(WorkoutSessionRepository repository) {
        this(repository, Clock.system(WorkoutRecordData.SEOUL));
    }

    WorkoutSessionService(WorkoutSessionRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock.withZone(WorkoutRecordData.SEOUL);
    }

    /** 최초 UUID 저장 경합은 재판정하지 않는다. 실패한 호출은 폰의 일시 오류 재전송으로 다시 판정한다. */
    @Transactional
    public WorkoutSessionStoreResult store(long memberId, UUID clientUuid, WorkoutRecordData data) {
        checkIdentity(memberId, clientUuid);
        var existing = repository.findLockedByClientUuid(clientUuid.toString());
        if (existing.isPresent()) {
            var session = existing.get();
            if (!session.isOwnedBy(memberId)) {
                return new WorkoutSessionStoreResult(
                        WorkoutSessionStoreResult.Status.OWNER_MISMATCH, null, null);
            }
            if (session.isDeleted()) {
                return new WorkoutSessionStoreResult(
                        WorkoutSessionStoreResult.Status.DELETED, session.getId(), null);
            }
            var content = session.content();
            var status =
                    content.equals(data)
                            ? WorkoutSessionStoreResult.Status.REPLAY
                            : WorkoutSessionStoreResult.Status.CONTENT_CONFLICT;
            return new WorkoutSessionStoreResult(status, session.getId(), content);
        }
        var session =
                repository.saveAndFlush(WorkoutSession.complete(memberId, clientUuid, data, now()));
        return new WorkoutSessionStoreResult(
                WorkoutSessionStoreResult.Status.CREATED, session.getId(), session.content());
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
