package com.ssafy.kkugi.domain.workout;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;

import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.domain.member.application.MemberProfileQueryService;
import com.ssafy.kkugi.domain.member.application.MemberProfileSnapshot;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Recommendation;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.RecommendedExercise;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.RecommendedRoutine;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendation;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendation.StoredExercise;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendation.StoredRoutine;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationRepository;
import com.ssafy.kkugi.domain.workout.model.BodyPart;
import com.ssafy.kkugi.domain.workout.model.Equipment;
import com.ssafy.kkugi.domain.workout.model.Exercise;
import com.ssafy.kkugi.domain.workout.model.ExerciseRecordType;
import com.ssafy.kkugi.domain.workout.model.ExerciseRecordingPolicy;
import com.ssafy.kkugi.domain.workout.model.ExerciseRepository;
import com.ssafy.kkugi.domain.workout.model.ExerciseWeightType;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecordData;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * AI 루틴 추천 테스트의 공통 준비(S15P31E101-573). 실제 서비스 트랜잭션과 H2를 쓰고 AI 포트만 대역이다. 기본 AI 결과는 두 루틴이다. AI_1은
 * 가슴(무게·횟수 3x10, 휴식 90) · 코어(횟수 2x15, 휴식 60) · 유산소(시간 1x600초, 휴식 0), AI_2는 하체(무게·횟수 4x8, 휴식 120)다.
 *
 * <p>추천 받기는 작업 경로를 거친다(S15P31E101-807). 테스트 설정은 운영 워커를 끄고, {@link
 * InlineAiRoutineRecommendationWorker}가 등록 신호를 받아 같은 스레드에서 작업을 실행한다. 작업이 실행되지 않아야 하는 테스트는 {@code
 * inlineWorker.pause()}로 멈춘다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(InlineAiRoutineRecommendationWorker.class)
public abstract class AiRoutineRecommendationFixtures {
    protected static final long A = 573_001L;
    protected static final long B = 573_002L;
    private static final AtomicInteger SOURCE = new AtomicInteger();

    @Autowired protected ExerciseRepository catalog;
    @Autowired protected AiRoutineRecommendationRepository recommendations;
    @Autowired protected JdbcTemplate jdbc;
    @Autowired protected InlineAiRoutineRecommendationWorker inlineWorker;
    @MockitoBean protected MemberOnboardingStatus onboarding;
    @MockitoBean protected MemberProfileQueryService profiles;
    @MockitoBean protected AiRoutineRecommender recommender;

    protected long chest;
    protected long core;
    protected long cardio;
    protected long legs;
    protected long back;
    private final List<String> sources = new ArrayList<>();

    @BeforeEach
    void seedAiRoutine() {
        inlineWorker.resume();
        given(onboarding.isOnboarded(anyLong())).willReturn(true);
        given(profiles.findProfile(anyLong()))
                .willReturn(
                        Optional.of(
                                new MemberProfileSnapshot(
                                        "FEMALE",
                                        null,
                                        null,
                                        new BigDecimal("60.0"),
                                        "MAINTAIN",
                                        "MODERATE")));
        chest = exercise("벤치", BodyPart.CHEST, ExerciseRecordType.WEIGHT_REPS);
        core = exercise("크런치", BodyPart.CORE, ExerciseRecordType.REPS);
        cardio = exercise("러닝머신", BodyPart.CARDIO, ExerciseRecordType.DURATION);
        legs = exercise("스쿼트", BodyPart.LOWER_BODY, ExerciseRecordType.WEIGHT_REPS);
        back = exercise("로우", BodyPart.BACK, ExerciseRecordType.WEIGHT_REPS);
        given(recommender.recommend(any())).willReturn(Optional.of(recommendation()));
    }

