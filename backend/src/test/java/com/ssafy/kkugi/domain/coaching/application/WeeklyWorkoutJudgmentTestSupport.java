package com.ssafy.kkugi.domain.coaching.application;

import static org.mockito.BDDMockito.given;

import com.ssafy.kkugi.domain.coaching.event.WeeklyWorkoutGoalJudged;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutGoal;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutGoalCount;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutGoalRepository;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutJudgment;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutJudgmentRepository;
import com.ssafy.kkugi.domain.workout.application.WeeklyWorkoutActivity;
import com.ssafy.kkugi.domain.workout.application.WorkoutRecordQueryService;
import com.ssafy.kkugi.global.event.EventExecutorIdle;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 주간 운동 판정 테스트(S15P31E101-259 T7~T16)의 공통 준비. 이번 주와 Workout 조회는 대역으로 정하고, 목표·판정 행은 실제 DB(H2)에 쓴다.
 * 테스트를 트랜잭션으로 감싸지 않아 판정이 실제로 커밋되고 커밋 뒤 이벤트가 전달된다. 같은 준비를 쓰는 테스트가 한 Spring 컨텍스트를 함께 쓰도록 대역을 여기에 모은다.
 * 만든 행은 끝나고 지운다.
 */
@SpringBootTest
@Import(WeeklyWorkoutJudgmentTestSupport.Events.class)
abstract class WeeklyWorkoutJudgmentTestSupport {

    /** Growth가 판정 결과를 받는 내구 핸들러의 id(S15P31E101-815) */
    protected static final String GROWTH_HANDLER = "growth.streak-on-weekly-workout-goal-judged";

    protected static final long MEMBER = 990_001L;
    protected static final long OTHER = 990_002L;

    /** 2026-10-19는 월요일이다. */
    protected static final LocalDate W1 = LocalDate.of(2026, 10, 19);

    @Autowired protected WeeklyWorkoutJudgmentService service;
    @Autowired protected WeeklyWorkoutGoalService goalService;
    @Autowired protected WeeklyWorkoutGoalRepository goals;
    @Autowired protected WeeklyWorkoutJudgmentRepository judgments;
    @Autowired protected Events events;
    @Autowired protected JdbcTemplate jdbc;
    @Autowired protected ThreadPoolTaskExecutor eventExecutor;

    @MockitoBean protected CoachingToday today;
    @MockitoBean protected WorkoutRecordQueryService workouts;
    @MockitoSpyBean protected WeeklyWorkoutJudgeWriter writer;

    /** 판정 이벤트를 받는 테스트 전용 구독자. 커밋 전에 첫 판정을 멈춰 두는 지점도 여기 있다(T16). */
    public static class Events {
        final List<WeeklyWorkoutGoalJudged> committed = new CopyOnWriteArrayList<>();
        volatile CountDownLatch release;
        final CountDownLatch holding = new CountDownLatch(1);
        private final AtomicBoolean held = new AtomicBoolean();

        @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
        public void beforeCommit(WeeklyWorkoutGoalJudged event) throws InterruptedException {
            CountDownLatch gate = release;
            if (gate != null && held.compareAndSet(false, true)) {
                holding.countDown();
                gate.await(10, TimeUnit.SECONDS);
            }
        }

        @TransactionalEventListener
        public void afterCommit(WeeklyWorkoutGoalJudged event) {
            committed.add(event);
        }
    }

    @BeforeEach
    void resetEvents() {
        events.committed.clear();
        events.release = null;
        given(today.now())
                .willReturn(OffsetDateTime.of(2026, 11, 2, 0, 1, 0, 0, ZoneOffset.ofHours(9)));
    }

    @AfterEach
    void cleanUp() {
        // 남은 전달이 정리 뒤에 행을 다시 만들지 않게 실행기가 빌 때까지 기다린다
        EventExecutorIdle.waitFor(eventExecutor);
        deleteGrowthPublications();
        for (long member : new long[] {MEMBER, OTHER}) {
            jdbc.update("delete from weekly_workout_judgment where member_id = ?", member);
            jdbc.update("delete from weekly_workout_goal where member_id = ?", member);
            jdbc.update("delete from growth_weekly_judgment where member_id = ?", member);
            jdbc.update("delete from growth_member_lock where member_id = ?", member);
        }
    }

    protected void deleteGrowthPublications() {
        jdbc.update("delete from event_publication where handler_id = ?", GROWTH_HANDLER);
    }

    protected List<WeeklyWorkoutGoalJudged> committedFor(long member) {
        return events.committed.stream().filter(e -> e.memberId() == member).toList();
    }

    /** 처음 정한 주(목표 1)와 다음 주부터의 목표 행을 바로 넣는다. */
    protected void goalFrom(long member, LocalDate firstWeek, int nextTarget) {
        goals.save(WeeklyWorkoutGoal.firstWeek(member, firstWeek));
        goals.save(
                WeeklyWorkoutGoal.from(
                        member, firstWeek.plusWeeks(1), WeeklyWorkoutGoalCount.of(nextTarget)));
    }

    /** 그 주에 인정되는 운동(3세트 모두 완료, 끝난 시각에 바로 저장)들. */
    protected void workoutsIn(long member, LocalDate week, LocalDateTime... endedAts) {
        given(workouts.weeklyActivities(member, week))
                .willReturn(
                        IntStream.range(0, endedAts.length)
                                .mapToObj(i -> activity(i + 1, endedAts[i], endedAts[i]))
                                .toList());
    }

    protected static WeeklyWorkoutActivity activity(
            long sessionId, LocalDateTime endedAt, LocalDateTime firstSavedAt) {
        return new WeeklyWorkoutActivity(sessionId, endedAt, firstSavedAt, 3, 3);
    }

    protected List<WeeklyWorkoutJudgment> judgmentsOf(long member) {
        return judgments.findAll().stream().filter(j -> j.getMemberId() == member).toList();
    }
}
