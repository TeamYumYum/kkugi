package com.ssafy.kkugi.domain.growth.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.growth.model.Badge;
import com.ssafy.kkugi.domain.meal.event.MealRecorded;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

/**
 * 플랜 S15P31E101-790 T10을 운영과 같은 MySQL 8.4에서 본다. H2와 MySQL은 잠금, 유일 제약 경합, JSON 칸 처리가 다를 수 있다. 스키마는
 * Flyway가 실제 마이그레이션으로 만든다. 그래서 시드({@code R__growth_badge_seed.sql})의 {@code DIET_PROTEIN_500}도 함께
 * 지급된다.
 *
 * <p>Docker가 필요하므로 기본 빌드에서 빼고 {@code ./gradlew mysqlTest}로 돌린다. Docker가 없으면 건너뛰지 않고 실패한다.
 */
@Tag("mysql")
@Testcontainers
@TestPropertySource(
        properties = {"spring.flyway.enabled=true", "spring.jpa.hibernate.ddl-auto=none"})
class RecordBadgeAwardMysqlIT extends RecordBadgeAwardTestSupport {

    @Container @ServiceConnection
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4");

    private static final long MEMBER = 790_306L;

    /** 시드가 넣는 실제 누적 단백질 뱃지다. 이 테스트의 시험 뱃지와 문턱이 같다 */
    private static final String SEEDED_PROTEIN_500 = "DIET_PROTEIN_500";

    @Override
    long member() {
        return MEMBER;
    }

    // T10. 장치가 한 번 전달한 이벤트를 다시 전달해도 한 행, 알림 한 번, 예외 없음이다
    @Test
    void 같은_이벤트를_두_번_전달해도_한_번만_지급하고_예외_없이_끝난다() throws Exception {
        createInboxMember();
        long chicken = chicken();
        long mealId = idOf(saveMeal(UUID.randomUUID().toString(), 1, chicken, 2000));
        awaitHandlers();
        assertThat(earnedCodes()).containsExactly(DIET_FIRST, SEEDED_PROTEIN_500, PROTEIN_500);

        assertThatCode(() -> handler.on(new MealRecorded(MEMBER, mealId)))
                .doesNotThrowAnyException();

        assertThat(earnedRows(DIET_FIRST)).isEqualTo(1);
        assertFirstMealNotification();
        for (String code : List.of(SEEDED_PROTEIN_500, PROTEIN_500)) {
            assertThat(earnedRows(code)).as(code).isEqualTo(1);
            verify(badgeNotifier, times(1))
                    .notifyAwarded(eq(MEMBER), eq(badgeId(code)), anyString());
        }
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

        // 두 처리가 모두 "아직 받지 않았다"고 읽고 같은 뱃지의 지급에 들어선 뒤에야 풀어 준다.
        // 한쪽이 먼저 끝나 다른 쪽이 미지급 목록에서 그 뱃지를 못 보면 장벽이 시간 초과로 깨져 테스트가 실패한다
        CyclicBarrier bothInsideAward = new CyclicBarrier(2);
        List<Object> awardOutcomes = new CopyOnWriteArrayList<>();
        doAnswer(
                        invocation -> {
                            Badge badge = invocation.getArgument(1);
                            if (!PROTEIN_500.equals(badge.getCode())) {
                                return invocation.callRealMethod();
                            }
                            bothInsideAward.await(10, TimeUnit.SECONDS);
                            try {
                                Object awarded = invocation.callRealMethod();
                                awardOutcomes.add(awarded);
                                return awarded;
                            } catch (Throwable e) {
                                awardOutcomes.add(e);
                                throw e;
                            }
                        })
                .when(recorder)
                .award(eq(MEMBER), any(), any());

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

        // 두 처리가 실제로 겹쳤다. 둘 다 같은 뱃지를 지급하려 했고, 한쪽은 저장했고 다른 쪽은 MySQL 유일 제약에 걸렸다
        assertThat(bothInsideAward.isBroken()).isFalse();
        assertThat(awardOutcomes).hasSize(2);
        assertThat(awardOutcomes).filteredOn(Boolean.TRUE::equals).hasSize(1);
        assertThat(awardOutcomes)
                .filteredOn(outcome -> outcome instanceof DataIntegrityViolationException)
                .hasSize(1);

        for (String code : List.of(SEEDED_PROTEIN_500, PROTEIN_500)) {
            assertThat(earnedRows(code)).as(code).isEqualTo(1);
            verify(badgeNotifier, times(1))
                    .notifyAwarded(eq(MEMBER), eq(badgeId(code)), anyString());
        }
        verify(recorder, times(2))
                .award(eq(MEMBER), argThat(badge -> PROTEIN_500.equals(badge.getCode())), any());
    }

