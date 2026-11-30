package com.ssafy.kkugi.domain.meal.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ssafy.kkugi.domain.meal.model.Meal;
import com.ssafy.kkugi.domain.meal.model.MealItem;
import com.ssafy.kkugi.domain.meal.model.MealRepository;
import com.ssafy.kkugi.domain.meal.model.MealType;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.IntFunction;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.mockito.invocation.InvocationOnMock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

// 플랜 T20~T23. 테스트 트랜잭션 없이 실제 커밋·롤백과 행 잠금을 확인한다(리뷰 R1 F4, R2 F2).
// MealMutationControllerTest는 테스트 트랜잭션 안에서 돌아 쓰기 부품의 트랜잭션 경계를 실행하지 않는다.
// DB 접속 설정을 바꾸면 같은 테스트를 MySQL에서도 돌릴 수 있게 SQL은 두 DB에 공통인 문법만 쓴다.
@SpringBootTest
@AutoConfigureMockMvc
class MealMutationCommitTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final long MEMBER = 9_172L;

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManager entityManager;
    @Autowired private JwtTokenService jwtTokenService;
    private final ObjectMapper objectMapper = new ObjectMapper();
    @MockitoSpyBean private MealRepository mealRepository;
    @MockitoBean private MemberOnboardingStatus onboardingStatus;

    private LocalDateTime now;

    @BeforeEach
    void setUp() {
        given(onboardingStatus.isOnboarded(anyLong())).willReturn(true);
        now = LocalDateTime.now(SEOUL).truncatedTo(ChronoUnit.MICROS);
        cleanUp();
    }

    /** 이 테스트들은 커밋하므로 같은 메모리 DB를 쓰는 다른 테스트에 행을 남기지 않는다. */
    @AfterEach
    void cleanUp() {
        jdbc.update(
                "delete from meal_item where meal_id in (select id from meal where member_id = ?)",
                MEMBER);
        jdbc.update("delete from meal where member_id = ?", MEMBER);
    }

    // T20. 쓰기 부품의 트랜잭션이 커밋해야 DB가 바뀐다. 트랜잭션이 없으면 잠금 조회가 실패한다
    @Test
    void 고치고_지운_결과가_커밋된다() throws Exception {
        long mealId = saveToday("떡볶이");

        mockMvc.perform(patchMeal(mealId, body("SNACK", "김밥", "라면")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(2));

        assertThat(version(mealId)).isEqualTo(1L);
        assertThat(mealType(mealId)).isEqualTo("SNACK");
        assertThat(foodNames(mealId)).containsExactly("김밥", "라면");

        mockMvc.perform(deleteMeal(mealId)).andExpect(status().isOk());

        assertThat(version(mealId)).isEqualTo(2L);
        assertThat(isDeleted(mealId)).isTrue();
    }

    // 같은 출발 버전으로 동시에 온 수정은 하나만 200이고, 나머지는 409이며 최종은 성공한 수정이다
    @Test
    void 같은_버전으로_동시에_고치면_하나만_적용된다() throws Exception {
        long mealId = saveToday("떡볶이");
        int requests = 8;
        long expected = version(mealId);

        List<MockHttpServletResponse> responses =
                runTogether(
                        requests,
                        i ->
                                patchMeal(
                                        mealId,
                                        body("DINNER", "동시" + i + "-가", "동시" + i + "-나"),
                                        expected));

        int applied = 0;
        String winner = null;
        for (int i = 0; i < requests; i++) {
            MockHttpServletResponse response = responses.get(i);
            if (response.getStatus() == 200) {
                applied++;
                assertThat(responseFoodNames(response))
                        .containsExactly("동시" + i + "-가", "동시" + i + "-나");
                winner = "동시" + i;
            } else {
                assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(409);
                JsonNode root = objectMapper.readTree(response.getContentAsString());
                assertThat(root.at("/error/code").asText()).isEqualTo("MEAL_VERSION_CONFLICT");
                assertThat(root.at("/data/deleted").asBoolean()).isFalse();
            }
        }
        assertThat(applied).isEqualTo(1);
        assertThat(version(mealId)).isEqualTo(expected + 1);
        assertThat(foodNames(mealId)).containsExactly(winner + "-가", winner + "-나");
    }

    // 같은 출발 버전으로 수정과 삭제가 함께 오면 하나만 성공한다. 삭제가 성공하면 식사는 지워진 채로 남는다
    @Test
    void 같은_버전으로_동시에_고치고_지우면_하나만_적용된다() throws Exception {
        long mealId = saveToday("떡볶이");
        int patches = 6;
        long expected = version(mealId);

        List<MockHttpServletResponse> responses =
                runTogether(
                        patches + 1,
                        i ->
                                i == patches
                                        ? deleteMeal(mealId, expected)
                                        : patchMeal(mealId, body("DINNER", "동시" + i), expected));

        boolean deleteWon = responses.get(patches).getStatus() == 200;
        if (!deleteWon) {
            assertThat(responses.get(patches).getStatus())
                    .as(responses.get(patches).getContentAsString())
                    .isEqualTo(409);
            assertThat(
                            objectMapper
                                    .readTree(responses.get(patches).getContentAsString())
                                    .at("/error/code")
                                    .asText())
                    .isEqualTo("MEAL_VERSION_CONFLICT");
        }
        int applied = 0;
        for (MockHttpServletResponse response : responses.subList(0, patches)) {
            if (response.getStatus() == 200) {
                applied++;
            } else {
                assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(409);
                assertThat(
                                objectMapper
                                        .readTree(response.getContentAsString())
                                        .at("/error/code")
                                        .asText())
                        .isIn("MEAL_VERSION_CONFLICT", "MEAL_ALREADY_DELETED");
            }
        }
        assertThat(applied + (deleteWon ? 1 : 0)).isEqualTo(1);
        assertThat(isDeleted(mealId)).isEqualTo(deleteWon);
    }

    @Test
    void 낡은_버전으로_고치면_현재_상태를_담아_거절한다() throws Exception {
        long mealId = saveToday("떡볶이");
        mockMvc.perform(patchMeal(mealId, body("SNACK", "김밥")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].foodName").value("김밥"));
        long current = version(mealId);

        mockMvc.perform(patchMeal(mealId, body("SNACK", "라면"), current - 1))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("MEAL_VERSION_CONFLICT"))
                .andExpect(jsonPath("$.data.version").value((int) current))
                .andExpect(jsonPath("$.data.deleted").value(false))
                .andExpect(jsonPath("$.data.meal.items[0].foodName").value("김밥"));

        assertThat(foodNames(mealId)).containsExactly("김밥");
        assertThat(version(mealId)).isEqualTo(current);
    }

    @Test
    void If_Match가_없거나_형식이_틀리면_고치지_않는다() throws Exception {
        long mealId = saveToday("떡볶이");
        mockMvc.perform(
                        authorized(
                                patch("/api/v1/meals/" + mealId)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(body("SNACK", "김밥"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        mockMvc.perform(patchMeal(mealId, body("SNACK", "김밥"), "W/\"abc\""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        assertThat(foodNames(mealId)).containsExactly("떡볶이");
    }

    @Test
    void 따옴표_쓴_If_Match로_고친다() throws Exception {
        long mealId = saveToday("떡볶이");
        mockMvc.perform(patchMeal(mealId, body("SNACK", "김밥"), "\"" + version(mealId) + "\""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].foodName").value("김밥"));
    }

    // T22. 첫 시도가 커밋 직전에 경합으로 실패하면 이미 DB에 보낸 변경까지 롤백하고, 새 트랜잭션에서 다시 읽어 한 번만 적용한다
    @Test
    void 경합으로_실패한_시도는_롤백하고_다시_읽어_적용한다() throws Exception {
        long mealId = saveToday("떡볶이");
        AtomicBoolean first = new AtomicBoolean(true);
        doAnswer(
                        invocation -> {
                            Object found = callReal(invocation);
                            if (first.getAndSet(false)) {
                                failBeforeCommitAfterFlush();
                            }
                            return found;
                        })
                .when(mealRepository)
                .findOwnForUpdate(anyLong(), anyLong());

        mockMvc.perform(patchMeal(mealId, body("SNACK", "김밥")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].foodName").value("김밥"));

        verify(mealRepository, times(2)).findOwnForUpdate(mealId, MEMBER);
        // 롤백한 시도가 남았다면 version이 2다
        assertThat(version(mealId)).isEqualTo(1L);
        assertThat(mealType(mealId)).isEqualTo("SNACK");
        assertThat(foodNames(mealId)).containsExactly("김밥");
    }

    // T23. 경합 실패가 세 번 이어지면 500이 아니라 409 CONFLICT이고 아무것도 바뀌지 않는다
    @Test
    void 경합_실패가_이어지면_충돌로_알리고_아무것도_바꾸지_않는다() throws Exception {
        long mealId = saveToday("떡볶이");
        doThrow(new CannotAcquireLockException("테스트가 일으킨 잠금 대기 시간 초과"))
                .when(mealRepository)
                .findOwnForUpdate(anyLong(), anyLong());

        mockMvc.perform(patchMeal(mealId, body("SNACK", "김밥")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("CONFLICT"));
        mockMvc.perform(deleteMeal(mealId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("CONFLICT"));

        verify(mealRepository, times(6)).findOwnForUpdate(mealId, MEMBER);
        assertThat(version(mealId)).isZero();
        assertThat(isDeleted(mealId)).isFalse();
        assertThat(foodNames(mealId)).containsExactly("떡볶이");
    }

    /** 이 트랜잭션의 변경을 DB에 보낸 뒤 커밋 직전에 경합 예외를 낸다. 보낸 변경이 롤백되는지 보기 위해서다. */
    private void failBeforeCommitAfterFlush() {
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void beforeCommit(boolean readOnly) {
                        entityManager.flush();
                        throw new CannotAcquireLockException("테스트가 일으킨 커밋 직전 경합");
                    }
                });
    }

    private Object callReal(InvocationOnMock invocation) throws Throwable {
        return Mockito.mockingDetails(mealRepository)
                .getMockCreationSettings()
                .getDefaultAnswer()
                .answer(invocation);
    }

    private List<MockHttpServletResponse> runTogether(
            int count, IntFunction<MockHttpServletRequestBuilder> request) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(count);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<MockHttpServletResponse>> futures = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                MockHttpServletRequestBuilder builder = request.apply(i);
                futures.add(
                        pool.submit(
                                () -> {
                                    start.await();
                                    return mockMvc.perform(builder).andReturn().getResponse();
                                }));
            }
            start.countDown();
            List<MockHttpServletResponse> responses = new ArrayList<>();
            for (Future<MockHttpServletResponse> future : futures) {
                responses.add(future.get(30, TimeUnit.SECONDS));
            }
            return responses;
        } finally {
            pool.shutdownNow();
        }
    }

    private long saveToday(String foodName) {
        LocalDateTime eatenAt = now.toLocalDate().atStartOfDay();
        return mealRepository
                .save(
                        Meal.record(
                                UUID.randomUUID().toString(),
                                MEMBER,
                                1,
                                eatenAt,
                                MealType.LUNCH,
                                List.of(MealItem.unlisted(foodName)),
                                now))
                .getId();
    }

    private long version(long mealId) {
        return jdbc.queryForObject("select version from meal where id = ?", Long.class, mealId);
    }

    private String mealType(long mealId) {
        return jdbc.queryForObject("select meal_type from meal where id = ?", String.class, mealId);
    }

    private boolean isDeleted(long mealId) {
        return jdbc.queryForObject(
                        "select count(*) from meal where id = ? and deleted_at is not null",
                        Integer.class,
                        mealId)
                == 1;
    }

    private List<String> foodNames(long mealId) {
        return jdbc.queryForList(
                "select food_name from meal_item where meal_id = ? order by item_order",
                String.class,
                mealId);
    }

    private List<String> responseFoodNames(MockHttpServletResponse response) throws Exception {
        List<String> names = new ArrayList<>();
        for (JsonNode item :
                objectMapper.readTree(response.getContentAsString()).at("/data/items")) {
            names.add(item.get("foodName").asText());
        }
        return names;
    }

    private MockHttpServletRequestBuilder patchMeal(long mealId, String body) {
        return patchMeal(mealId, body, Long.toString(version(mealId)));
    }

    private MockHttpServletRequestBuilder patchMeal(
            long mealId, String body, long expectedVersion) {
        return patchMeal(mealId, body, Long.toString(expectedVersion));
    }

    private MockHttpServletRequestBuilder patchMeal(long mealId, String body, String ifMatch) {
        return authorized(
                patch("/api/v1/meals/" + mealId)
                        .header(HttpHeaders.IF_MATCH, ifMatch)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body));
    }

    private MockHttpServletRequestBuilder deleteMeal(long mealId) {
        return deleteMeal(mealId, version(mealId));
    }

    private MockHttpServletRequestBuilder deleteMeal(long mealId, long expectedVersion) {
        return authorized(
                delete("/api/v1/meals/" + mealId)
                        .header(HttpHeaders.IF_MATCH, Long.toString(expectedVersion)));
    }

    private MockHttpServletRequestBuilder authorized(MockHttpServletRequestBuilder request) {
        String token =
                jwtTokenService.createAccessToken(
                        new AuthenticatedMember(MEMBER, MemberRole.USER),
                        UUID.randomUUID().toString());
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }

    private String body(String mealType, String... foodNames) {
        String eatenAt =
                now.toLocalDate()
                        .atStartOfDay()
                        .atZone(SEOUL)
                        .toOffsetDateTime()
                        .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
        List<String> items = new ArrayList<>();
        for (String name : foodNames) {
            items.add("{\"foodName\":\"" + name + "\"}");
        }
        return "{\"eatenAt\":\""
                + eatenAt
                + "\",\"mealType\":\""
                + mealType
                + "\",\"items\":["
                + String.join(",", items)
                + "]}";
    }
}
