package com.ssafy.kkugi.domain.growth.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * 식사 저장·수정·재전송이 커밋되면 Growth 핸들러가 뱃지를 지급하는지 저장 API부터 끝까지 본다. 플랜 S15P31E101-790 T3(발행 기록 부분), T4, T9,
 * T18.
 *
 * <p>100g당 단백질 25g인 음식을 쓴다. 1,960g은 단백질 490g, 2,000g은 500g, 2,080g은 520g이다.
 */
class MealRecordBadgeAwardTest extends RecordBadgeAwardTestSupport {
    private static final long MEMBER = 790_301L;

    @Override
    long member() {
        return MEMBER;
    }

    // T3(발행 기록 부분). 첫 식사와 발행 기록이 함께 커밋되고, 처리 뒤 처리됨이 된다
    @Test
    void 첫_식사를_저장하면_발행_기록이_함께_커밋되고_처리됨이_된다() throws Exception {
        long chicken = chicken();

        saveMeal(UUID.randomUUID().toString(), 1, chicken, 100).andExpect(status().isCreated());
        awaitHandlers();

        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from meal where member_id = ?",
                                Integer.class,
                                MEMBER))
                .isEqualTo(1);
        assertThat(publications())
                .singleElement()
                .satisfies(
                        row -> {
                            assertThat(row.handlerId()).isEqualTo(ON_MEAL_RECORDED);
                            assertThat(row.processed()).isTrue();
                        });
        // 저장 컨트롤러의 지급을 막아 두었으므로 첫 식사 뱃지는 핸들러가 준 것이다
        assertThat(earnedCodes()).containsExactly(DIET_FIRST);
    }

    // T4. 첫 식사 뱃지를 이미 받은 회원이 누적 단백질 500g을 넘기면 핸들러가 500g 뱃지를 주고 한 번 알린다
    @Test
    void 누적_단백질_500g을_넘는_식사를_저장하면_핸들러가_뱃지를_주고_한_번_알린다() throws Exception {
        alreadyEarned(DIET_FIRST);
        long chicken = chicken();

        saveMeal(UUID.randomUUID().toString(), 1, chicken, 2000).andExpect(status().isCreated());
        awaitHandlers();

        assertThat(earnedCodes()).containsExactly(DIET_FIRST, PROTEIN_500);
        verify(badgeNotifier, times(1))
                .notifyAwarded(eq(MEMBER), eq(badgeId(PROTEIN_500)), anyString());
        verify(badgeNotifier, times(1)).notifyAwarded(anyLong(), anyLong(), anyString());
    }

    // 저장 컨트롤러의 첫 기록 지급 시도와 핸들러의 지급이 겹쳐도 누적 뱃지는 한 번만 지급하고 한 번만 알린다.
    // 누적 뱃지는 이제 핸들러만 준다(플랜 D6)
    @Test
    void 저장_컨트롤러와_핸들러가_함께_지급하려_해도_한_번만_지급한다() throws Exception {
        letControllerAwardToo();
        alreadyEarned(DIET_FIRST);
        long chicken = chicken();

        saveMeal(UUID.randomUUID().toString(), 1, chicken, 2000).andExpect(status().isCreated());
        awaitHandlers();

        assertThat(earnedRows(PROTEIN_500)).isEqualTo(1);
        verify(badgeNotifier, times(1))
                .notifyAwarded(eq(MEMBER), eq(badgeId(PROTEIN_500)), anyString());
        assertThat(publications(ON_MEAL_RECORDED))
                .singleElement()
                .satisfies(row -> assertThat(row.processed()).isTrue());
    }

    // T9. 누적 490g에서 수정으로 520g이 되면 수정 발행 기록이 커밋되고 500g 뱃지가 지급된다
    @Test
    void 식사_수정으로_누적_단백질_500g을_넘기면_뱃지를_준다() throws Exception {
        alreadyEarned(DIET_FIRST);
        long chicken = chicken();
        long mealId = idOf(saveMeal(UUID.randomUUID().toString(), 1, chicken, 1960));
        awaitHandlers();
        assertThat(earnedCodes()).containsExactly(DIET_FIRST);
        assertThat(publications(ON_MEAL_CHANGED)).isEmpty();

        changeMeal(mealId, chicken, 2080).andExpect(status().isOk());
        awaitHandlers();

        assertThat(publications(ON_MEAL_CHANGED))
                .singleElement()
                .satisfies(row -> assertThat(row.processed()).isTrue());
        assertThat(earnedCodes()).containsExactly(DIET_FIRST, PROTEIN_500);
        verify(badgeNotifier, times(1))
                .notifyAwarded(eq(MEMBER), eq(badgeId(PROTEIN_500)), anyString());
    }

    // T18. 같은 clientUuid의 높은 순번 재전송으로 490g에서 520g이 되어도 같은 결과다. 같은 순번 재전송은 줄을 만들지 않는다
    @Test
    void 높은_순번_재전송으로_누적_단백질_500g을_넘기면_뱃지를_준다() throws Exception {
        alreadyEarned(DIET_FIRST);
        long chicken = chicken();
        String uuid = UUID.randomUUID().toString();
        saveMeal(uuid, 1, chicken, 1960).andExpect(status().isCreated());
        // 같은 순번의 같은 내용은 식사를 바꾸지 않으므로 발행하지 않는다
        saveMeal(uuid, 1, chicken, 1960).andExpect(status().isOk());
        awaitHandlers();
        assertThat(publications(ON_MEAL_RECORDED)).hasSize(1);
        assertThat(publications(ON_MEAL_CHANGED)).isEmpty();
        assertThat(earnedCodes()).containsExactly(DIET_FIRST);
        verify(badgeNotifier, never()).notifyAwarded(anyLong(), anyLong(), anyString());

        saveMeal(uuid, 2, chicken, 2080).andExpect(status().isOk());
        awaitHandlers();

        assertThat(publications(ON_MEAL_CHANGED))
                .singleElement()
                .satisfies(row -> assertThat(row.processed()).isTrue());
        assertThat(publications(ON_MEAL_RECORDED)).hasSize(1);
        assertThat(earnedCodes()).containsExactly(DIET_FIRST, PROTEIN_500);
        verify(badgeNotifier, times(1))
                .notifyAwarded(eq(MEMBER), eq(badgeId(PROTEIN_500)), anyString());
    }
}
