package com.ssafy.kkugi.domain.meal.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.growth.application.FirstRecordBadgeAwarder;
import com.ssafy.kkugi.domain.growth.application.FirstRecordBadgeQuery;
import com.ssafy.kkugi.domain.growth.application.GrowthAwardTime;
import com.ssafy.kkugi.domain.growth.application.GrowthRecorder;
import com.ssafy.kkugi.domain.meal.application.MealClock;
import com.ssafy.kkugi.domain.meal.model.Food;
import com.ssafy.kkugi.domain.meal.model.FoodRepository;
import com.ssafy.kkugi.domain.meal.model.NutritionPer100g;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.global.event.EventExecutorIdle;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * 플랜 S15P31E101-589 T12·T13·T14와 플랜 S15P31E101-790 T5·T6·T7b·T7c·T19. 식사를 저장하면 뱃지가 실제로 생기고, 저장 응답에
 * 이 식사로 받은 첫 기록 뱃지가 담기는지 끝까지 본다.
 *
 * <p>{@code MealControllerTest}는 지급기와 획득 조회를 가짜로 바꿔 응답에 값이 실리는지만 본다. 그래서 "기록을 저장하면 뱃지를
 * 받는다"(REQ-GROWTH-08) 자체는 아무도 확인하지 않았다(리뷰 R1 F3 · R2). 여기서는 실제 지급기, 실제 조회, 실제 Growth 이벤트 핸들러로 DB에
 * 행이 생기는 것까지 확인한다.
 *
 * <p>저장이 실제로 커밋되도록 테스트 메서드를 트랜잭션으로 감싸지 않고 앞뒤로 표를 비운다. Growth 이벤트 핸들러가 커밋 뒤에 다른 스레드에서 지급하므로, 표를 비우기
 * 전에 이벤트 실행기가 빌 때까지 기다린다.
 *
 * <p>시계 둘을 고정한다. 식사 시계는 2026-10-20 13:00이고 뱃지 지급 시계는 그 1초 뒤다. 응답이 "식사의 생성 시각 이후에 받은 뱃지"를 고르므로, 두
 * 시계의 앞뒤가 실제와 같아야 한다. 지급 시계를 실제 시각으로 두면 고정한 식사 시계보다 언제나 늦어, 나중에 저장한 식사도 뱃지를 받은 것처럼 보인다.
 */
@Sql("/growth/badge-definitions.sql")
@SpringBootTest
@AutoConfigureMockMvc
class MealBadgeAwardIntegrationTest {
    private static final long MEMBER = 589_001L;
    private static final LocalDateTime MEAL_TIME = LocalDateTime.of(2026, 10, 20, 13, 0);
    private static final LocalDateTime AWARD_TIME = MEAL_TIME.plusSeconds(1);

    /** 뱃지를 받은 뒤에 저장하는 식사의 시각이다 */
    private static final LocalDateTime LATER_MEAL_TIME = MEAL_TIME.plusMinutes(5);

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenService jwtTokenService;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private FoodRepository foods;
    @Autowired private ThreadPoolTaskExecutor eventExecutor;
    @MockitoBean private MealClock mealClock;
    @MockitoBean private GrowthAwardTime awardTime;
    @MockitoBean private MemberOnboardingStatus onboardingStatus;
    @MockitoSpyBean private FirstRecordBadgeAwarder firstRecordBadgeAwarder;
    @MockitoSpyBean private FirstRecordBadgeQuery firstRecordBadgeQuery;
    @MockitoSpyBean private GrowthRecorder recorder;

    @BeforeEach
    void setUp() {
        given(onboardingStatus.isOnboarded(anyLong())).willReturn(true);
        given(mealClock.now()).willReturn(MEAL_TIME);
        given(awardTime.now()).willReturn(AWARD_TIME);
    }

    @BeforeEach
    @AfterEach
    void clean() {
        // 남은 전달이 정리 뒤에 행을 다시 만들지 않게 실행기가 빌 때까지 기다린다
        EventExecutorIdle.waitFor(eventExecutor);
        jdbc.update("delete from member_badge where member_id = ?", MEMBER);
        jdbc.update("delete from growth_member_lock where member_id = ?", MEMBER);
        jdbc.update("delete from meal_item");
        jdbc.update("delete from meal");
        jdbc.update("delete from food");
        jdbc.update(
                "delete from event_publication where payload like ?",
                "%\"memberId\":" + MEMBER + "%");
    }

