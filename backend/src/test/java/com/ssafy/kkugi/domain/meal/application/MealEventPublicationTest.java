package com.ssafy.kkugi.domain.meal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

import com.ssafy.kkugi.domain.meal.event.MealChanged;
import com.ssafy.kkugi.domain.meal.event.MealRecorded;
import com.ssafy.kkugi.domain.meal.model.MealException;
import com.ssafy.kkugi.domain.meal.model.MealType;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;

/**
 * 플랜 S15P31E101-790 D7·D10, T18의 발행 부분. 식사 저장과 수정이 내용을 실제로 쓴 경우에만 이벤트를 한 번 발행하는지 본다. 쓰기 부품의 트랜잭션이
 * 실제로 커밋하도록 테스트 메서드를 트랜잭션으로 감싸지 않고, 이 테스트 회원의 행만 앞뒤로 지운다.
 */
@SpringBootTest
@RecordApplicationEvents
class MealEventPublicationTest {

    // 다른 테스트가 만든 회원과 겹치지 않는 큰 회원 ID
    private static final long MEMBER = 979_001L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 10, 20, 13, 0);

    @Autowired private MealCommandService commandService;
    @Autowired private MealMutationService mutationService;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ApplicationEvents events;
    @MockitoBean private MealClock mealClock;

    private String clientUuid;

    @BeforeEach
    void setUp() {
        cleanUp();
        given(mealClock.now()).willReturn(NOW);
        clientUuid = UUID.randomUUID().toString();
    }

    @AfterEach
    void cleanUp() {
        jdbc.update(
                "delete from meal_item where meal_id in (select id from meal where member_id = ?)",
                MEMBER);
        jdbc.update("delete from meal where member_id = ?", MEMBER);
    }

    @Test
    void 새_식사를_저장하면_MealRecorded를_한_번_발행한다() {
        MealSaveResult saved = commandService.save(saveCommand(1, "음식1"));

        assertThat(saved.created()).isTrue();
        assertThat(events.stream(MealRecorded.class))
                .containsExactly(new MealRecorded(MEMBER, saved.meal().id()));
        assertThat(events.stream(MealChanged.class)).isEmpty();
    }

    // T18의 발행 부분
    @Test
    void 높은_순번_재전송은_MealChanged를_한_번_발행한다() {
        long mealId = commandService.save(saveCommand(1, "음식1")).meal().id();
        events.clear();

        MealSaveResult resent = commandService.save(saveCommand(2, "음식2"));

        assertThat(resent.created()).isFalse();
        assertThat(events.stream(MealChanged.class))
                .containsExactly(new MealChanged(MEMBER, mealId));
        assertThat(events.stream(MealRecorded.class)).isEmpty();
    }

    // T18의 발행 부분
    @Test
    void 같거나_낮은_순번_재전송은_아무것도_발행하지_않는다() {
        commandService.save(saveCommand(2, "음식2"));
        events.clear();

        assertThat(commandService.save(saveCommand(2, "음식2")).created()).isFalse();
        assertThat(commandService.save(saveCommand(1, "음식1")).created()).isFalse();

        assertThat(events.stream(MealRecorded.class)).isEmpty();
        assertThat(events.stream(MealChanged.class)).isEmpty();
    }

    @Test
    void 예외로_끝난_저장은_아무것도_발행하지_않는다() {
        commandService.save(saveCommand(1, "음식1"));
        events.clear();

        // 같은 순번에 다른 내용이 오면 저장 순번 충돌이다
        assertThatThrownBy(() -> commandService.save(saveCommand(1, "다른 음식")))
                .isInstanceOf(MealException.ClientRevisionConflict.class);

        assertThat(events.stream(MealRecorded.class)).isEmpty();
        assertThat(events.stream(MealChanged.class)).isEmpty();
    }

    @Test
    void 식사를_고치면_MealChanged를_한_번_발행하고_지우면_발행하지_않는다() {
        long mealId = commandService.save(saveCommand(1, "음식1")).meal().id();
        events.clear();

        ChangedMeal changed =
                mutationService.change(
                        new MealChangeCommand(
                                MEMBER,
                                mealId,
                                eatenAt(),
                                MealType.SNACK,
                                List.of(new MealItemCommand(null, null, "고친 음식")),
                                0L));

        assertThat(events.stream(MealChanged.class))
                .containsExactly(new MealChanged(MEMBER, mealId));
        assertThat(events.stream(MealRecorded.class)).isEmpty();

        events.clear();
        mutationService.delete(MEMBER, mealId, changed.version());

        assertThat(events.stream(MealChanged.class)).isEmpty();
        assertThat(events.stream(MealRecorded.class)).isEmpty();
    }

    @Test
    void 같은_내용으로_다시_고치면_MealChanged를_발행하지_않는다() {
        long mealId = commandService.save(saveCommand(1, "음식1")).meal().id();
        ChangedMeal changed =
                mutationService.change(
                        new MealChangeCommand(
                                MEMBER,
                                mealId,
                                eatenAt(),
                                MealType.SNACK,
                                List.of(new MealItemCommand(null, null, "고친 음식")),
                                0L));
        events.clear();

        mutationService.change(
                new MealChangeCommand(
                        MEMBER,
                        mealId,
                        eatenAt(),
                        MealType.SNACK,
                        List.of(new MealItemCommand(null, null, "고친 음식")),
                        changed.version()));

        assertThat(events.stream(MealChanged.class)).isEmpty();
        assertThat(events.stream(MealRecorded.class)).isEmpty();
    }

    @Test
    void 지운_식사는_모든_순번의_재전송을_거절한다() {
        long mealId = commandService.save(saveCommand(1, "음식1")).meal().id();
        mutationService.delete(MEMBER, mealId, 0L);
        events.clear();

        assertThatThrownBy(() -> commandService.save(saveCommand(1, "음식1")))
                .isInstanceOf(MealException.AlreadyDeleted.class);
        assertThatThrownBy(() -> commandService.save(saveCommand(2, "음식2")))
                .isInstanceOf(MealException.AlreadyDeleted.class);
        assertThat(events.stream(MealRecorded.class)).isEmpty();
        assertThat(events.stream(MealChanged.class)).isEmpty();
    }

    private MealSaveCommand saveCommand(int revision, String foodName) {
        return new MealSaveCommand(
                MEMBER,
                clientUuid,
                revision,
                eatenAt(),
                MealType.LUNCH,
                List.of(new MealItemCommand(null, null, foodName)));
    }

    private static OffsetDateTime eatenAt() {
        return OffsetDateTime.of(2026, 10, 20, 12, 0, 0, 0, ZoneOffset.ofHours(9));
    }
}
