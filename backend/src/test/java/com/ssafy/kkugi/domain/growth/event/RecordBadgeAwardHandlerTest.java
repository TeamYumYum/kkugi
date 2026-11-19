package com.ssafy.kkugi.domain.growth.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.meal.event.MealRecorded;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/**
 * Growth 지급 핸들러의 약속을 본다. 플랜 S15P31E101-790 T10(두 번 전달), T11(예외를 던져 다시 전달), T16(탈퇴한 회원), T17(지연 지표).
 *
 * <p>100g당 단백질 25g인 음식을 쓴다. 2,000g이면 단백질 500g이다.
 */
class RecordBadgeAwardHandlerTest extends RecordBadgeAwardTestSupport {
    private static final long MEMBER = 790_302L;

    @Override
    long member() {
        return MEMBER;
    }

    // T10. 장치가 한 번 전달한 이벤트를 다시 전달해도 한 행, 알림 한 번, 예외 없음이다
    @Test
    void 같은_이벤트를_두_번_전달해도_한_번만_지급하고_예외_없이_끝난다() throws Exception {
        long chicken = chicken();
        long mealId = idOf(saveMeal(UUID.randomUUID().toString(), 1, chicken, 2000));
        awaitHandlers();
        assertThat(earnedCodes()).containsExactly(DIET_FIRST, PROTEIN_500);

        // 핸들러가 커밋한 뒤 처리됨 표시 전에 서버가 꺼지면 같은 이벤트가 다시 온다(792 플랜 D4)
        assertThatCode(() -> handler.on(new MealRecorded(MEMBER, mealId)))
                .doesNotThrowAnyException();

        assertThat(earnedRows(DIET_FIRST)).isEqualTo(1);
        assertThat(earnedRows(PROTEIN_500)).isEqualTo(1);
        verify(badgeNotifier, times(1))
                .notifyAwarded(eq(MEMBER), eq(badgeId(DIET_FIRST)), anyString());
        verify(badgeNotifier, times(1))
                .notifyAwarded(eq(MEMBER), eq(badgeId(PROTEIN_500)), anyString());
        assertThat(publications(ON_MEAL_RECORDED))
                .singleElement()
                .satisfies(row -> assertThat(row.processed()).isTrue());
    }

    // T10. 같은 이벤트의 두 처리가 동시에 돌아도 유일 제약과 회원별 잠금으로 한 번만 지급한다
    @Test
    void 같은_이벤트의_두_처리가_동시에_돌아도_한_번만_지급한다() throws Exception {
        alreadyEarned(DIET_FIRST);
        long chicken = chicken();
        seedMealWithoutAward(chicken, 2000);
        MealRecorded event = new MealRecorded(MEMBER, 0L);
        CyclicBarrier start = new CyclicBarrier(2);

        List<Future<?>> runs = new ArrayList<>();
        try (var pool = Executors.newFixedThreadPool(2)) {
            for (int i = 0; i < 2; i++) {
                runs.add(
                        pool.submit(
                                () -> {
                                    start.await(10, TimeUnit.SECONDS);
                                    handler.on(event);
                                    return null;
                                }));
            }
            for (Future<?> run : runs) {
                // 두 처리 모두 예외 없이 끝난다
                run.get(30, TimeUnit.SECONDS);
            }
        }

        assertThat(earnedRows(PROTEIN_500)).isEqualTo(1);
        verify(badgeNotifier, times(1))
                .notifyAwarded(eq(MEMBER), eq(badgeId(PROTEIN_500)), anyString());
    }

    // T11. 지급 중 예외가 나면 핸들러가 예외를 밖으로 던진다
    @Test
    void 지급_중_예외가_나면_핸들러가_예외를_밖으로_던진다() {
        doThrow(new IllegalStateException("지급 실패")).when(recorder).award(eq(MEMBER), any(), any());

        assertThatThrownBy(() -> handler.on(new MealRecorded(MEMBER, 0L)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("지급 실패");

        assertThat(earnedCodes()).isEmpty();
    }

    // T11. 그래서 발행 기록이 처리되지 않은 채 남아 다시 전달될 수 있다
    @Test
    void 지급_중_예외가_나면_발행_기록이_처리되지_않은_채_남는다() throws Exception {
        doThrow(new IllegalStateException("지급 실패")).when(recorder).award(eq(MEMBER), any(), any());
        long chicken = chicken();

        // 지급이 실패해도 식사 저장은 성공한다(플랜 D2)
        saveMeal(UUID.randomUUID().toString(), 1, chicken, 100).andExpect(status().isCreated());
        awaitHandlers();

        assertThat(publications(ON_MEAL_RECORDED))
                .singleElement()
                .satisfies(row -> assertThat(row.processed()).isFalse());
        assertThat(earnedCodes()).isEmpty();
    }

    // T16. 발행 기록이 남은 회원이 탈퇴한 뒤 처리되면 지급하지 않고 정상으로 끝나 처리됨이 된다
    @Test
    void 탈퇴한_회원의_발행_기록은_지급_없이_처리됨이_된다() throws Exception {
        long chicken = chicken();
        // 저장 요청이 들어온 뒤, 핸들러가 지급하기 전에 탈퇴가 커밋된 상황이다.
        // 온보딩 확인은 통과시키고 Growth의 탈퇴 확인만 탈퇴로 답하게 한다
        given(onboardingStatus.isWithdrawn(MEMBER)).willReturn(true);

        saveMeal(UUID.randomUUID().toString(), 1, chicken, 2000).andExpect(status().isCreated());
        awaitHandlers();

        assertThat(publications(ON_MEAL_RECORDED))
                .singleElement()
                .satisfies(row -> assertThat(row.processed()).isTrue());
        assertThat(earnedCodes()).isEmpty();
        verify(badgeNotifier, never()).notifyAwarded(anyLong(), anyLong(), anyString());
        // 같은 이벤트를 직접 다시 넘겨도 예외 없이 끝난다
        assertThatCode(() -> handler.on(new MealRecorded(MEMBER, 0L))).doesNotThrowAnyException();
    }

    // T17. 처리가 끝나면 지연 지표에 이 핸들러 id의 태그로 한 건이 남는다
    @Test
    void 처리가_끝나면_지연_지표에_핸들러_id로_기록된다() throws Exception {
        long before = latencyCount(ON_MEAL_RECORDED);
        long chicken = chicken();

        saveMeal(UUID.randomUUID().toString(), 1, chicken, 100).andExpect(status().isCreated());
        awaitHandlers();

        assertThat(latencyCount(ON_MEAL_RECORDED)).isEqualTo(before + 1);
    }

    /**
     * 식사는 커밋되었지만 핸들러가 아직 지급하지 못한 상태를 만든다. 저장 API로 넣되 그동안의 지급을 실패시키고, 식사가 커밋된 뒤 실패 설정을 푼다. 처리되지 않은
     * 발행 기록 한 줄이 남는다.
     */
    private void seedMealWithoutAward(long foodId, int grams) throws Exception {
        doThrow(new IllegalStateException("준비 단계의 지급 실패"))
                .when(recorder)
                .award(eq(MEMBER), any(), any());
        saveMeal(UUID.randomUUID().toString(), 1, foodId, grams).andExpect(status().isCreated());
        awaitHandlers();
        org.mockito.Mockito.reset(recorder);
        assertThat(earnedRows(PROTEIN_500)).isZero();
    }
}
