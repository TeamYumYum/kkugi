package com.ssafy.kkugi.domain.workout.model;

import static com.ssafy.kkugi.domain.workout.WorkoutRecordFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class PersonalRecordRepositoryTest {
    private static final PersonalRecord.Kind KIND = PersonalRecord.Kind.RECORD;
    private static final PersonalRecord.Kind BASELINE = PersonalRecord.Kind.BASELINE;
    @Autowired private WorkoutSessionRepository sessions;
    @Autowired private PersonalRecordRepository repository;
    @Autowired private ExerciseRepository exercises;
    private long sessionId;

    @Test
    void readsMaximumForEachRequestedCombinationAndMemberOnly() {
        long exerciseId = catalog("pr562-ra");
        long otherExerciseId = catalog("pr562-rb");
        sessionId =
                sessions.saveAndFlush(
                                WorkoutSession.complete(
                                        562_100, UUID.randomUUID(), data(exerciseId), NOW))
                        .getId();
        var ten = new PersonalRecordJudge.Key(exerciseId, 10);
        var eight = new PersonalRecordJudge.Key(exerciseId, 8);
        var other = new PersonalRecordJudge.Key(otherExerciseId, 10);
        insert(562_100, ten, "60", PersonalRecord.Kind.BASELINE);
        insert(562_100, ten, "65", PersonalRecord.Kind.RECORD);
        insert(562_100, ten, "62.5", PersonalRecord.Kind.RECORD);
        insert(562_100, eight, "70", PersonalRecord.Kind.BASELINE);
        insert(562_100, other, "90", PersonalRecord.Kind.BASELINE);
        insert(562_200, ten, "100", PersonalRecord.Kind.BASELINE);

        var result = repository.findHighestWeights(562_100, List.of(ten, eight));
        assertThat(result).hasSize(2);
        assertThat(result)
                .filteredOn(b -> b.key().equals(ten))
                .singleElement()
                .satisfies(b -> assertThat(b.weightKg()).isEqualByComparingTo("65"));
        assertThat(result)
                .filteredOn(b -> b.key().equals(eight))
                .singleElement()
                .satisfies(b -> assertThat(b.weightKg()).isEqualByComparingTo("70"));
        assertThat(repository.findHighestWeights(562_100, List.of())).isEmpty();
    }

    /** 배포 중 회원 잠금을 모르는 옛 서버와 겹치면 같은 값이 두 번 올 수 있다. */
    @Test
    void insertingSameWeightAgainKeepsOneRowAndReturnsFalse() {
        long exerciseId = catalog("pr-dup");
        sessionId =
                sessions.saveAndFlush(
                                WorkoutSession.complete(
                                        562_300, UUID.randomUUID(), data(exerciseId), NOW))
                        .getId();
        var key = new PersonalRecordJudge.Key(exerciseId, 10);
        var candidate = new PersonalRecordJudge.Candidate(key, "운동", new BigDecimal("60"), END);

        assertThat(
                        repository.insertPersonalRecordIfAbsent(
                                562_300, sessionId, candidate, PersonalRecord.Kind.RECORD))
                .isTrue();
        assertThat(
                        repository.insertPersonalRecordIfAbsent(
                                562_300, sessionId, candidate, PersonalRecord.Kind.RECORD))
                .isFalse();
        assertThat(repository.countRecordsOwnedBy(562_300)).isEqualTo(1);
    }

    // 플랜 T1·T2. 횟수마다 가장 무거운 한 줄이 현재 PR이고, 내 회원 것만 돌아온다
    @Test
    void readsHeaviestRecordForEachRepsOfTheOwner() {
        long exerciseId = catalog("pr563-ra");
        long otherExerciseId = catalog("pr563-rb");
        sessionId =
                sessions.saveAndFlush(
                                WorkoutSession.complete(
                                        563_100, UUID.randomUUID(), data(exerciseId), NOW))
                        .getId();
        var five = new PersonalRecordJudge.Key(exerciseId, 5);
        var ten = new PersonalRecordJudge.Key(exerciseId, 10);
        insert(563_100, five, "100", PersonalRecord.Kind.BASELINE, END);
        insert(563_100, five, "110", PersonalRecord.Kind.RECORD, END.plusDays(1));
        insert(563_100, ten, "80", PersonalRecord.Kind.BASELINE, END);
        insert(563_100, new PersonalRecordJudge.Key(otherExerciseId, 5), "200", KIND, END);
        insert(563_200, five, "300", KIND, END);

        var current = repository.findCurrentRecords(563_100, exerciseId);

        assertThat(current)
                .extracting(CurrentPersonalRecord::reps, CurrentPersonalRecord::achievedAt)
                .containsExactly(tuple(5, END.plusDays(1)), tuple(10, END));
        assertThat(current.get(0).weightKg()).isEqualByComparingTo("110");
        assertThat(current.get(1).weightKg()).isEqualByComparingTo("80");
    }

    // 플랜 T3. 누적 PR 횟수는 kind='RECORD'만 센다. 기준선은 세지 않는다(Q-GROWTH-07)
    @Test
    void countsOnlyRecordKind() {
        long exerciseId = catalog("pr563-rc");
        sessionId =
                sessions.saveAndFlush(
                                WorkoutSession.complete(
                                        563_300, UUID.randomUUID(), data(exerciseId), NOW))
                        .getId();
        insert(563_300, new PersonalRecordJudge.Key(exerciseId, 5), "100", BASELINE, END);
        insert(563_300, new PersonalRecordJudge.Key(exerciseId, 8), "90", BASELINE, END);
        insert(563_300, new PersonalRecordJudge.Key(exerciseId, 5), "105", KIND, END);
        insert(563_300, new PersonalRecordJudge.Key(exerciseId, 5), "110", KIND, END);
        insert(563_300, new PersonalRecordJudge.Key(exerciseId, 8), "95", KIND, END);
        insert(563_400, new PersonalRecordJudge.Key(exerciseId, 5), "200", KIND, END);

        assertThat(repository.countRecordsOwnedBy(563_300)).isEqualTo(3);
    }

    // 플랜 T3-2(리뷰 R1 F5). 누적 PR 횟수는 종목과 반복 횟수를 가리지 않고 합산한다(Q-GROWTH-07)
    @Test
    void countsAcrossExercises() {
        long bench = catalog("pr563-re");
        long squat = catalog("pr563-rf");
        sessionId =
                sessions.saveAndFlush(
                                WorkoutSession.complete(
                                        563_600, UUID.randomUUID(), data(bench), NOW))
                        .getId();
        insert(563_600, new PersonalRecordJudge.Key(bench, 5), "100", KIND, END);
        insert(563_600, new PersonalRecordJudge.Key(bench, 10), "80", KIND, END);
        insert(563_600, new PersonalRecordJudge.Key(squat, 5), "140", KIND, END);

        assertThat(repository.countRecordsOwnedBy(563_600)).isEqualTo(3);
    }

    // 플랜 T4. PR이 하나도 없으면 누적 횟수가 0이고 현재 PR이 빈 목록이다
    @Test
    void emptyForMemberWithoutRecords() {
        long exerciseId = catalog("pr563-rd");

        assertThat(repository.countRecordsOwnedBy(563_500)).isZero();
        assertThat(repository.findCurrentRecords(563_500, exerciseId)).isEmpty();
    }

    private void insert(
            long member,
            PersonalRecordJudge.Key key,
            String weight,
            PersonalRecord.Kind kind,
            LocalDateTime achievedAt) {
        repository.insertPersonalRecordIfAbsent(
                member,
                sessionId,
                new PersonalRecordJudge.Candidate(key, "운동", new BigDecimal(weight), achievedAt),
                kind);
    }

    private void insert(
            long member, PersonalRecordJudge.Key key, String weight, PersonalRecord.Kind kind) {
        repository.insertPersonalRecordIfAbsent(
                member,
                sessionId,
                new PersonalRecordJudge.Candidate(key, "운동", new BigDecimal(weight), END),
                kind);
    }

    private long catalog(String sourceId) {
        return exercises
                .saveAndFlush(
                        new Exercise(
                                sourceId,
                                "운동",
                                "Exercise",
                                BodyPart.CHEST,
                                Equipment.BARBELL,
                                true,
                                new ExerciseRecordingPolicy(
                                        ExerciseRecordType.WEIGHT_REPS,
                                        ExerciseWeightType.EXTERNAL)))
                .getId();
    }
}