    /** 공용 시드는 스트릭 뱃지만 담는다. 첫 기록 뱃지는 이 테스트가 직접 넣는다. */
    @BeforeEach
    void seedFirstRecordBadges() {
        jdbc.update(
                "insert into badge (code, name, description, category, condition_kind, threshold,"
                        + " created_at, updated_at)"
                        + " select 'DIET_FIRST_RECORD', '첫 식사', '첫 식사를 기록했어요', 'DIET',"
                        + " 'FIRST_RECORD', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP"
                        + " where not exists (select 1 from badge where code ="
                        + " 'DIET_FIRST_RECORD')");
        jdbc.update(
                "insert into badge (code, name, description, category, condition_kind, threshold,"
                        + " created_at, updated_at)"
                        + " select 'WORKOUT_FIRST_RECORD', '첫 운동', '첫 운동을 완료하고 기록했어요',"
                        + " 'WORKOUT', 'FIRST_RECORD', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP"
                        + " where not exists (select 1 from badge where code ="
                        + " 'WORKOUT_FIRST_RECORD')");
    }

    // 589 T12. 첫 식사를 저장하면 응답에 식단 첫 기록 뱃지가 오고 member_badge에 행이 실제로 생긴다
    @Test
    void firstMealAwardsDietBadgeAndPersistsIt() throws Exception {
        long rice = rice();

        save(body(UUID.randomUUID().toString(), rice))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.newBadges.length()").value(1))
                .andExpect(jsonPath("$.data.newBadges[0].code").value("DIET_FIRST_RECORD"))
                .andExpect(jsonPath("$.data.newBadges[0].earnedAt").isNotEmpty());

        assertThat(awardedCodes()).containsExactly("DIET_FIRST_RECORD");
    }

    // 790 T6(589 T13을 바꿨다). 첫 기록 지급까지 커밋된 상태에서 같은 clientUuid로 다시 보내면 200이고 같은 뱃지를 돌려준다.
    // 새로 지급하지 않으므로 획득 행은 그대로다
    @Test
    void resubmitReturnsSameFirstRecordBadgeWithoutAwardingAgain() throws Exception {
        long rice = rice();
        String uuid = UUID.randomUUID().toString();
        save(body(uuid, rice))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.newBadges[0].code").value("DIET_FIRST_RECORD"));
        awaitHandlers();
        List<Long> earnedRowIds = earnedRowIds();
        assertThat(earnedRowIds).hasSize(1);

        // 재전송은 나중에 온다. 그래도 기준은 식사를 처음 저장한 시각이다
        given(mealClock.now()).willReturn(LATER_MEAL_TIME);
        save(body(uuid, rice))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.newBadges.length()").value(1))
                .andExpect(jsonPath("$.data.newBadges[0].code").value("DIET_FIRST_RECORD"));
        awaitHandlers();

        assertThat(awardedCodes()).containsExactly("DIET_FIRST_RECORD");
        assertThat(earnedRowIds()).isEqualTo(earnedRowIds);
    }

    // 790 T5. 식사는 커밋되었고 첫 식사 뱃지는 아직 없는 상태에서 같은 clientUuid·같은 순번으로 다시 보내면 200이고,
    // 이 재전송이 뱃지를 지급해 응답에 담는다
    @Test
    void resubmitAwardsFirstRecordBadgeWhenFirstAttemptLeftNone() throws Exception {
        long rice = rice();
        String uuid = UUID.randomUUID().toString();
        save(body(uuid, rice)).andExpect(status().isCreated());
        awaitHandlers();
        // 저장은 커밋됐지만 첫 기록 지급 전에 서버가 멈춘 상태를 만든다
        jdbc.update("delete from member_badge where member_id = ?", MEMBER);
        assertThat(mealCount()).isEqualTo(1);

        save(body(uuid, rice))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.newBadges.length()").value(1))
                .andExpect(jsonPath("$.data.newBadges[0].code").value("DIET_FIRST_RECORD"));

        assertThat(awardedCodes()).containsExactly("DIET_FIRST_RECORD");
        assertThat(mealCount()).isEqualTo(1);
    }

