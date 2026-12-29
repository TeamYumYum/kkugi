package com.ssafy.kkugi.streak;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import com.ssafy.kkugi.domain.coaching.application.DailyGoalJudgmentService;
import com.ssafy.kkugi.domain.coaching.application.WeeklyWorkoutGoalService;
import com.ssafy.kkugi.domain.coaching.application.WeeklyWorkoutJudgmentService;
import com.ssafy.kkugi.domain.growth.application.GrowthQueryService;
import com.ssafy.kkugi.domain.growth.application.GrowthSummary;
import com.ssafy.kkugi.domain.meal.application.MealCommandService;
import com.ssafy.kkugi.domain.meal.application.MealItemCommand;
import com.ssafy.kkugi.domain.meal.application.MealMutationService;
import com.ssafy.kkugi.domain.meal.application.MealQueryService;
import com.ssafy.kkugi.domain.meal.application.MealSaveCommand;
import com.ssafy.kkugi.domain.meal.model.Food;
import com.ssafy.kkugi.domain.meal.model.FoodRepository;
import com.ssafy.kkugi.domain.meal.model.MealException;
import com.ssafy.kkugi.domain.meal.model.MealType;
import com.ssafy.kkugi.domain.meal.model.NutritionPer100g;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingService;
import com.ssafy.kkugi.domain.member.application.ProfileCommand;
import com.ssafy.kkugi.domain.member.model.ActivityLevel;
import com.ssafy.kkugi.domain.member.model.Gender;
import com.ssafy.kkugi.domain.member.model.HealthGoal;
import com.ssafy.kkugi.domain.workout.application.WorkoutSessionService;
import com.ssafy.kkugi.domain.workout.model.BodyPart;
import com.ssafy.kkugi.domain.workout.model.Equipment;
import com.ssafy.kkugi.domain.workout.model.Exercise;
import com.ssafy.kkugi.domain.workout.model.ExerciseRecordType;
import com.ssafy.kkugi.domain.workout.model.ExerciseRecordingPolicy;
import com.ssafy.kkugi.domain.workout.model.ExerciseRepository;
import com.ssafy.kkugi.domain.workout.model.ExerciseWeightType;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecordData;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecordSetStatus;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecordValues;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.event.EventPump;
import com.ssafy.kkugi.streak.StreakModel.Streak;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.util.AopTestUtils;
import org.springframework.util.ReflectionUtils;

/**
 * 회원의 행동을 무작위로 길게 이어 보고, 서버의 스트릭이 {@link StreakModel}의 답과 같은지 본다. 식사와 운동의 원본 기록에서 화면의 스트릭까지 실제 코드를
 * 모두 지난다.
 *
 * <p>행동은 시드 번호에서 나오므로 같은 번호는 늘 같은 시나리오다. 서버의 시계도 테스트가 움직인다. 틀린 시나리오를 찾으면 행동을 빼 가며 같은 실패가 남는 가장 짧은
 * 시나리오로 줄여 보여 준다.
 *
 * <p>기본 빌드는 정해진 시나리오만 돌린다. 더 오래 돌리려면 {@code STREAK_SEEDS=1000-3000 ./gradlew test --tests
 * '*StreakModelTest'}로 범위를 준다.
 */
@SpringBootTest(
        properties = {
            "spring.datasource.url=jdbc:h2:mem:streakmodel;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
            "kkugi.event.publication.dispatch-enabled=false",
            "logging.level.root=OFF"
        })
