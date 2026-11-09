package com.ssafy.kkugi.domain.workout.model;

import static com.ssafy.kkugi.domain.workout.model.WorkoutRecordValues.require;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;

public record WorkoutRecordData(
        Long routineId,
        Long scheduleId,
        LocalDate scheduledDateSnapshot,
        String routineNameSnapshot,
        LocalDateTime startedAt,
        LocalDateTime endedAt,
        List<ExerciseData> startComposition,
        List<ExerciseData> performedComposition) {
    public static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    public long totalVolumeKg() {
        BigDecimal total = BigDecimal.ZERO;
        for (var exercise : performedComposition) {
            for (var set : exercise.sets()) {
                if (set.status() != WorkoutRecordSetStatus.COMPLETED) {
                    continue;
                }
                var actual = set.actual();
                if (actual.weightKg() == null || actual.reps() == null) {
                    continue;
                }
                total = total.add(actual.weightKg().multiply(BigDecimal.valueOf(actual.reps())));
            }
        }
        return total.setScale(0, RoundingMode.HALF_UP).longValueExact();
    }

    public WorkoutRecordData {
        require(routineId == null || routineId > 0, "루틴 ID가 올바르지 않다");
        require(scheduleId == null || scheduleId > 0, "일정 ID가 올바르지 않다");
        require((scheduleId == null) == (scheduledDateSnapshot == null), "일정 ID와 예정일을 함께 보관한다");
        require(scheduleId == null || routineId != null, "일정에는 루틴 출처가 필요하다");
        require(
                routineId == null
                        ? routineNameSnapshot == null
                        : routineNameSnapshot != null
                                && !routineNameSnapshot.isBlank()
                                && routineNameSnapshot.length() <= 100,
                "루틴 이름 사본이 올바르지 않다");
        checkTime(startedAt);
        checkTime(endedAt);
        startComposition = ordered(startComposition);
        performedComposition = ordered(performedComposition);
        for (var e : startComposition) {
            require(e.originStartOrder() == null && !e.skipped(), "시작 구성에는 수행 상태가 없다");
            for (var s : e.sets()) {
                require(
                        s.originStartSetNo() == null
                                && s.status() == WorkoutRecordSetStatus.PENDING,
                        "시작 구성에는 수행값이 없다");
            }
        }
    }

    public static LocalDateTime seoul(OffsetDateTime value) {
        require(value != null, "시각이 필요하다");
        var local = value.atZoneSameInstant(SEOUL).toLocalDateTime();
        checkTime(local);
        return local;
    }

    static void checkTime(LocalDateTime value) {
        require(
                value != null
                        && value.getYear() >= 1000
                        && value.getYear() <= 9999
                        && value.getNano() % 1000 == 0,
                "시각은 DATETIME(6) 범위와 마이크로초 정밀도를 지켜야 한다");
    }

    private static List<ExerciseData> ordered(List<ExerciseData> exercises) {
        require(exercises != null && exercises.stream().noneMatch(e -> e == null), "종목 구성이 필요하다");
        var ordered =
                exercises.stream()
                        .sorted(Comparator.comparingInt(ExerciseData::sortOrder))
                        .toList();
        require(
                ordered.stream().map(ExerciseData::sortOrder).distinct().count() == ordered.size(),
                "종목 순번은 중복될 수 없다");
        return ordered;
    }

    public void validateCompletion(LocalDateTime now) {
        require(
                now != null && !endedAt.isBefore(startedAt) && !endedAt.isAfter(now),
                "종료 시각이 올바르지 않다");
        long completed = 0;
        var origins = new HashSet<Integer>();
        for (var e : performedComposition) {
            ExerciseData origin = null;
            if (e.originStartOrder() != null) {
                require(origins.add(e.originStartOrder()), "시작 종목 대응은 중복될 수 없다");
                origin =
                        startComposition.stream()
                                .filter(s -> s.sortOrder() == e.originStartOrder())
                                .findFirst()
                                .orElse(null);
                require(
                        origin != null
                                && origin.exerciseId().equals(e.exerciseId())
                                && origin.recordType() == e.recordType()
                                && origin.weightType() == e.weightType(),
                        "대응하는 시작 종목이 없다");
            }
            var setOrigins = new HashSet<Integer>();
            for (var s : e.sets()) {
                if (s.originStartSetNo() != null) {
                    require(
                            origin != null
                                    && setOrigins.add(s.originStartSetNo())
                                    && origin.sets().stream()
                                            .anyMatch(t -> t.setNo() == s.originStartSetNo()),
                            "대응하는 시작 세트가 없다");
                }
                if (s.status() == WorkoutRecordSetStatus.COMPLETED) {
                    require(
                            !s.completedAt().isBefore(startedAt)
                                    && !s.completedAt().isAfter(endedAt),
                            "세트 완료 시각은 시작과 종료 사이여야 한다");
                    completed++;
                }
            }
        }
        require(completed > 0, "완료 세트가 하나 이상이어야 한다");
    }

    public record ExerciseData(
            int sortOrder,
            Integer originStartOrder,
            Long exerciseId,
            String exerciseName,
            ExerciseRecordType recordType,
            ExerciseWeightType weightType,
            int restSeconds,
            boolean skipped,
            List<SetData> sets) {
        public ExerciseData {
            require(
                    sortOrder > 0 && (originStartOrder == null || originStartOrder > 0),
                    "종목 순번은 양수여야 한다");
            require(
                    exerciseId != null
                            && exerciseId > 0
                            && exerciseName != null
                            && !exerciseName.isBlank()
                            && exerciseName.length() <= 100,
                    "종목 ID와 이름이 필요하다");
            require(restSeconds >= 0 && restSeconds <= 3600, "휴식은 0-3,600초여야 한다");
            var policy = new ExerciseRecordingPolicy(recordType, weightType);
            require(sets != null && sets.stream().noneMatch(s -> s == null), "세트 구성이 필요하다");
            require(skipped || !sets.isEmpty(), "건너뛰지 않은 종목의 목표 세트는 하나 이상이어야 한다");
            sets = sets.stream().sorted(Comparator.comparingInt(SetData::setNo)).toList();
            require(
                    sets.stream().map(SetData::setNo).distinct().count() == sets.size(),
                    "세트 순번은 중복될 수 없다");
            for (var set : sets) {
                set.target().validate(policy);
                if (set.actual() != null) {
                    set.actual().validate(policy);
                }
                require(
                        !skipped || set.status() != WorkoutRecordSetStatus.PENDING,
                        "건너뛴 종목의 남은 세트는 건너뜀이어야 한다");
            }
        }
    }

    public record SetData(
            int setNo,
            Integer originStartSetNo,
            WorkoutRecordValues target,
            WorkoutRecordValues actual,
            WorkoutRecordSetStatus status,
            LocalDateTime completedAt) {
        public SetData {
            require(
                    setNo > 0 && (originStartSetNo == null || originStartSetNo > 0),
                    "세트 순번은 양수여야 한다");
            require(target != null && status != null, "목표와 상태가 필요하다");
            if (status == WorkoutRecordSetStatus.COMPLETED) {
                require(actual != null, "완료한 세트에는 수행값이 필요하다");
                checkTime(completedAt);
            } else {
                require(actual == null && completedAt == null, "미수행 세트에는 수행값과 완료 시각이 없다");
            }
        }
    }
}
