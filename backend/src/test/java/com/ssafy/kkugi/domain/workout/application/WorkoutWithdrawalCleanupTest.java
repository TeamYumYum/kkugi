package com.ssafy.kkugi.domain.workout.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.member.event.MemberWithdrawn;
import com.ssafy.kkugi.domain.workout.WorkoutRecordFixtures;
import com.ssafy.kkugi.domain.workout.WorkoutWithdrawalFixtures;
import com.ssafy.kkugi.domain.workout.model.Routine;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecordData;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 플랜 S15P31E101-290 T4·T5. 탈퇴 처리(핸들러)가 끝난 뒤 늦게 커밋된 루틴·일정·완료 기록이 정리 작업 한 번으로 지워지는지 실제 H2와 실제 커밋으로
 * 확인한다. 공통 전제({@link WorkoutWithdrawalFixtures})의 회원 A는 정리 창 안에 탈퇴한 회원, B는 탈퇴하지 않은 회원이다. 회원 행은
 * Member 코드를 거치지 않고 SQL로 만든다.
 */
class WorkoutWithdrawalCleanupTest extends WorkoutWithdrawalFixtures {

    /** 정리 창(7일) 밖에 탈퇴한 회원 */
    private static final long MEMBER_C = 284_003L;

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    @Autowired private WorkoutWithdrawalCleanupScheduler cleanup;
    @Autowired private ApplicationEventPublisher eventPublisher;
    @Autowired private TransactionTemplate transactionTemplate;

    @BeforeEach
    void seedMembers() {
        LocalDateTime now = LocalDateTime.now(SEOUL);
        insertMember(MEMBER_A, "DEACTIVATED", now.minusHours(1));
        insertMember(MEMBER_B, "ACTIVE", null);
        insertMember(MEMBER_C, "DEACTIVATED", now.minusDays(8));
    }

    @AfterEach
    void deleteMembers() {
        eraser.erase(MEMBER_C);
        jdbc.update("delete from member where id in (?, ?, ?)", MEMBER_A, MEMBER_B, MEMBER_C);
    }

    // T4
    @Test
    void 핸들러_뒤에_생긴_탈퇴_회원_행을_한번에_정리한다() {
        // 탈퇴가 커밋되고 핸들러가 공통 전제의 행을 지운 뒤에
        transactionTemplate.executeWithoutResult(
                status -> eventPublisher.publishEvent(new MemberWithdrawn(MEMBER_A)));
        assertThat(owned(MEMBER_A)).allSatisfy((table, count) -> assertThat(count).isZero());
        // 탈퇴 전에 게이트를 통과한 루틴·일정·완료 기록 쓰기가 늦게 커밋된다
        lateWrites(MEMBER_A);
        lateWrites(MEMBER_C);
        assertThat(owned(MEMBER_A)).allSatisfy((table, count) -> assertThat(count).isPositive());
        long exercisesBefore = exerciseCount();

        cleanup.daily();

        assertThat(owned(MEMBER_A)).allSatisfy((table, count) -> assertThat(count).isZero());
        assertThat(exerciseCount()).isEqualTo(exercisesBefore);
        // 정리 창 밖의 탈퇴 회원은 건드리지 않는다
        assertThat(owned(MEMBER_C)).allSatisfy((table, count) -> assertThat(count).isPositive());
    }

    // T5
    @Test
    void 탈퇴하지_않은_회원의_데이터는_그대로다() {
        assertSeeded(MEMBER_B);
        Map<String, Long> before = owned(MEMBER_B);
        List<Long> sessionsBefore = sessionIds(MEMBER_B);

        cleanup.daily();

        assertThat(owned(MEMBER_B)).isEqualTo(before);
        assertThat(sessionIds(MEMBER_B)).isEqualTo(sessionsBefore);
        assertThat(owned(MEMBER_A)).allSatisfy((table, count) -> assertThat(count).isZero());
    }

    private void insertMember(long id, String status, LocalDateTime deactivatedAt) {
        LocalDateTime now = LocalDateTime.now(SEOUL);
        jdbc.update(
                "insert into member (id, status, role, deactivated_at, created_at, updated_at)"
                        + " values (?, ?, 'USER', ?, ?, ?)",
                id,
                status,
                deactivatedAt,
                now,
                now);
    }

    /** 루틴(종목·세트 목표) 하나, 그 루틴의 일정 하나, 그 일정으로 완료한 기록 하나를 저장한다. 여덟 테이블에 모두 행이 생긴다. */
    private void lateWrites(long member) {
        var goals = List.of(new Routine.GoalInput(new BigDecimal("60"), 8, null));
        long routineId =
                routineService
                        .create(
                                member,
                                new RoutineCommand(
                                        "늦은 루틴",
                                        List.of(
                                                new Routine.ExerciseInput(
                                                        null, exerciseId, 90, goals))))
                        .getId();
        var schedule = scheduleService.create(member, routineId, today);
        var base = WorkoutRecordFixtures.data(exerciseId);
        sessionService.store(
                member,
                UUID.randomUUID(),
                new WorkoutRecordData(
                        routineId,
                        schedule.getId(),
                        schedule.getScheduledDate(),
                        "늦은 루틴",
                        base.startedAt(),
                        base.endedAt(),
                        base.startComposition(),
                        base.performedComposition()));
    }

    private List<Long> sessionIds(long member) {
        return jdbc.queryForList(
                "select id from workout_session where member_id = ? order by id",
                Long.class,
                member);
    }
}
