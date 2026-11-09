package com.ssafy.kkugi.domain.workout.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 완료 세트의 실제 무게를 같은 종목·횟수의 이전 최고 무게와 비교한다. */
public final class PersonalRecordJudge {
    private PersonalRecordJudge() {}

    public record Key(long exerciseId, int reps) {}

    public record Best(Key key, BigDecimal weightKg) {}

    public record Candidate(
            Key key, String exerciseName, BigDecimal weightKg, LocalDateTime achievedAt) {}

    public record Judgment(List<Candidate> baselines, List<Candidate> newRecords) {
        public Judgment {
            baselines = List.copyOf(baselines);
            newRecords = List.copyOf(newRecords);
        }
    }

    public static List<Candidate> candidates(List<WorkoutRecordData.ExerciseData> exercises) {
        var heaviest = new LinkedHashMap<Key, Candidate>();
        for (var exercise : exercises) {
            for (var set : exercise.sets()) {
                var actual = set.actual();
                if (set.status() != WorkoutRecordSetStatus.COMPLETED
                        || actual == null
                        || actual.weightKg() == null
                        || actual.reps() == null) {
                    continue;
                }
                var key = new Key(exercise.exerciseId(), actual.reps());
                var candidate =
                        new Candidate(
                                key, exercise.exerciseName(), actual.weightKg(), set.completedAt());
                heaviest.merge(
                        key,
                        candidate,
                        (left, right) ->
                                left.weightKg().compareTo(right.weightKg()) >= 0 ? left : right);
            }
        }
        return List.copyOf(heaviest.values());
    }

    public static Judgment judge(
            List<Best> previous, List<WorkoutRecordData.ExerciseData> exercises) {
        Map<Key, BigDecimal> highest = new LinkedHashMap<>();
        for (var best : previous) {
            highest.merge(best.key(), best.weightKg(), BigDecimal::max);
        }
        var baselines = new ArrayList<Candidate>();
        var records = new ArrayList<Candidate>();
        for (var candidate : candidates(exercises)) {
            var before = highest.get(candidate.key());
            if (before == null) {
                baselines.add(candidate);
            } else if (candidate.weightKg().compareTo(before) > 0) {
                records.add(candidate);
            }
        }
        return new Judgment(baselines, records);
    }
}
