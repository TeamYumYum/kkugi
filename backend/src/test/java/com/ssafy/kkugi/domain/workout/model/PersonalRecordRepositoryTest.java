package com.ssafy.kkugi.domain.workout.model;

import static com.ssafy.kkugi.domain.workout.WorkoutRecordFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class PersonalRecordRepositoryTest {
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
