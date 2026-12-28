package com.ssafy.kkugi.domain.workout.application;

import com.ssafy.kkugi.domain.workout.event.WorkoutSessionCompleted;
import com.ssafy.kkugi.domain.workout.model.ExerciseRepository;
import com.ssafy.kkugi.domain.workout.model.PersonalRecord;
import com.ssafy.kkugi.domain.workout.model.PersonalRecordJudge;
import com.ssafy.kkugi.domain.workout.model.PersonalRecordRepository;
import com.ssafy.kkugi.domain.workout.model.WorkoutMemberLockRepository;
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
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 운동 기록 하나를 저장하는 트랜잭션. 잠금 행을 준비하는 {@link WorkoutSessionService}만 부른다. */
@Service
public class WorkoutSessionWriter {
    private final WorkoutMemberLockRepository memberLocks;
    private final WorkoutSessionRepository repository;
    private final PersonalRecordRepository personalRecords;
    private final WorkoutScheduleRepository schedules;
    private final ExerciseRepository exercises;
    private final DurableEventPublisher events;
    private final Clock clock;

    @Autowired
    public WorkoutSessionWriter(
            WorkoutMemberLockRepository memberLocks,
            WorkoutSessionRepository repository,
            PersonalRecordRepository personalRecords,
            WorkoutScheduleRepository schedules,
            ExerciseRepository exercises,
            DurableEventPublisher events) {
        this(
                memberLocks,
                repository,
                personalRecords,
                schedules,
                exercises,
                events,
                Clock.system(WorkoutRecordData.SEOUL));
    }

    WorkoutSessionWriter(
            WorkoutMemberLockRepository memberLocks,
            WorkoutSessionRepository repository,
            PersonalRecordRepository personalRecords,
            WorkoutScheduleRepository schedules,
            ExerciseRepository exercises,
            DurableEventPublisher events,
            Clock clock) {
        this.memberLocks = memberLocks;
        this.repository = repository;
        this.personalRecords = personalRecords;
        this.schedules = schedules;
        this.exercises = exercises;
        this.events = events;
        this.clock = clock.withZone(WorkoutRecordData.SEOUL);
    }

    /**
     * 회원 잠금 행을 먼저 잠근 뒤 재전송인지 새 기록인지 판정해 저장한다.
     *
     * <p>잠금은 이 트랜잭션의 첫 쿼리여야 한다. MySQL의 REPEATABLE READ는 첫 일반 조회 때 읽는 시점을 고정한다. 잠그기 전에 조회하면, 기다리는 동안
     * 앞선 저장이 커밋한 세션과 개인 기록이 보이지 않아 잘못 판정한다.
     *
     * <p>새로 저장했을 때만 {@link WorkoutSessionCompleted}를 {@link DurableEventPublisher}로 발행하고, 커밋된 뒤에
     * 전달된다(S15P31E101-259 D2). 표시된 핸들러가 있으면 발행 기록이 저장과 함께 커밋되어 전달이 유실되지 않는다. 재전송·충돌·삭제된 기록에는 발행하지
     * 않는다.
     */
    @Transactional
    public WorkoutSessionStoreResult write(long memberId, UUID clientUuid, WorkoutRecordData data) {
        memberLocks
                .findForUpdateByMemberId(memberId)
                .orElseThrow(() -> new IllegalStateException("운동 저장 잠금 행이 없다. 탈퇴 정리와 겹쳤을 수 있다"));
        // 없는 UUID를 잠금 조회하면 빈 구간이 잠겨 다른 회원의 저장과 데드락이 난다. 있을 때만 잠근다
        var existing =
                repository.existsByClientUuid(clientUuid.toString())
                        ? repository.findLockedByClientUuid(clientUuid.toString())
                        : Optional.<WorkoutSession>empty();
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
}
