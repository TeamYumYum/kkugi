package com.ssafy.kkugi.domain.workout.model;

import static com.ssafy.kkugi.domain.workout.model.BodyPart.ARM;
import static com.ssafy.kkugi.domain.workout.model.BodyPart.BACK;
import static com.ssafy.kkugi.domain.workout.model.BodyPart.CARDIO;
import static com.ssafy.kkugi.domain.workout.model.BodyPart.CHEST;
import static com.ssafy.kkugi.domain.workout.model.BodyPart.CORE;
import static com.ssafy.kkugi.domain.workout.model.BodyPart.LOWER_BODY;
import static com.ssafy.kkugi.domain.workout.model.BodyPart.SHOULDER;
import static com.ssafy.kkugi.domain.workout.model.ExerciseRecordType.DURATION;
import static com.ssafy.kkugi.domain.workout.model.ExerciseRecordType.REPS;
import static com.ssafy.kkugi.domain.workout.model.ExerciseRecordType.WEIGHT_REPS;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 주간 운동 목표에 맞는 추천 루틴을 계산한다(REQ-WORKOUT-32, D52, D53, S15P31E101-488). 저장도 조회도 없는 순수 계산이다. 종목은 DB ID
 * 대신 시드의 원본 번호(source_id)로 적는다. 운동 ID로 바꾸고 저장하는 일은 호출하는 쪽이 한다.
 */
public final class RoutineRecommender {
    private static final int DURATION_SECONDS_PER_SET = 45;

    private static final Template FULL_A =
            strength(
                    "FULL_A",
                    "전신 A",
                    base("0122", LOWER_BODY),
                    base("0042", CHEST),
                    base("0025", BACK),
                    base("0012", SHOULDER),
                    accessory("0224", ARM, WEIGHT_REPS),
                    accessory("0291", CORE, REPS));
    private static final Template FULL_B =
            strength(
                    "FULL_B",
                    "전신 B",
                    base("0118", LOWER_BODY),
                    base("0061", CHEST),
                    base("0097", BACK),
                    accessory("0018", SHOULDER, WEIGHT_REPS),
                    accessory("0205", ARM, WEIGHT_REPS),
                    accessory("0021", CORE, REPS));
    private static final Template FULL_C =
            strength(
                    "FULL_C",
                    "전신 C",
                    base("0127", LOWER_BODY),
                    base("0066", CHEST),
                    base("0026", BACK),
                    base("0003", SHOULDER),
                    accessory("0227", ARM, WEIGHT_REPS),
                    accessory("0113", CORE, DURATION));
    private static final Template UPPER_A =
            strength(
                    "UPPER_A",
                    "상체 A",
                    base("0042", CHEST),
                    base("0025", BACK),
                    base("0012", SHOULDER),
                    base("0097", BACK),
                    accessory("0224", ARM, WEIGHT_REPS),
                    accessory("0205", ARM, WEIGHT_REPS));
    private static final Template UPPER_B =
            strength(
                    "UPPER_B",
                    "상체 B",
                    base("0061", CHEST),
                    base("0026", BACK),
                    base("0011", SHOULDER),
                    base("0093", BACK),
                    accessory("0227", ARM, WEIGHT_REPS),
                    accessory("0206", ARM, WEIGHT_REPS));
    private static final Template LOWER_A =
            strength(
                    "LOWER_A",
                    "하체 A",
                    base("0122", LOWER_BODY),
                    base("0118", LOWER_BODY),
                    accessory("0142", LOWER_BODY, WEIGHT_REPS),
                    accessory("0117", LOWER_BODY, WEIGHT_REPS),
                    accessory("0282", LOWER_BODY, WEIGHT_REPS),
                    accessory("0291", CORE, REPS));
    // 시드는 바벨 데드리프트(0099)를 등 운동으로 분류한다
    private static final Template LOWER_B =
            strength(
                    "LOWER_B",
                    "하체 B",
                    base("0127", LOWER_BODY),
                    base("0099", BACK),
                    accessory("0115", LOWER_BODY, WEIGHT_REPS),
                    accessory("0117", LOWER_BODY, WEIGHT_REPS),
                    accessory("0282", LOWER_BODY, WEIGHT_REPS),
                    accessory("0021", CORE, REPS));
    private static final Template PUSH =
            strength(
                    "PUSH",
                    "밀기",
                    base("0042", CHEST),
                    base("0012", SHOULDER),
                    base("0061", CHEST),
                    accessory("0018", SHOULDER, WEIGHT_REPS),
                    accessory("0048", CHEST, WEIGHT_REPS),
                    accessory("0205", ARM, WEIGHT_REPS));
    private static final Template PULL =
            strength(
                    "PULL",
                    "당기기",
                    base("0097", BACK),
                    base("0026", BACK),
                    base("0025", BACK),
                    accessory("0023", SHOULDER, WEIGHT_REPS),
                    accessory("0224", ARM, WEIGHT_REPS),
                    accessory("0227", ARM, WEIGHT_REPS));
    // 코어 종목은 플랜 표에 기본·보조 구분이 없어 보조 휴식(60초)을 쓴다
    private static final Template CARDIO_CORE =
            new Template(
                    "CARDIO_CORE",
                    "유산소·코어",
                    List.of(
                            cardio("9002", null),
                            accessory("0291", CORE, REPS),
                            accessory("0021", CORE, REPS),
                            accessory("0113", CORE, DURATION),
                            cardio("9003", 10)));