    // Flyway가 만든 발행 기록 표에 줄이 생기고, MySQL JSON 칸의 본문이 다시 읽혀 핸들러에 닿는다
    @Test
    void 식사를_저장하면_발행_기록이_생기고_JSON_본문이_핸들러에_전달된_뒤_처리됨이_된다() throws Exception {
        assertThat(columnType("event_publication", "payload")).isEqualTo("json");
        assertThat(columnType("event_publication", "processed_at")).isEqualTo("datetime");
        createInboxMember();
        long chicken = chicken();

        long mealId = idOf(saveMeal(UUID.randomUUID().toString(), 1, chicken, 100));
        awaitHandlers();

        // 본문을 MySQL JSON 함수로 읽는다. 회원과 식사 식별자가 그대로 들어 있고 처리 시각이 채워졌다
        Integer processedRows =
                jdbc.queryForObject(
                        "select count(*) from event_publication where handler_id = ?"
                                + " and json_extract(payload, '$.memberId') = ?"
                                + " and json_extract(payload, '$.mealId') = ?"
                                + " and processed_at is not null",
                        Integer.class,
                        ON_MEAL_RECORDED,
                        MEMBER,
                        mealId);
        assertThat(processedRows).isEqualTo(1);
        assertThat(publications(ON_MEAL_RECORDED)).hasSize(1);
        // 저장 컨트롤러의 지급은 막혀 있다. 첫 식사 뱃지가 있으면 핸들러가 본문에서 이 회원을 읽어 지급한 것이다
        assertThat(earnedCodes()).containsExactly(DIET_FIRST);
        assertFirstMealNotification();
    }

    // 단위 5의 마이그레이션(V202611201200)이 MySQL에 적용되어 있다
    @Test
    void 뱃지_정의에_기존_회원_확인_시각_칸이_있다() {
        assertThat(columnType("badge", "backfilled_at")).isEqualTo("datetime");
    }

    /** 칸이 없으면 null이다 */
    private String columnType(String table, String column) {
        List<String> types =
                jdbc.queryForList(
                        "select data_type from information_schema.columns"
                                + " where table_schema = database() and table_name = ?"
                                + " and column_name = ?",
                        String.class,
                        table,
                        column);
        return types.isEmpty() ? null : types.getFirst();
    }

    /**
     * 식사는 커밋되었지만 뱃지는 아직 지급되지 않은 상태를 만든다. 저장 API로 넣되 그동안의 지급은 저장 없이 돌아오게 하고, 핸들러가 끝난 뒤 그 설정을 푼다. 발행
     * 기록은 처리됨이 되므로 릴레이가 같은 이벤트를 다시 전달해 동시 처리에 끼어들지 않는다.
     */
    private void seedMealWithoutAward(long foodId, int grams) throws Exception {
        doReturn(false).when(recorder).award(eq(MEMBER), any(), any());
        saveMeal(UUID.randomUUID().toString(), 1, foodId, grams).andExpect(status().isCreated());
        awaitHandlers();
        Mockito.reset(recorder);
        assertThat(earnedRows(PROTEIN_500)).isZero();
        assertThat(earnedRows(SEEDED_PROTEIN_500)).isZero();
    }
}
