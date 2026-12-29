package com.ssafy.kkugi.domain.workout.application;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

import com.ssafy.kkugi.domain.workout.WorkoutWithdrawalFixtures;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendation;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJob;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJobRepository;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationRepository;
import com.ssafy.kkugi.domain.workout.model.BodyPart;
import com.ssafy.kkugi.domain.workout.model.ExerciseRecordType;
import com.ssafy.kkugi.domain.workout.model.RoutineRepository;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecordSummary;
import com.ssafy.kkugi.domain.workout.model.WorkoutSchedule;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/** 플랜 S15P31E101-284 인수 테스트 T1~T8과 S15P31E101-573 T18. 실제 H2에 쓰고 지운다. */
class WorkoutMemberDataEraserTest extends WorkoutWithdrawalFixtures {

    @Autowired AiRoutinePassService passes;
    @MockitoSpyBean RoutineRepository routineRepository;
    @MockitoSpyBean AiRoutineRecommendationRepository aiRecommendations;
    @MockitoSpyBean AiRoutineRecommendationJobRepository aiRecommendationJobs;

    @Test
    void 탈퇴_회원의_운동_데이터가_여덟_테이블에서_모두_지워진다() {
        assertSeeded(MEMBER_A);
        var ownedBefore = owned(MEMBER_A);
        var totalsBefore = totals();

        eraser.erase(MEMBER_A);

        assertErased(MEMBER_A, ownedBefore, totalsBefore);
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from workout_session where member_id = ? and deleted_at is not null",
                                Long.class,
                                MEMBER_A))
                .isZero();
    }

    @Test
    void 다른_회원의_운동_데이터는_그대로다() {
        assertSeeded(MEMBER_B);
        var countsBefore = owned(MEMBER_B);
        var routinesBefore = routineIds(MEMBER_B);
        var schedulesBefore = scheduleIds(MEMBER_B);
        var recordsBefore = recordIds(MEMBER_B);
        var detailBefore = recordQueries.get(MEMBER_B, recordsBefore.getFirst()).content();

        eraser.erase(MEMBER_A);

        assertThat(owned(MEMBER_B)).isEqualTo(countsBefore);
        assertThat(routineIds(MEMBER_B)).isEqualTo(routinesBefore);
        assertThat(scheduleIds(MEMBER_B)).isEqualTo(schedulesBefore);
        assertThat(recordIds(MEMBER_B)).isEqualTo(recordsBefore);
        assertThat(recordQueries.get(MEMBER_B, recordsBefore.getFirst()).content())
                .isEqualTo(detailBefore);
    }

    @Test
    void 탈퇴_회원의_이용권과_이력도_지운다() {
        passes.grant(MEMBER_A, 38_901L, 5);
        passes.grant(MEMBER_B, 38_902L, 5);

        eraser.erase(MEMBER_A);

        assertThat(passes.balance(MEMBER_A)).isZero();
        assertThat(passes.balance(MEMBER_B)).isEqualTo(5);
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from ai_routine_pass_entry where member_id = ?",
                                Long.class,
                                MEMBER_A))
                .isZero();
        eraser.erase(MEMBER_B);
    }

    @Test
    void 탈퇴_회원의_저장_잠금_행도_지운다() {
        assertThat(lockCount(MEMBER_A)).isEqualTo(1);

        eraser.erase(MEMBER_A);

        assertThat(lockCount(MEMBER_A)).isZero();
        assertThat(lockCount(MEMBER_B)).isEqualTo(1);
    }

    private long lockCount(long member) {
        return jdbc.queryForObject(
                "select count(*) from workout_member_lock where member_id = ?", Long.class, member);
    }

    @Test
    void 탈퇴_회원의_AI_추천_결과도_지운다() {
        LocalDate week = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        for (long member : new long[] {MEMBER_A, MEMBER_B}) {
            aiRecommendations.saveAndFlush(
                    AiRoutineRecommendation.create(
                            member,
                            week,
                            1,
                            List.of(
                                    new AiRoutineRecommendation.StoredRoutine(
                                            "가슴",
                                            1,
                                            List.of(
                                                    new AiRoutineRecommendation.StoredExercise(
                                                            exerciseId,
                                                            BodyPart.CHEST,
                                                            ExerciseRecordType.WEIGHT_REPS,
                                                            3,
                                                            10,
                                                            null,
                                                            90)))),
                            false,
                            week.atStartOfDay()));
        }

        eraser.erase(MEMBER_A);

        assertThat(aiRecommendationCount(MEMBER_A)).isZero();
        assertThat(aiRecommendationCount(MEMBER_B)).isEqualTo(1);
    }

    @Test
    void 탈퇴_회원의_AI_추천_작업을_추천보다_먼저_지운다() {
        // S15P31E101-807. 작업 행이 추천 행을 참조한다(MySQL 외래 키). 끝난 작업과 진행 중 작업을 함께 둔다
        LocalDate week = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        for (long member : new long[] {MEMBER_A, MEMBER_B}) {
            long recommendationId =
                    aiRecommendations
                            .saveAndFlush(
                                    AiRoutineRecommendation.create(
                                            member,
                                            week,
                                            1,
                                            List.of(
                                                    new AiRoutineRecommendation.StoredRoutine(
                                                            "가슴",
                                                            1,
                                                            List.of(
                                                                    new AiRoutineRecommendation
                                                                            .StoredExercise(
                                                                            exerciseId,
                                                                            BodyPart.CHEST,
                                                                            ExerciseRecordType
                                                                                    .WEIGHT_REPS,
                                                                            3,
                                                                            10,
                                                                            null,
                                                                            90)))),
                                            false,
                                            week.atStartOfDay()))
                            .getId();
            long finished = job(member);
            jdbc.update(
                    "update ai_routine_recommendation_job set status = 'SUCCEEDED', recommendation_id = ?,"
                            + " survey = NULL, finished_at = ? where id = ?",
                    recommendationId,
                    LocalDateTime.now(),
                    finished);
            job(member);
        }
        clearInvocations(aiRecommendationJobs, aiRecommendations);

        eraser.erase(MEMBER_A);

        InOrder order = inOrder(aiRecommendationJobs, aiRecommendations);
        order.verify(aiRecommendationJobs).deleteAllOwnedBy(MEMBER_A);
        order.verify(aiRecommendations).deleteAllOwnedBy(MEMBER_A);
        assertThat(aiRecommendationCount(MEMBER_A)).isZero();
        assertThat(aiJobCount(MEMBER_A)).isZero();
        assertThat(aiRecommendationCount(MEMBER_B)).isEqualTo(1);
        assertThat(aiJobCount(MEMBER_B)).isEqualTo(2);
    }

    private long job(long member) {
        return aiRecommendationJobs
                .saveAndFlush(
                        AiRoutineRecommendationJob.register(
                                member,
                                UUID.randomUUID(),
                                Map.of("timesPerWeek", 3, "freeText", "허리 수술"),
                                null,
                                LocalDateTime.now()))
                .getId();
    }

    private long aiJobCount(long member) {
        return jdbc.queryForObject(
                "select count(*) from ai_routine_recommendation_job where member_id = ?",
                Long.class,
                member);
    }

    private long aiRecommendationCount(long member) {
        return jdbc.queryForObject(
                "select count(*) from ai_routine_recommendation where member_id = ?",
                Long.class,
                member);
    }

    @Test
    void 운동_카탈로그는_지우지_않는다() {
        var before = exerciseCount();

        eraser.erase(MEMBER_A);

        assertThat(exerciseCount()).isEqualTo(before);
        assertThat(exercises.findById(exerciseId)).isPresent();
    }

    @Test
    void 같은_회원을_두번_지워도_실패하지_않는다() {
        var ownedBefore = owned(MEMBER_A);
        var totalsBefore = totals();
        var otherBefore = owned(MEMBER_B);

        eraser.erase(MEMBER_A);
        assertThatCode(() -> eraser.erase(MEMBER_A)).doesNotThrowAnyException();

        assertErased(MEMBER_A, ownedBefore, totalsBefore);
        assertThat(owned(MEMBER_B)).isEqualTo(otherBefore);
    }

    @Test
    void 운동_데이터가_없는_회원도_실패하지_않는다() {
        var totalsBefore = totals();

        assertThatCode(() -> eraser.erase(284_999L)).doesNotThrowAnyException();

        assertThat(totals()).isEqualTo(totalsBefore);
    }

    /**
     * H2는 entity로 스키마를 만들어 {@code routine_schedule}의 두 외래 키가 없다(`Long` 필드). MySQL과 같은 외래 키를 잠시 걸어
     * 삭제 순서를 확인한다. 기존 행 검사는 하지 않도록 NOCHECK로 걸고 끝나면 지운다(플랜 D11).
     */
    @Test
    void MySQL과_같은_외래_키를_걸어도_순서_위반이_없다() {
        var ownedBefore = owned(MEMBER_A);
        var totalsBefore = totals();
        jdbc.execute(
                "alter table routine_schedule add constraint tmp_fk_w284_schedule_routine"
                        + " foreign key (routine_id) references routine (id) nocheck");
        jdbc.execute(
                "alter table routine_schedule add constraint tmp_fk_w284_schedule_session"
                        + " foreign key (completed_session_id) references workout_session (id) nocheck");
        try {
            assertThatCode(() -> eraser.erase(MEMBER_A)).doesNotThrowAnyException();
        } finally {
            jdbc.execute(
                    "alter table routine_schedule drop constraint if exists tmp_fk_w284_schedule_routine");
            jdbc.execute(
                    "alter table routine_schedule drop constraint if exists tmp_fk_w284_schedule_session");
        }

        assertErased(MEMBER_A, ownedBefore, totalsBefore);
    }

    @Test
    void 중간에_실패하면_아무것도_지우지_않는다() {
        var ownedBefore = owned(MEMBER_A);
        doThrow(new IllegalStateException("루틴 삭제 실패"))
                .when(routineRepository)
                .deleteTargetsOwnedBy(anyLong());
        try {
            assertThatThrownBy(() -> eraser.erase(MEMBER_A))
                    .isInstanceOf(IllegalStateException.class);
        } finally {
            reset(routineRepository);
        }

        assertThat(owned(MEMBER_A)).isEqualTo(ownedBefore);
    }

    @Test
    void 지운_뒤_공개_조회는_비어_있다() {
        assertThat(recordQueries.weeklyActivities(MEMBER_A, RECORD_WEEK)).isNotEmpty();
        assertThat(recordIds(MEMBER_A)).isNotEmpty();
        assertThat(routineIds(MEMBER_A)).isNotEmpty();
        assertThat(scheduleIds(MEMBER_A)).isNotEmpty();

        eraser.erase(MEMBER_A);

        assertThat(recordQueries.weeklyActivities(MEMBER_A, RECORD_WEEK)).isEmpty();
        assertThat(recordIds(MEMBER_A)).isEmpty();
        assertThat(routineIds(MEMBER_A)).isEmpty();
        assertThat(scheduleIds(MEMBER_A)).isEmpty();
    }

    private java.util.List<Long> routineIds(long member) {
        return routineQueries.list(member).stream()
                .map(com.ssafy.kkugi.domain.workout.model.Routine::getId)
                .toList();
    }

    private java.util.List<Long> scheduleIds(long member) {
        return scheduleQueries.findBetween(member, today, today).stream()
                .map(WorkoutSchedule::getId)
                .toList();
    }

    private java.util.List<Long> recordIds(long member) {
        return recordQueries.list(member, RECORD_DATE, RECORD_DATE).stream()
                .map(WorkoutRecordSummary::sessionId)
                .toList();
    }
}