    private static final Map<String, Template> TEMPLATES =
            Stream.of(
                            FULL_A,
                            FULL_B,
                            FULL_C,
                            UPPER_A,
                            UPPER_B,
                            LOWER_A,
                            LOWER_B,
                            PUSH,
                            PULL,
                            CARDIO_CORE)
                    .collect(Collectors.toUnmodifiableMap(Template::key, t -> t));

    private RoutineRecommender() {}

    /**
     * 주당 횟수(1-7)와 운동 방식으로 묶음을 고르고(D53) 건강 목표로 세트 목표를 채운다(D52). 같은 루틴은 한 번만 내고 주당 횟수로 반복을 나타낸다.
     *
     * @param goal 건강 목표. null이면 유지 규칙을 쓴다
     */
    public static List<RecommendedRoutine> recommend(
            int timesPerWeek, WorkoutStyle style, RecommendationGoal goal) {
        if (timesPerWeek < 1 || timesPerWeek > 7) {
            throw new IllegalArgumentException("주당 운동 횟수는 1-7회여야 한다: " + timesPerWeek);
        }
        Objects.requireNonNull(style, "style");
        RecommendationGoal rule = goal == null ? RecommendationGoal.MAINTAIN : goal;
        return pack(timesPerWeek, appliedStyle(timesPerWeek, style)).stream()
                .map(e -> e.getKey().toRoutine(e.getValue(), rule))
                .toList();
    }

    /** 분할 1·2회 묶음은 전신과 같으므로 전신으로 적용한다(D53). */
    public static WorkoutStyle appliedStyle(int timesPerWeek, WorkoutStyle style) {
        return style == WorkoutStyle.SPLIT && timesPerWeek <= 2 ? WorkoutStyle.FULL_BODY : style;
    }

    /** 키로 루틴 하나를 만든다. 주당 횟수는 1이다. 모르는 키면 비어 있다. */
    public static Optional<RecommendedRoutine> routine(String key, RecommendationGoal goal) {
        RecommendationGoal rule = goal == null ? RecommendationGoal.MAINTAIN : goal;
        return Optional.ofNullable(key).map(TEMPLATES::get).map(t -> t.toRoutine(1, rule));
    }

    /**
     * 자리(기본·보조)와 운동 종류(유산소 부위 여부 + 기록 방식)의 기본 세트 목표다(D52). 추천 자리에 다른 종류의 운동을 넣을 때 쓴다. 유산소는 1세트에 건강
     * 목표의 유산소 시간이다.
     */
    public static List<RecommendedSet> defaultSets(
            boolean base, boolean cardio, ExerciseRecordType recordType, RecommendationGoal goal) {
        if (cardio) {
            return List.of(new RecommendedSet(null, goal.getCardioMinutes() * 60));
        }
        int setCount = base ? goal.getBaseSets() : goal.getAccessorySets();
        if (recordType == DURATION) {
            return Collections.nCopies(
                    setCount, new RecommendedSet(null, DURATION_SECONDS_PER_SET));
        }
        int reps = base ? RecommendationGoal.BASE_REPS : RecommendationGoal.ACCESSORY_REPS;
        return Collections.nCopies(setCount, new RecommendedSet(reps, null));
    }

