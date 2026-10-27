package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutGoalRepository;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

// 플랜 S15P31E101-259 D5(첫 목표 설정 직후 판정), 리뷰 R1 F2·R2 F3. 판정이 실패해도 목표 저장은 성공으로 끝난다.
// 판정은 처음 설정일 때만 부른다. 그 주는 주 마감이 다시 센다.
class WeeklyWorkoutGoalFirstJudgmentTest {

    private static final LocalDate WEEK = LocalDate.of(2026, 10, 26);

    private final WeeklyWorkoutGoalWriter writer = mock(WeeklyWorkoutGoalWriter.class);
    private final WeeklyWorkoutGoalRepository repository = mock(WeeklyWorkoutGoalRepository.class);
    private final CoachingToday today = mock(CoachingToday.class);
    private final WeeklyWorkoutJudgmentService judgment = mock(WeeklyWorkoutJudgmentService.class);

    @SuppressWarnings("unchecked")
    private final ObjectProvider<WeeklyWorkoutJudgmentService> provider =
            mock(ObjectProvider.class);

    private final WeeklyWorkoutGoalService service =
            new WeeklyWorkoutGoalService(writer, repository, today, provider);

    @Test
    void judgmentFailureDoesNotFailFirstSetting() {
        given(today.weekStart()).willReturn(WEEK);
        given(writer.apply(anyLong(), any(), any())).willReturn(true);
        given(provider.getObject()).willReturn(judgment);
        doThrow(new IllegalStateException("DB 오류")).when(judgment).judgeIfAchieved(1L, WEEK);

        WeeklyWorkoutGoalView view = service.set(1L, 3);

        assertThat(view).isNotNull();
        verify(judgment).judgeIfAchieved(1L, WEEK);
    }

    @Test
    void changeDoesNotJudge() {
        given(today.weekStart()).willReturn(WEEK);
        given(writer.apply(anyLong(), any(), any())).willReturn(false);

        service.set(1L, 4);

        verify(provider, never()).getObject();
    }
}
