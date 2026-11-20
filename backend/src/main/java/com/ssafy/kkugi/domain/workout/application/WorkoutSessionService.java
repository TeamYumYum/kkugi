package com.ssafy.kkugi.domain.workout.application;

import com.ssafy.kkugi.domain.workout.event.WorkoutSessionCompleted;
import com.ssafy.kkugi.domain.workout.model.ExerciseRepository;
import com.ssafy.kkugi.domain.workout.model.PersonalRecord;
import com.ssafy.kkugi.domain.workout.model.PersonalRecordJudge;
import com.ssafy.kkugi.domain.workout.model.PersonalRecordRepository;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecordData;
import com.ssafy.kkugi.domain.workout.model.WorkoutSchedule;
import com.ssafy.kkugi.domain.workout.model.WorkoutScheduleRepository;
import com.ssafy.kkugi.domain.workout.model.WorkoutSession;
import com.ssafy.kkugi.domain.workout.model.WorkoutSessionRepository;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import com.ssafy.kkugi.global.event.DurableEventPublisher;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WorkoutSessionService {
    private final WorkoutSessionRepository repository;
    private final PersonalRecordRepository personalRecords;
    private final WorkoutScheduleRepository schedules;
    private final ExerciseRepository exercises;
    private final DurableEventPublisher events;
    private final Clock clock;

    @Autowired
    public WorkoutSessionService(
            WorkoutSessionRepository repository,
            PersonalRecordRepository personalRecords,
            WorkoutScheduleRepository schedules,
            ExerciseRepository exercises,
            DurableEventPublisher events) {
        this(
                repository,
                personalRecords,
                schedules,
                exercises,
                events,
                Clock.system(WorkoutRecordData.SEOUL));
    }

    WorkoutSessionService(
            WorkoutSessionRepository repository,
            PersonalRecordRepository personalRecords,
            WorkoutScheduleRepository schedules,
            ExerciseRepository exercises,
            DurableEventPublisher events,
            Clock clock) {
        this.repository = repository;
        this.personalRecords = personalRecords;
        this.schedules = schedules;
        this.exercises = exercises;
        this.events = events;
        this.clock = clock.withZone(WorkoutRecordData.SEOUL);
    }

    /**
     * 최초 UUID 저장 경합은 재판정하지 않는다. 실패한 호출은 폰의 일시 오류 재전송으로 다시 판정한다. 새로 저장했을 때만 {@link
     * WorkoutSessionCompleted}를 {@link DurableEventPublisher}로 발행하고, 커밋된 뒤에 전달된다(S15P31E101-259
     * D2). 표시된 핸들러가 있으면 발행 기록이 저장과 함께 커밋되어 전달이 유실되지 않는다. 재전송·충돌·삭제된 기록에는 발행하지 않는다.
     */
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
            return new WorkoutSessionStoreResult(
                    status,
                    session.getId(),
                    content,
                    List.of(),
                    status == WorkoutSessionStoreResult.Status.REPLAY
                            ? session.getCreatedAt()
                            : null);
        }
        var session = WorkoutSession.complete(memberId, clientUuid, data, now());
        checkCatalog(data);
        // 원본 없는 오프라인 기록은 저장하되 본인 소유 일정이 남아 있을 때만 연결한다(D50).
        WorkoutSchedule schedule =
                data.scheduleId() == null
                        ? null
                        : schedules.findOwnedForUpdate(data.scheduleId(), memberId).orElse(null);
        if (schedule != null) {
            schedule.ensureNotCompleted();
        }
        repository.saveAndFlush(session);
        if (schedule != null) {
            schedule.completeWith(session.getId());
            schedules.flush();
        }
        var newRecords = storePersonalRecords(memberId, session.getId(), data);
        events.publish(new WorkoutSessionCompleted(memberId, session.getId(), data.endedAt()));
        return new WorkoutSessionStoreResult(
                WorkoutSessionStoreResult.Status.CREATED,
                session.getId(),
                session.content(),
                newRecords,
                session.getCreatedAt());
    }

    private List<WorkoutSessionStoreResult.NewRecord> storePersonalRecords(
            long memberId, long sessionId, WorkoutRecordData data) {
        var keys =
                PersonalRecordJudge.candidates(data.performedComposition()).stream()
                        .map(PersonalRecordJudge.Candidate::key)
                        .toList();
        var previous = personalRecords.findHighestWeights(memberId, keys);
        var judgment = PersonalRecordJudge.judge(previous, data.performedComposition());
        for (var baseline : judgment.baselines()) {
            personalRecords.insertPersonalRecordIfAbsent(
                    memberId, sessionId, baseline, PersonalRecord.Kind.BASELINE);
        }
        var newRecords = new ArrayList<WorkoutSessionStoreResult.NewRecord>();
        for (var record : judgment.newRecords()) {
            if (personalRecords.insertPersonalRecordIfAbsent(
                    memberId, sessionId, record, PersonalRecord.Kind.RECORD)) {
                newRecords.add(
                        new WorkoutSessionStoreResult.NewRecord(
                                record.key().exerciseId(), record.exerciseName(),
                                record.key().reps(), record.weightKg()));
            }
        }
        return newRecords;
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

    /** 종목은 지우지 않으므로 존재만 본다. 제공 중단·기록 기준 변경은 거절하지 않는다(D33·D50). */
    private void checkCatalog(WorkoutRecordData data) {
        var ids =
                Stream.concat(
                                data.startComposition().stream(),
                                data.performedComposition().stream())
                        .map(WorkoutRecordData.ExerciseData::exerciseId)
                        .collect(Collectors.toSet());
        if (exercises.findAllById(ids).size() != ids.size()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "운동 종목을 찾을 수 없다");
        }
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