    private static List<Map.Entry<Template, Integer>> pack(int timesPerWeek, WorkoutStyle style) {
        if (timesPerWeek == 7) {
            List<Map.Entry<Template, Integer>> six = new ArrayList<>(pack(6, style));
            six.add(Map.entry(CARDIO_CORE, 1));
            return six;
        }
        return switch (style) {
            case FULL_BODY ->
                    switch (timesPerWeek) {
                        case 1 -> List.of(Map.entry(FULL_A, 1));
                        case 2 -> List.of(Map.entry(FULL_A, 1), Map.entry(FULL_B, 1));
                        case 3 ->
                                List.of(
                                        Map.entry(FULL_A, 1),
                                        Map.entry(FULL_B, 1),
                                        Map.entry(FULL_C, 1));
                        case 4 -> List.of(Map.entry(FULL_A, 2), Map.entry(FULL_B, 2));
                        case 5 ->
                                List.of(
                                        Map.entry(FULL_A, 2),
                                        Map.entry(FULL_B, 2),
                                        Map.entry(FULL_C, 1));
                        default ->
                                List.of(
                                        Map.entry(FULL_A, 2),
                                        Map.entry(FULL_B, 2),
                                        Map.entry(FULL_C, 2));
                    };
            case SPLIT ->
                    switch (timesPerWeek) {
                        // 분할 1·2회는 appliedStyle이 전신으로 바꾼다. 3회도 각 부위 주 2회가 되도록 전신을 섞는다(D53)
                        case 3 ->
                                List.of(
                                        Map.entry(UPPER_A, 1),
                                        Map.entry(LOWER_A, 1),
                                        Map.entry(FULL_A, 1));
                        case 4 ->
                                List.of(
                                        Map.entry(UPPER_A, 1),
                                        Map.entry(LOWER_A, 1),
                                        Map.entry(UPPER_B, 1),
                                        Map.entry(LOWER_B, 1));
                        case 5 ->
                                List.of(
                                        Map.entry(UPPER_A, 1),
                                        Map.entry(LOWER_A, 1),
                                        Map.entry(PUSH, 1),
                                        Map.entry(PULL, 1),
                                        Map.entry(LOWER_B, 1));
                        default ->
                                List.of(
                                        Map.entry(PUSH, 2),
                                        Map.entry(PULL, 2),
                                        Map.entry(LOWER_A, 2));
                    };
        };
    }

    /** 근력 루틴은 끝에 러닝머신을 둔다(D52). */
    private static Template strength(String key, String name, Slot... slots) {
        return new Template(
                key,
                name,
                Stream.concat(Stream.of(slots), Stream.of(cardio("9001", null))).toList());
    }

    /** 기본 운동은 무게·횟수 종목이고 휴식 120초, 10회다(D52, D53). */
    private static Slot base(String sourceId, BodyPart bodyPart) {
        return new Slot(sourceId, bodyPart, WEIGHT_REPS, true, 120, null);
    }

    /** 보조 운동은 휴식 60초, 12회이고 기본 운동보다 한 세트 적다(D52, D53). */
    private static Slot accessory(String sourceId, BodyPart bodyPart, ExerciseRecordType type) {
        return new Slot(sourceId, bodyPart, type, false, 60, null);
    }

    /** 유산소는 휴식 없이 한 세트다. minutes가 null이면 건강 목표의 유산소 시간을 쓴다. */
    private static Slot cardio(String sourceId, Integer minutes) {
        return new Slot(sourceId, CARDIO, DURATION, false, 0, minutes);
    }

    private record Template(String key, String name, List<Slot> slots) {
        RecommendedRoutine toRoutine(int timesPerWeek, RecommendationGoal goal) {
            return new RecommendedRoutine(
                    key, name, timesPerWeek, slots.stream().map(s -> s.toExercise(goal)).toList());
        }
    }

    private record Slot(
            String sourceId,
            BodyPart bodyPart,
            ExerciseRecordType recordType,
            boolean base,
            int restSeconds,
            Integer cardioMinutes) {
        RecommendedExercise toExercise(RecommendationGoal goal) {
            List<RecommendedSet> sets =
                    cardioMinutes != null
                            ? List.of(new RecommendedSet(null, cardioMinutes * 60))
                            : defaultSets(base, bodyPart == CARDIO, recordType, goal);
            return new RecommendedExercise(sourceId, bodyPart, recordType, base, restSeconds, sets);
        }
    }

    /** 추천 루틴 하나와 주당 횟수. 키는 루틴마다 고정이다(FULL_A … CARDIO_CORE). */
    public record RecommendedRoutine(
            String key, String name, int timesPerWeek, List<RecommendedExercise> exercises) {}

    /** 루틴 안의 종목. 부위와 기록 방식은 시드와 맞춰 둔 기대값이다. */
    public record RecommendedExercise(
            String sourceId,
            BodyPart bodyPart,
            ExerciseRecordType recordType,
            boolean base,
            int restSeconds,
            List<RecommendedSet> sets) {}

    /** 세트 목표. 횟수나 시간 중 하나만 있고 무게는 넣지 않는다. */
    public record RecommendedSet(Integer reps, Integer durationSeconds) {}
}