@Import(EventPump.class)
@Sql("/growth/badge-definitions.sql")
class StreakModelTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final int STEPS = 100;
    private static final String SEEDS =
            Optional.ofNullable(System.getenv("STREAK_SEEDS")).orElse("1-20");

    @Autowired private ApplicationContext context;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EventPump pump;
    @Autowired private MemberOnboardingService onboarding;
    @Autowired private MealCommandService meals;
    @Autowired private MealMutationService mealChanges;
    @Autowired private MealQueryService mealQueries;
    @Autowired private WorkoutSessionService workouts;
    @Autowired private WeeklyWorkoutGoalService weeklyGoals;
    @Autowired private DailyGoalJudgmentService dailyJudgments;
    @Autowired private WeeklyWorkoutJudgmentService weeklyJudgments;
    @Autowired private GrowthQueryService growth;
    @Autowired private FoodRepository foods;
    @Autowired private ExerciseRepository exercises;

    private final MovingClock clock = new MovingClock();
    private final Map<Kind, Integer> done = new EnumMap<>(Kind.class);
    private int checks;
    private int longestSeen;

    private enum Kind {
        먹기(40),
        식사_고치기(6),
        식사_다시_보내기(5),
        옛_식사_내용_보내기(3),
        식사_지우기(3),
        운동_저장(14),
        늦게_올린_운동(5),
        운동_다시_보내기(4),
        주간_목표_정하기(3),
        시간_보내기(8),
        자정_직전까지(4),
        다음_날로(24),
        서버_며칠_꺼짐(2),
        판정_다시_돌리기(3),
        이벤트_일부_전달(8);

        private final int weight;

        Kind(int weight) {
            this.weight = weight;
        }
    }

    /** 행동 하나. 숫자는 대상과 양을 고르는 데 쓴다. 앞 행동을 빼도 뜻이 통하게 남아 있는 것 가운데서 고른다. */
    private record Step(Kind kind, int member, int a, int b) {}

    @Test
    void 화면의_스트릭은_원본_기록에서_따로_센_값과_같다() {
        useMovingClock();
        String[] range = SEEDS.split("-");
        long started = System.nanoTime();
        List<Long> seeds =
                LongStream.rangeClosed(Long.parseLong(range[0]), Long.parseLong(range[1]))
                        .boxed()
                        .toList();
        for (long seed : seeds) {
            List<Step> steps = scenario(seed);
            String failure = run(steps, null);
            if (failure != null) {
                List<Step> shortest = shrink(steps);
                List<String> story = new ArrayList<>();
                String last = run(shortest, story);
                fail(
                        "시드 %d: %s%n가장 짧은 시나리오(%d개 중 %d개):%n%s%n=> %s"
                                .formatted(
                                        seed,
                                        failure,
                                        steps.size(),
                                        shortest.size(),
                                        String.join("\n", story),
                                        last));
            }
        }
        System.out.printf(
                "스트릭 비교: 시나리오 %d개, 비교 %d번, 가장 긴 스트릭 %d, %.1f초, 행동 %s%n",
                seeds.size(), checks, longestSeen, (System.nanoTime() - started) / 1e9, done);
        // 스트릭이 자라지 않는 시나리오만 돌면 비교가 뜻이 없다
        assertThat(longestSeen).isGreaterThanOrEqualTo(3);
    }

    private static List<Step> scenario(long seed) {
        Random random = new Random(seed);
        int total = IntStream.of(weights()).sum();
        List<Step> steps = new ArrayList<>();
        for (int i = 0; i < STEPS; i++) {
            int pick = random.nextInt(total);
            Kind kind = Kind.values()[0];
            for (Kind candidate : Kind.values()) {
                kind = candidate;
                pick -= candidate.weight;
                if (pick < 0) {
                    break;
                }
            }
            steps.add(
                    new Step(
                            kind,
                            random.nextInt(4) == 0 ? 1 : 0,
                            random.nextInt(1 << 20),
                            random.nextInt(1 << 20)));
        }
        return steps;
    }

    private static int[] weights() {
        int[] weights = new int[Kind.values().length];
        for (Kind kind : Kind.values()) {
            weights[kind.ordinal()] = kind.weight;
        }
        return weights;
    }

    /** 행동을 묶음으로 빼 보고, 그래도 틀리면 뺀 채로 둔다. 하나도 더 뺄 수 없을 때까지 묶음을 줄인다. */
    private List<Step> shrink(List<Step> failing) {
        List<Step> steps = failing;
        for (int size = steps.size() / 2; size >= 1; ) {
            boolean removed = false;
            for (int from = 0; from < steps.size(); ) {
                List<Step> fewer = new ArrayList<>(steps);
                fewer.subList(from, Math.min(from + size, steps.size())).clear();
                if (run(fewer, null) != null) {
                    steps = fewer;
                    removed = true;
                } else {
                    from += size;
                }
            }
            if (!removed || size > 1) {
                size /= 2;
            }
        }
        return steps;
    }

    /** 시나리오를 처음부터 돌린다. 서버와 모델의 답이 다르면 무엇이 다른지, 같으면 {@code null}을 돌려준다. */
    private String run(List<Step> steps, List<String> story) {
        Run run = new Run(story);
        try {
            for (Step step : steps) {
                run.act(step);
                String wrong = run.compare(step.b % 3 == 0);
                if (wrong != null) {
                    return wrong;
                }
            }
            // 끝까지 온 시나리오는 며칠을 더 보내 뒤늦게 드러나는 차이도 본다
            run.moveTo(run.now().toLocalDate().plusDays(8).atTime(12, 0), true);
            return run.compare(true);
        } catch (RuntimeException e) {
            return "예상하지 못한 오류 " + e;
        }
    }

    private static final class Sent {
        private final String id;
        private final long member;
        private int revision;
        private LocalDateTime eatenAt;
        private int kcal;

        private Sent(String id, long member) {
            this.id = id;
            this.member = member;
        }
    }

    private record SentWorkout(UUID id, long member, WorkoutRecordData data, int sets, int done) {}

    private final class Run {
        private final List<String> story;
        private final long[] members = new long[2];
        private final StreakModel[] models = new StreakModel[2];
        private final int[] targets = new int[2];
        private final List<List<Sent>> meals = List.of(new ArrayList<>(), new ArrayList<>());
        private final List<List<SentWorkout>> workouts =
                List.of(new ArrayList<>(), new ArrayList<>());
        private final long food;
        private final long exercise;
        private int ids;

        private Run(List<String> story) {
            this.story = story;
            clear();
            clock.set(LocalDateTime.of(2027, 1, 6, 9, 0));
            food =
                    foods.save(
                                    new Food(
                                            "streak",
                                            "1g에 1kcal",
                                            new NutritionPer100g(
                                                    new BigDecimal("100"),
                                                    BigDecimal.ZERO,
                                                    BigDecimal.ZERO,
                                                    BigDecimal.ZERO),
                                            100,
                                            true))
                            .getId();
            exercise =
                    exercises
                            .saveAndFlush(
                                    new Exercise(
                                            "streak",
                                            "벤치프레스",
                                            "Bench",
                                            BodyPart.CHEST,
                                            Equipment.BARBELL,
                                            false,
                                            new ExerciseRecordingPolicy(
                                                    ExerciseRecordType.WEIGHT_REPS,
                                                    ExerciseWeightType.EXTERNAL)))
                            .getId();
            for (int i = 0; i < 2; i++) {
                members[i] = i + 1L;
                jdbc.update(
                        "insert into member (id, status, role, created_at, updated_at) values (?, 'ACTIVE',"
                                + " 'USER', now(), now())",
                        members[i]);
                onboarding.completeOnboarding(
                        members[i],
                        new ProfileCommand(
                                "회원" + i,
                                HealthGoal.MAINTAIN,
                                Gender.FEMALE,
                                LocalDate.of(1996, 3, 1),
                                new BigDecimal("160"),
                                // 목표가 1,998과 2,170이 된다. 2,170은 90%와 110%가 정수라 경계값을 정확히 먹을 수 있다
                                new BigDecimal(i == 0 ? "60" : "71.1"),
                                ActivityLevel.MODERATE));
            }
            // 계획은 온보딩 직후 생긴다. 나머지 이벤트는 시나리오가 늦출 수 있다
            deliver(pending("handler_id = 'coaching.create-plan-on-member-onboarded'"), 1);
            for (int i = 0; i < 2; i++) {
                targets[i] =
                        jdbc.queryForObject(
                                        "select target_kcal from program where member_id = ?",
                                        BigDecimal.class,
                                        members[i])
                                .intValueExact();
                models[i] = new StreakModel(targets[i], now().toLocalDate());
            }
        }

        private LocalDateTime now() {
            return clock.now();
        }

        private void act(Step step) {
            done.merge(step.kind, 1, Integer::sum);
            int who = step.member;
            List<Sent> sent = meals.get(who);
            List<SentWorkout> trained = workouts.get(who);
            switch (step.kind) {
                case 먹기 -> {
                    Sent meal = new Sent(uuid().toString(), members[who]);
                    sent.add(meal);
                    revise(who, meal, step);
                }
                case 식사_고치기 -> pick(sent, step.a).ifPresent(meal -> revise(who, meal, step));
                case 식사_다시_보내기 ->
                        pick(sent, step.a)
                                .ifPresent(meal -> send(who, meal, meal.revision, meal.kcal));
                case 옛_식사_내용_보내기 ->
                        pick(sent, step.a)
                                .ifPresent(
                                        meal -> send(who, meal, meal.revision - 1, meal.kcal + 7));
                case 식사_지우기 -> pick(sent, step.a).ifPresent(meal -> delete(who, meal));
                case 운동_저장 -> train(who, step, Duration.ofMinutes(step.a % 90));
                case 늦게_올린_운동 -> train(who, step, Duration.ofHours(12 + step.a % 230));
                case 운동_다시_보내기 ->
                        pick(trained, step.a)
                                .ifPresent(
                                        workout -> {
                                            tell(who, "같은 운동을 다시 보낸다");
                                            store(who, workout);
                                        });
                case 주간_목표_정하기 -> {
                    int count = 1 + step.a % 7;
                    tell(who, "주간 운동 목표를 " + count + "회로 정한다");
                    weeklyGoals.set(members[who], count);
                    models[who].setWeeklyGoal(count, now());
                }
                case 시간_보내기 -> moveTo(now().plusMinutes(1 + step.a % 600), true);
                case 자정_직전까지 -> moveTo(now().toLocalDate().atTime(23, 59, 59), true);
                case 다음_날로 -> {
                    int[] seconds = {0, 30, 60, 9 * 3600, 20 * 3600};
                    moveTo(
                            now().toLocalDate()
                                    .plusDays(1)
                                    .atStartOfDay()
                                    .plusSeconds(seconds[step.a % seconds.length]),
                            true);
                }
                case 서버_며칠_꺼짐 -> {
                    int days = 1 + step.a % 6;
                    tell(null, "서버가 " + days + "일 꺼졌다가 켜진다");
                    moveTo(now().plusDays(days), false);
                    judge();
                }
                case 판정_다시_돌리기 -> {
                    tell(null, "판정 작업을 한 번 더 돌린다");
                    judge();
                }
                case 이벤트_일부_전달 -> {
                    List<Long> ids = pending("true");
                    Collections.shuffle(ids, new Random(step.a));
                    List<Long> some = ids.subList(0, ids.isEmpty() ? 0 : step.b % ids.size() + 1);
                    tell(
                            null,
                            "밀린 이벤트 " + ids.size() + "개 중 " + some.size() + "개를 순서를 섞어 두 번씩 전달한다");
                    some.forEach(id -> deliver(List.of(id), 2));
                }
            }
        }

        private void revise(int who, Sent meal, Step step) {
            int target = targets[who];
            int eaten = models[who].intake(now().toLocalDate());
            int left = Math.max(1, target - eaten);
            int[] choices = {
                left,
                left,
                left,
                left,
                left,
                left,
                left,
                left,
                // 90%와 110%의 바로 안과 바로 밖
                Math.ceilDiv(target * 9, 10) - eaten,
                Math.ceilDiv(target * 9, 10) - eaten - 1,
                target * 11 / 10 - eaten,
                target * 11 / 10 - eaten + 1,
                300,
                left / 2
            };
            meal.revision++;
            meal.kcal = Math.clamp(choices[step.b % choices.length], 1, 5000);
            LocalDateTime midnight = now().toLocalDate().atStartOfDay();
            long today = Duration.between(midnight, now()).toMinutes();
            meal.eatenAt = now().minusMinutes(step.b % (Math.min(today, 180) + 1));
            send(who, meal, meal.revision, meal.kcal);
        }

        private void send(int who, Sent meal, int revision, int kcal) {
            tell(
                    who,
                    "식사 %s의 %d번째 내용을 보낸다(%s에 %dkcal, 목표 %d)"
                            .formatted(
                                    meal.id.substring(30),
                                    revision,
                                    meal.eatenAt,
                                    kcal,
                                    targets[who]));
            refusable(
                    () ->
                            StreakModelTest.this.meals.save(
                                    new MealSaveCommand(
                                            meal.member,
                                            meal.id,
                                            revision,
                                            meal.eatenAt.atZone(SEOUL).toOffsetDateTime(),
                                            MealType.LUNCH,
                                            List.of(new MealItemCommand(food, kcal, null)))));
            if (revision > 0) {
                models[who].saveMeal(meal.id, revision, meal.eatenAt, kcal, now());
            }
        }

        private void delete(int who, Sent meal) {
            tell(who, "식사 " + meal.id.substring(30) + "을 지운다");
            jdbc.query(
                    "select id, version from meal where client_uuid = ?",
                    row -> {
                        long id = row.getLong(1);
                        long version = row.getLong(2);
                        refusable(() -> mealChanges.delete(meal.member, id, version));
                    },
                    meal.id);
            models[who].deleteMeal(meal.id, now());
        }

        private void train(int who, Step step, Duration ago) {
            int sets = 1 + step.b % 6;
            int completed = 1 + step.b / 6 % sets;
            LocalDateTime ended = now().minus(ago).truncatedTo(ChronoUnit.SECONDS);
            SentWorkout workout =
                    new SentWorkout(
                            uuid(), members[who], record(ended, sets, completed), sets, completed);
            workouts.get(who).add(workout);
            tell(who, "%s에 끝낸 운동을 올린다(%d세트 중 %d세트 완료)".formatted(ended, sets, completed));
            store(who, workout);
        }

        private void store(int who, SentWorkout workout) {
            StreakModelTest.this.workouts.store(workout.member, workout.id, workout.data);
            models[who].saveWorkout(
                    workout.id.toString(),
                    workout.data.endedAt(),
                    workout.sets,
                    workout.done,
                    now());
        }

        private WorkoutRecordData record(LocalDateTime ended, int sets, int completed) {
            var values = new WorkoutRecordValues(new BigDecimal("40"), 10, null);
            LocalDateTime started = ended.minusMinutes(40);
            List<WorkoutRecordData.SetData> data =
                    IntStream.rangeClosed(1, sets)
                            .mapToObj(
                                    no ->
                                            no <= completed
                                                    ? new WorkoutRecordData.SetData(
                                                            no,
                                                            null,
                                                            values,
                                                            values,
                                                            WorkoutRecordSetStatus.COMPLETED,
                                                            started.plusMinutes(no))
                                                    : new WorkoutRecordData.SetData(
                                                            no,
                                                            null,
                                                            values,
                                                            null,
                                                            WorkoutRecordSetStatus.PENDING,
                                                            null))
                            .toList();
            return new WorkoutRecordData(
                    null,
                    null,
                    null,
                    null,
                    started,
                    ended,
                    List.of(),
                    List.of(
                            new WorkoutRecordData.ExerciseData(
                                    1,
                                    null,
                                    exercise,
                                    "벤치프레스",
                                    ExerciseRecordType.WEIGHT_REPS,
                                    ExerciseWeightType.EXTERNAL,
                                    90,
                                    false,
                                    data)));
        }

        /** 시계를 옮긴다. 서버가 켜져 있으면 지나친 자정마다 정해진 시각에 판정 작업을 돌린다. */
        private void moveTo(LocalDateTime to, boolean serverUp) {
            for (LocalDate day = now().toLocalDate().plusDays(1);
                    serverUp && !day.isAfter(to.toLocalDate());
                    day = day.plusDays(1)) {
                clock.set(day.atStartOfDay());
                dailyJudgments.judgeUnjudgedDays();
                clock.set(day.atTime(0, 1));
                weeklyJudgments.closeUnjudgedWeeks();
            }
            clock.set(to);
            tell(null, "시각은 " + to + "(" + to.getDayOfWeek() + ")");
        }

        private void judge() {
            dailyJudgments.judgeUnjudgedDays();
            weeklyJudgments.closeUnjudgedWeeks();
        }

        /**
         * 원본의 합, 인정한 운동 수, 화면의 스트릭을 차례로 비교한다. 스트릭은 밀린 이벤트를 모두 전달한 뒤에 본다.
         *
         * @param settle 밀린 이벤트를 지금 전달한다. 거짓이면 이벤트가 계속 밀린 채로 다음 행동을 한다
         */
        private String compare(boolean settle) {
            LocalDate today = now().toLocalDate();
            LocalDate week = StreakModel.monday(today);
            boolean closed = !now().toLocalTime().isBefore(LocalTime.of(0, 1));
            for (int i = 0; i < 2; i++) {
                String who = "회원 " + (i == 0 ? "가" : "나");
                for (LocalDate day : List.of(today, today.minusDays(1))) {
                    int served = mealQueries.dailyIntakeKcal(members[i], day);
                    if (served != models[i].intake(day)) {
                        return "%s의 %s 섭취: 서버 %d, 모델 %d"
                                .formatted(who, day, served, models[i].intake(day));
                    }
                }
                for (LocalDate on : List.of(week, week.minusWeeks(1))) {
                    int served = weeklyJudgments.countedWorkouts(members[i], on);
                    if (served != models[i].countedWorkouts(on)) {
                        return "%s의 %s 주 인정 운동: 서버 %d, 모델 %d"
                                .formatted(who, on, served, models[i].countedWorkouts(on));
                    }
                }
            }
            // 이벤트가 밀려 있거나 00:01 마감 전이면 스트릭은 아직 옛값일 수 있다
            if (!closed || !settle && !pending("true").isEmpty()) {
                return null;
            }
            for (List<Long> late = pending("true"); !late.isEmpty(); late = pending("true")) {
                Collections.shuffle(late, new Random(ids));
                late.forEach(id -> deliver(List.of(id), 1));
            }
            for (int i = 0; i < 2; i++) {
                GrowthSummary served = growth.summary(members[i]);
                Streak diet = new Streak(served.diet().getCurrent(), served.diet().getLongest());
                Streak workout =
                        new Streak(served.workout().getCurrent(), served.workout().getLongest());
                checks++;
                longestSeen = Math.max(longestSeen, diet.longest());
                String who = "회원 " + (i == 0 ? "가" : "나");
                if (!diet.equals(models[i].diet(today))) {
                    return "%s의 식단 스트릭: 서버 %s, 모델 %s".formatted(who, diet, models[i].diet(today));
                }
                if (!workout.equals(models[i].workout(today))) {
                    return "%s의 운동 스트릭: 서버 %s, 모델 %s"
                            .formatted(who, workout, models[i].workout(today));
                }
            }
            return null;
        }

        private UUID uuid() {
            return new UUID(0, ++ids);
        }

        private void tell(Integer who, String line) {
            if (story != null) {
                story.add("  " + (who == null ? "" : who == 0 ? "[가] " : "[나] ") + line);
            }
        }
    }

    private static <T> Optional<T> pick(List<T> from, int index) {
        // 최근 것을 더 자주 고른다. 오래된 것은 대부분 지난 날짜라 거절된다
        return from.isEmpty()
                ? Optional.empty()
                : Optional.of(from.get(from.size() - 1 - index % Math.min(from.size(), 6)));
    }

    /** 규칙에 어긋난 요청을 서버가 거절하는 것은 정상이다. 거절했는지는 따로 보지 않고 남은 상태를 비교한다. */
    private static void refusable(Runnable request) {
        try {
            request.run();
        } catch (BusinessException | MealException e) {
            // 상태가 그대로인지는 compare가 본다
        }
    }

    private List<Long> pending(String condition) {
        return new ArrayList<>(
                jdbc.queryForList(
                        "select id from event_publication where processed_at is null and "
                                + condition
                                + " order by id",
                        Long.class));
    }

    private void deliver(List<Long> ids, int times) {
        String name = Thread.currentThread().getName();
        Thread.currentThread().setName("event-pump");
        try {
            pump.deliver(ids, times);
        } finally {
            Thread.currentThread().setName(name);
        }
    }

    private void clear() {
        jdbc.execute("set referential_integrity false");
        jdbc.queryForList(
                        "select table_name from information_schema.tables where table_schema = 'public'"
                                + " and table_type = 'BASE TABLE' and table_name <> 'badge'",
                        String.class)
                .forEach(table -> jdbc.execute("truncate table " + table + " restart identity"));
        jdbc.execute("set referential_integrity true");
    }

    /** 서비스는 저마다 시계를 들고 있다. 모두 테스트가 움직이는 시계로 바꾼다. */
    private void useMovingClock() {
        int replaced = 0;
        for (String name : context.getBeanDefinitionNames()) {
            Object bean = context.getBean(name);
            if (!bean.getClass().getName().startsWith("com.ssafy.kkugi")) {
                continue;
            }
            Object target = AopTestUtils.getUltimateTargetObject(bean);
            for (Class<?> type = target.getClass();
                    type != Object.class;
                    type = type.getSuperclass()) {
                for (Field field : type.getDeclaredFields()) {
                    if (field.getType() == Clock.class) {
                        ReflectionUtils.makeAccessible(field);
                        ReflectionUtils.setField(field, target, clock);
                        replaced++;
                    }
                }
            }
        }
        assertThat(replaced).as("바꾼 시계").isGreaterThanOrEqualTo(8);
    }

    private static final class MovingClock extends Clock {
        private volatile Instant now = Instant.EPOCH;

        private void set(LocalDateTime to) {
            now = to.atZone(SEOUL).toInstant();
        }

        private LocalDateTime now() {
            return LocalDateTime.ofInstant(now, SEOUL);
        }

        @Override
        public ZoneId getZone() {
            return SEOUL;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