    // 790 T7b. 요청 처리 스레드의 첫 기록 지급만 예외를 던져도 응답은 201이고 식사는 저장되어 있다.
    // Growth 이벤트 핸들러가 결국 첫 식사 뱃지를 지급한다. 응답의 newBadges 내용은 단언하지 않는다
    @Test
    void handlerStillAwardsWhenRequestThreadAwardFails() throws Exception {
        long rice = rice();
        doThrow(new IllegalStateException("요청 처리 스레드의 지급 실패"))
                .when(firstRecordBadgeAwarder)
                .award(anyLong(), anyString());

        save(body(UUID.randomUUID().toString(), rice)).andExpect(status().isCreated());
        awaitHandlers();

        assertThat(mealCount()).isEqualTo(1);
        assertThat(awardedCodes()).containsExactly("DIET_FIRST_RECORD");
    }

    // 790 T7c(리뷰 U2). 지급기는 실제 것을 쓰고, 요청 처리 스레드에서 부른 지급 저장만 실패한다.
    // 지급기가 그 실패를 컨트롤러에 알리므로 응답은 201·빈 목록이고 획득 조회를 부르지 않는다.
    // Growth 이벤트 핸들러가 결국 첫 식사 뱃지를 지급한다
    @Test
    void recorderFailureOnRequestThreadReachesControllerAndHandlerStillAwards() throws Exception {
        long rice = rice();
        CountDownLatch requestThreadFailed = new CountDownLatch(1);
        doAnswer(
                        invocation -> {
                            if (!Thread.currentThread().getName().startsWith("event-")) {
                                requestThreadFailed.countDown();
                                throw new IllegalStateException("요청 처리 스레드의 지급 저장 실패");
                            }
                            // 핸들러가 먼저 지급하면 요청 처리 스레드는 줄 것이 없어 지급 저장을 부르지 않는다.
                            // 그래서 핸들러는 요청 처리 스레드가 실패한 뒤에 지급한다
                            requestThreadFailed.await(10, TimeUnit.SECONDS);
                            return invocation.callRealMethod();
                        })
                .when(recorder)
                .award(anyLong(), any(), any());

        save(body(UUID.randomUUID().toString(), rice))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.newBadges.length()").value(0));
        awaitHandlers();

        // 요청 처리 스레드가 실제로 지급 저장까지 갔다가 실패했다
        assertThat(requestThreadFailed.getCount()).isZero();
        verify(firstRecordBadgeQuery, never()).earnedSince(anyLong(), anyString(), any());
        assertThat(mealCount()).isEqualTo(1);
        assertThat(awardedCodes()).containsExactly("DIET_FIRST_RECORD");
    }

    // 790 T19. Growth 이벤트 핸들러가 먼저 첫 식사 뱃지를 지급한 뒤에 요청 처리 스레드가 지급을 시도해도
    // 201 응답의 newBadges에 그 뱃지가 있고, 요청 처리 스레드는 새로 지급하지 않는다
    @Test
    void responseCarriesBadgeAwardedFirstByHandler() throws Exception {
        long rice = rice();
        AtomicReference<List<Long>> rowsBeforeRequestThread = new AtomicReference<>();
        doAnswer(
                        invocation -> {
                            // 저장이 커밋된 뒤다. 핸들러가 지급을 끝낼 때까지 기다린 다음에 실제 지급을 시도한다
                            EventExecutorIdle.waitFor(eventExecutor);
                            assertThat(awardedCodes()).containsExactly("DIET_FIRST_RECORD");
                            rowsBeforeRequestThread.set(earnedRowIds());
                            return invocation.callRealMethod();
                        })
                .when(firstRecordBadgeAwarder)
                .award(anyLong(), anyString());

        save(body(UUID.randomUUID().toString(), rice))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.newBadges.length()").value(1))
                .andExpect(jsonPath("$.data.newBadges[0].code").value("DIET_FIRST_RECORD"));

        // 지급기는 지급한 뱃지를 돌려주지 않는다. 요청 처리 스레드의 시도 앞뒤로 획득 행이 같은지로 본다
        assertThat(rowsBeforeRequestThread.get()).hasSize(1);
        assertThat(earnedRowIds()).isEqualTo(rowsBeforeRequestThread.get());
    }