    @AfterEach
    void clearAiRoutine() {
        for (long member : new long[] {A, B}) {
            jdbc.update(
                    "delete from routine_set_target where routine_exercise_id in (select id from routine_exercise where routine_id in (select id from routine where member_id = ?))",
                    member);
            jdbc.update(
                    "delete from routine_exercise where routine_id in (select id from routine where member_id = ?)",
                    member);
            jdbc.update("delete from routine where member_id = ?", member);
            // 작업 행이 추천을 참조하므로 먼저 지운다
            jdbc.update("delete from ai_routine_recommendation_job where member_id = ?", member);
            jdbc.update("delete from ai_routine_recommendation where member_id = ?", member);
            jdbc.update("delete from ai_routine_pass_entry where member_id = ?", member);
            jdbc.update("delete from ai_routine_pass where member_id = ?", member);
        }
        for (String source : sources) {
            jdbc.update("delete from exercise where source_id = ?", source);
        }
    }

    protected Recommendation recommendation() {
        return new Recommendation(
                List.of(
                        new RecommendedRoutine(
                                "상체와 유산소",
                                2,
                                List.of(
                                        new RecommendedExercise(chest, 3, 10, null, 90),
                                        new RecommendedExercise(core, 2, 15, null, 60),
                                        new RecommendedExercise(cardio, 1, null, 600, 0))),
                        new RecommendedRoutine(
                                "하체", 1, List.of(new RecommendedExercise(legs, 4, 8, null, 120)))),
                "가슴과 하체를 나눠 했다.",
                false,
                "test-model");
    }

    protected static LocalDate thisWeek() {
        return LocalDate.now(WorkoutRecordData.SEOUL)
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    /** 그 주에 순번 1부터 {@code count}개의 추천 행을 넣는다. */
    protected void seedRows(long member, LocalDate week, int count) {
        for (int ordinal = 1; ordinal <= count; ordinal++) {
            recommendations.saveAndFlush(
                    AiRoutineRecommendation.create(
                            member,
                            week,
                            ordinal,
                            List.of(
                                    new StoredRoutine(
                                            "하체",
                                            1,
                                            List.of(
                                                    new StoredExercise(
                                                            legs,
                                                            BodyPart.LOWER_BODY,
                                                            ExerciseRecordType.WEIGHT_REPS,
                                                            3,
                                                            10,
                                                            null,
                                                            90)))),
                            false,
                            week.atStartOfDay().plusHours(ordinal)));
        }
    }

    protected long rows(long member) {
        Long count =
                jdbc.queryForObject(
                        "select count(*) from ai_routine_recommendation where member_id = ?",
                        Long.class,
                        member);
        return count == null ? 0 : count;
    }

    protected long jobRows(long member) {
        Long count =
                jdbc.queryForObject(
                        "select count(*) from ai_routine_recommendation_job where member_id = ?",
                        Long.class,
                        member);
        return count == null ? 0 : count;
    }

    /** 작업 행 하나의 칸. 설문은 문자열로 읽는다. */
    protected Map<String, Object> jobRow(long jobId) {
        return jdbc.queryForMap(
                "select status, attempts, cast(survey as varchar) as survey, weight_kg, lease_token,"
                        + " recommendation_id, failure_code, cast(comment as varchar) as comment, finished_at"
                        + " from ai_routine_recommendation_job where id = ?",
                jobId);
    }

    protected long routineCount(long member) {
        Long count =
                jdbc.queryForObject(
                        "select count(*) from routine where member_id = ?", Long.class, member);
        return count == null ? 0 : count;
    }

    protected void deactivate(long exerciseId) {
        jdbc.update("update exercise set is_active = false where id = ?", exerciseId);
    }

    protected long exercise(String name, BodyPart part, ExerciseRecordType type) {
        String source = "a573-" + SOURCE.incrementAndGet();
        sources.add(source);
        return catalog.saveAndFlush(
                        new Exercise(
                                source,
                                name,
                                "name" + source,
                                part,
                                Equipment.MACHINE,
                                true,
                                new ExerciseRecordingPolicy(
                                        type,
                                        type == ExerciseRecordType.WEIGHT_REPS
                                                ? ExerciseWeightType.EXTERNAL
                                                : ExerciseWeightType.NONE)))
                .getId();
    }
}
