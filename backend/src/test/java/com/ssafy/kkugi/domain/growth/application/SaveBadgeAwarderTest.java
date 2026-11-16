package com.ssafy.kkugi.domain.growth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.meal.application.MealQueryService;
import com.ssafy.kkugi.domain.workout.application.WorkoutRecordQueryService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/** 저장 직후 지급이 첫 기록과 그 분류의 누적 뱃지를 함께 돌려주는지 본다. 플랜 S15P31E101-743 T1-T4. */
@SpringBootTest
class SaveBadgeAwarderTest {
    private static final Long MEMBER = 743001L;
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 16);
    private static final LocalDateTime AWARDED_AT = TODAY.atTime(19, 0);

    @Autowired private SaveBadgeAwarder awarder;
    @Autowired private JdbcTemplate jdbc;
    @MockitoBean private MealQueryService meals;
    @MockitoBean private WorkoutRecordQueryService workouts;
    @MockitoBean private GrowthToday today;
    @MockitoBean private GrowthAwardTime awardTime;
    @MockitoSpyBean private GrowthRecorder recorder;

    @BeforeEach
    void prepare() {
        clean();
        jdbc.update(
                "INSERT INTO badge (code, name, description, category, condition_kind, threshold,"
                        + " created_at, updated_at) VALUES ('DIET_FIRST_RECORD', '첫 식사', '첫 식사',"
                        + " 'DIET', 'FIRST_RECORD', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),"
                        + " ('WORKOUT_FIRST_RECORD', '첫 운동', '첫 운동', 'WORKOUT', 'FIRST_RECORD', 1,"
                        + " CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)");
        seedKind(
                "WORKOUT",
                "VOLUME_KG",
                "WORKOUT_VOLUME_",
                new int[] {1000, 5000},
                List.of("기린 한 마리", "코끼리 한 마리"));
        seedKind(
                "DIET",
                "PROTEIN_G",
                "DIET_PROTEIN_",
                new int[] {500, 3000},
                List.of("첫 닭가슴살", "닭가슴살 러버"));
        given(today.get()).willReturn(TODAY);
        given(awardTime.now()).willReturn(AWARDED_AT);
    }

    @AfterEach
    void clean() {
        jdbc.update("DELETE FROM member_badge WHERE member_id = ?", MEMBER);
        jdbc.update("DELETE FROM growth_member_lock WHERE member_id = ?", MEMBER);
        jdbc.update(
                "DELETE FROM member_badge WHERE badge_id IN (SELECT id FROM badge WHERE"
                        + " condition_kind IN ('FIRST_RECORD', 'VOLUME_KG', 'PROTEIN_G'))");
        jdbc.update(
                "DELETE FROM badge WHERE condition_kind IN ('FIRST_RECORD', 'VOLUME_KG', 'PROTEIN_G')");
    }

    // T1
    @Test
    void workoutSaveAwardsVolumeBadge() {
        awardDirectly("WORKOUT_FIRST_RECORD");
        given(workouts.totalVolumeKg(MEMBER)).willReturn(1200L);

        assertThat(awarder.award(MEMBER, "WORKOUT"))
                .extracting(GrowthBadge::name)
                .containsExactly("기린 한 마리");
    }

    // T2
    @Test
    void mealSaveAwardsProteinBadge() {
        awardDirectly("DIET_FIRST_RECORD");
        given(meals.totalProteinG(MEMBER)).willReturn(new BigDecimal("600"));

        assertThat(awarder.award(MEMBER, "DIET"))
                .extracting(GrowthBadge::name)
                .containsExactly("첫 닭가슴살");
        // 식사 저장은 운동 볼륨을 보지 않는다
        verify(workouts, never()).totalVolumeKg(anyLong());
    }

    // T3
    @Test
    void firstAndCumulativeTogether() {
        given(workouts.totalVolumeKg(MEMBER)).willReturn(1000L);

        assertThat(awarder.award(MEMBER, "WORKOUT"))
                .extracting(GrowthBadge::name)
                .containsExactly("첫 운동", "기린 한 마리");
    }

    // T4
    @Test
    void alreadyEarnedNotReturned() {
        awardDirectly("WORKOUT_FIRST_RECORD");
        awardDirectly("WORKOUT_VOLUME_1000");
        awardDirectly("WORKOUT_VOLUME_5000");

        assertThat(awarder.award(MEMBER, "WORKOUT")).isEmpty();
        // 미지급 단계가 없으면 누적 합계를 읽지 않는다
        verify(workouts, never()).totalVolumeKg(anyLong());
    }

    // 리뷰 R2 F2. 누적 단계를 차례로 주다 중간에 실패해도, 이미 커밋하고 알린 낮은 단계는 응답에 남는다
    @Test
    void partialFailureKeepsAlreadyAwarded() {
        awardDirectly("WORKOUT_FIRST_RECORD");
        given(workouts.totalVolumeKg(MEMBER)).willReturn(6000L);
        doThrow(new IllegalStateException("지급 실패"))
                .when(recorder)
                .award(
                        anyLong(),
                        argThat(badge -> badge != null && badge.getThreshold() == 5000),
                        any());

        assertThat(awarder.award(MEMBER, "WORKOUT"))
                .extracting(GrowthBadge::name)
                .containsExactly("기린 한 마리");
    }

    /** 이미 받은 상태를 만든다. 지급기를 거치지 않고 획득 사실만 넣는다 */
    private void awardDirectly(String code) {
        jdbc.update(
                "INSERT INTO member_badge (member_id, badge_id, earned_at, evidence_streak_count,"
                        + " created_at) SELECT ?, id, ?, 0, CURRENT_TIMESTAMP FROM badge WHERE code = ?",
                MEMBER,
                AWARDED_AT,
                code);
    }

    private void seedKind(
            String category, String kind, String prefix, int[] thresholds, List<String> names) {
        for (int i = 0; i < thresholds.length; i++) {
            jdbc.update(
                    "INSERT INTO badge (code, name, description, category, condition_kind, threshold,"
                            + " created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP,"
                            + " CURRENT_TIMESTAMP)",
                    prefix + thresholds[i],
                    names.get(i),
                    names.get(i),
                    category,
                    kind,
                    thresholds[i]);
        }
    }
}