    // 589 T14. 이미 받은 회원이 또 저장하면 빈 목록이고 행이 늘지 않는다
    @Test
    void secondMealAwardsNothing() throws Exception {
        long rice = rice();
        save(body(UUID.randomUUID().toString(), rice)).andExpect(status().isCreated());

        given(mealClock.now()).willReturn(LATER_MEAL_TIME);
        save(body(UUID.randomUUID().toString(), rice))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.newBadges.length()").value(0));

        assertThat(awardedCodes()).containsExactly("DIET_FIRST_RECORD");
    }

    // 790 D6(743의 테스트를 바꿨다). 단백질 누적이 단계를 넘는 식사를 저장해도 응답에는 첫 기록 뱃지만 온다.
    // 누적 뱃지는 Growth 이벤트 핸들러가 지급한다
    @Test
    void mealCrossingProteinStepReturnsOnlyFirstRecordBadge() throws Exception {
        // 쌀밥 200g의 단백질은 5g이다. 이 테스트만의 5g 단계를 두고 끝나면 지운다
        jdbc.update(
                "insert into badge (code, name, description, category, condition_kind, threshold,"
                        + " created_at, updated_at) values ('DIET_PROTEIN_T743', '단백질 시험',"
                        + " '단백질을 누적 5g 기록했어요', 'DIET', 'PROTEIN_G', 5, CURRENT_TIMESTAMP,"
                        + " CURRENT_TIMESTAMP)");
        try {
            long rice = rice();

            save(body(UUID.randomUUID().toString(), rice))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.newBadges.length()").value(1))
                    .andExpect(jsonPath("$.data.newBadges[0].code").value("DIET_FIRST_RECORD"));
            awaitHandlers();
            assertThat(awardedCodes()).containsExactly("DIET_FIRST_RECORD", "DIET_PROTEIN_T743");

            // 이미 받은 뒤의 저장에는 아무것도 담기지 않는다
            given(mealClock.now()).willReturn(LATER_MEAL_TIME);
            save(body(UUID.randomUUID().toString(), rice))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.newBadges.length()").value(0));
        } finally {
            awaitHandlers();
            jdbc.update(
                    "delete from member_badge where badge_id in (select id from badge where code ="
                            + " 'DIET_PROTEIN_T743')");
            jdbc.update("delete from badge where code = 'DIET_PROTEIN_T743'");
        }
    }

    private void awaitHandlers() {
        EventExecutorIdle.waitFor(eventExecutor);
    }

    private List<String> awardedCodes() {
        return jdbc.queryForList(
                "select b.code from member_badge mb join badge b on b.id = mb.badge_id"
                        + " where mb.member_id = ? order by b.code",
                String.class,
                MEMBER);
    }

    private List<Long> earnedRowIds() {
        return jdbc.queryForList(
                "select id from member_badge where member_id = ? order by id", Long.class, MEMBER);
    }

    private int mealCount() {
        return jdbc.queryForObject(
                "select count(*) from meal where member_id = ?", Integer.class, MEMBER);
    }

    private ResultActions save(String body) throws Exception {
        return mockMvc.perform(
                post("/api/v1/meals")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .header(
                                HttpHeaders.AUTHORIZATION,
                                "Bearer "
                                        + jwtTokenService.createAccessToken(
                                                new AuthenticatedMember(MEMBER, MemberRole.USER),
                                                UUID.randomUUID().toString())));
    }

    private static String body(String uuid, long foodId) {
        return "{\"clientUuid\":\"%s\",\"clientRevision\":1,".formatted(uuid)
                + "\"eatenAt\":\"2026-10-20T12:30:00+09:00\",\"mealType\":\"LUNCH\","
                + "\"items\":[{\"foodId\":%d,\"grams\":200}]}".formatted(foodId);
    }

    private long rice() {
        return foods.save(
                        new Food(
                                "T589-RICE",
                                "쌀밥",
                                new NutritionPer100g(
                                        new BigDecimal("130"),
                                        new BigDecimal("28.1"),
                                        new BigDecimal("2.5"),
                                        new BigDecimal("0.3")),
                                100,
                                true))
                .getId();
    }
}
