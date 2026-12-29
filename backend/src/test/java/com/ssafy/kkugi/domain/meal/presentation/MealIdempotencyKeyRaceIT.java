package com.ssafy.kkugi.domain.meal.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;

import com.ssafy.kkugi.domain.meal.application.MealIdempotencyService;
import com.ssafy.kkugi.domain.meal.model.Meal;
import com.ssafy.kkugi.domain.meal.model.MealIdempotencyKey;
import com.ssafy.kkugi.domain.meal.model.MealIdempotencyKeyRepository;
import com.ssafy.kkugi.domain.meal.model.MealItem;
import com.ssafy.kkugi.domain.meal.model.MealRepository;
import com.ssafy.kkugi.domain.meal.model.MealType;
import com.ssafy.kkugi.domain.meal.presentation.dto.request.MealChangeRequest;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import java.sql.DriverManager;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import tools.jackson.databind.json.JsonMapper;

/**
 * 같은 멱등 키의 요청 둘이 동시에 와서 둘 다 "키가 없다"고 읽었을 때, 늦은 쪽의 HTTP 응답을 MySQL 8.4에서 본다. 앞선 요청이 시작 줄을 넣고 커밋하기 전에
 * 늦은 요청을 보내 유일 키에서 기다리게 한다.
 *
 * <p>Docker가 필요하므로 기본 빌드에서 빼고 {@code ./gradlew mysqlTest}로 돌린다.
 */
@Tag("mysql")
@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(
        properties = {"spring.flyway.enabled=true", "spring.jpa.hibernate.ddl-auto=none"})
class MealIdempotencyKeyRaceIT {

    @Container @ServiceConnection
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4");

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final long MEMBER = 95_401L;

    @Autowired private MockMvc mockMvc;
    @Autowired private MealRepository meals;
    @Autowired private MealIdempotencyKeyRepository keys;
    @Autowired private JwtTokenService tokens;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private JsonMapper json;
    @Autowired private PlatformTransactionManager transactionManager;
    @MockitoBean private MemberOnboardingStatus onboardingStatus;

    private final ExecutorService threads = Executors.newFixedThreadPool(3);
    private final String key = "race-" + UUID.randomUUID();
    private LocalDateTime now;
    private long mealId;

    @BeforeEach
    void setUp() {
        given(onboardingStatus.isOnboarded(anyLong())).willReturn(true);
        now = LocalDateTime.now(SEOUL).truncatedTo(ChronoUnit.MICROS);
        mealId =
                new TransactionTemplate(transactionManager)
                        .execute(
                                status ->
                                        meals.save(
                                                        Meal.record(
                                                                UUID.randomUUID().toString(),
                                                                MEMBER,
                                                                1,
                                                                now.toLocalDate().atStartOfDay(),
                                                                MealType.LUNCH,
                                                                List.of(MealItem.unlisted("떡볶이")),
                                                                now))
                                                .getId());
    }

    @AfterEach
    void cleanUp() {
        threads.shutdownNow();
        jdbc.update("delete from meal_item");
        jdbc.update("delete from meal");
        jdbc.update("delete from meal_idempotency_key");
    }

    @Test
    void 같은_키의_수정이_겹치면_늦은_쪽은_처리_중_409를_받고_다시_보내면_적용된다() throws Exception {
        MockHttpServletResponse late = sendWhileAnotherStarts(change("김밥"), fingerprintOf("김밥"));

        assertThat(late.getContentAsString()).contains("IDEMPOTENCY_KEY_IN_PROGRESS");
        assertThat(late.getStatus()).isEqualTo(409);
        assertThat(version()).isZero();

        // 앞선 요청이 실패해 시작 줄을 지웠다. 같은 키로 다시 보내면 적용된다
        jdbc.update("delete from meal_idempotency_key");
        assertThat(send(change("김밥")).getStatus()).isEqualTo(200);
        assertThat(version()).isEqualTo(1L);
    }

    @Test
    void 같은_키의_다른_본문이_겹치면_늦은_쪽은_키_충돌_409를_받는다() throws Exception {
        MockHttpServletResponse late = sendWhileAnotherStarts(change("김밥"), "0".repeat(64));

        assertThat(late.getContentAsString()).contains("IDEMPOTENCY_KEY_CONFLICT");
        assertThat(late.getStatus()).isEqualTo(409);
        assertThat(version()).isZero();
    }

    @Test
    void 같은_키의_삭제가_겹치면_늦은_쪽은_처리_중_409를_받는다() throws Exception {
        MockHttpServletRequestBuilder request =
                authorized(
                        delete("/api/v1/meals/" + mealId)
                                .header(HttpHeaders.IF_MATCH, "0")
                                .header("Idempotency-Key", key));

        MockHttpServletResponse late = sendWhileAnotherStarts(request, fingerprint("DELETE", ""));

        assertThat(late.getContentAsString()).contains("IDEMPOTENCY_KEY_IN_PROGRESS");
        assertThat(late.getStatus()).isEqualTo(409);
        assertThat(version()).isZero();
    }

    @Test
    void 보관_기간이_지난_키를_다시_쓰면_새_요청으로_적용된다() throws Exception {
        assertThat(send(change("김밥")).getStatus()).isEqualTo(200);
        jdbc.update("update meal_idempotency_key set expires_at = ?", now.minusHours(1));

        MockHttpServletResponse again = send(change("라면", "1"));

        assertThat(again.getContentAsString()).contains("라면");
        assertThat(again.getStatus()).isEqualTo(200);
        assertThat(version()).isEqualTo(2L);
    }

    @Test
    void 보관_기간이_지난_키를_동시에_다시_쓰면_한_번만_적용되고_500이_없다() throws Exception {
        for (int round = 0; round < 20; round++) {
            jdbc.update("delete from meal_idempotency_key");
            keys.save(MealIdempotencyKey.start(MEMBER, key, "0".repeat(64), now.minusDays(2)));
            long before = version();
            // 내용이 같으면 버전이 오르지 않으므로 회차마다 다른 음식을 보낸다
            String food = "라면" + round;
            CyclicBarrier together = new CyclicBarrier(3);
            List<Future<MockHttpServletResponse>> sent = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                sent.add(
                        threads.submit(
                                () -> {
                                    together.await(10, TimeUnit.SECONDS);
                                    return send(change(food, Long.toString(before)));
                                }));
            }

            int succeeded = 0;
            for (Future<MockHttpServletResponse> response : sent) {
                MockHttpServletResponse one = response.get(20, TimeUnit.SECONDS);
                if (one.getStatus() == 200) {
                    succeeded++;
                } else {
                    // 버전 충돌 409면 두 요청이 함께 쓰기를 맡은 것이다
                    assertThat(one.getContentAsString()).contains("IDEMPOTENCY_KEY_IN_PROGRESS");
                    assertThat(one.getStatus()).isEqualTo(409);
                }
            }

            // 늦은 쪽은 앞 요청이 이미 끝났으면 저장된 200 응답을 받는다
            assertThat(succeeded).isPositive();
            assertThat(version()).isEqualTo(before + 1);
        }
    }

    /** 앞선 요청의 시작 줄을 커밋하지 않은 채로 두고 늦은 요청을 보낸다. 늦은 요청이 유일 키에서 기다리면 커밋한다. */
    private MockHttpServletResponse sendWhileAnotherStarts(
            MockHttpServletRequestBuilder request, String fingerprint) throws Exception {
        CompletableFuture<MockHttpServletResponse> late =
                new TransactionTemplate(transactionManager)
                        .execute(
                                status -> {
                                    keys.save(
                                            MealIdempotencyKey.start(
                                                    MEMBER, key, fingerprint, now));
                                    CompletableFuture<MockHttpServletResponse> sent =
                                            CompletableFuture.supplyAsync(
                                                    () -> send(request), threads);
                                    await().atMost(Duration.ofSeconds(8))
                                            .until(() -> sent.isDone() || someoneWaitsForLock());
                                    assertThat(sent).as("늦은 요청이 겹치지 않았다").isNotDone();
                                    return sent;
                                });
        return late.get(10, TimeUnit.SECONDS);
    }

    private MockHttpServletResponse send(MockHttpServletRequestBuilder request) {
        try {
            return mockMvc.perform(request).andReturn().getResponse();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private MockHttpServletRequestBuilder change(String food) {
        return change(food, "0");
    }

    private MockHttpServletRequestBuilder change(String food, String version) {
        return authorized(
                patch("/api/v1/meals/" + mealId)
                        .header(HttpHeaders.IF_MATCH, version)
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(food)));
    }

    private String body(String food) {
        return "{\"eatenAt\":\"%s\",\"mealType\":\"LUNCH\",\"items\":[{\"foodName\":\"%s\"}]}"
                .formatted(eatenAt(), food);
    }

    /** 컨트롤러가 만드는 것과 같은 요청 지문. */
    private String fingerprintOf(String food) {
        MealChangeRequest request = json.readValue(body(food), MealChangeRequest.class);
        return fingerprint(
                "PATCH", request.eatenAt() + "|" + request.mealType() + "|" + request.items());
    }

    private String fingerprint(String method, String body) {
        return MealIdempotencyService.fingerprint(method, Long.toString(mealId), "0", body);
    }

    private MockHttpServletRequestBuilder authorized(MockHttpServletRequestBuilder request) {
        String token =
                tokens.createAccessToken(
                        new AuthenticatedMember(MEMBER, MemberRole.USER),
                        UUID.randomUUID().toString());
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }

    private String eatenAt() {
        return now.toLocalDate().atStartOfDay(SEOUL).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }

    private static boolean someoneWaitsForLock() throws Exception {
        try (var root =
                        DriverManager.getConnection(
                                MYSQL.getJdbcUrl(), "root", MYSQL.getPassword());
                var rows =
                        root.createStatement()
                                .executeQuery(
                                        "select count(*) from information_schema.innodb_trx"
                                                + " where trx_state = 'LOCK WAIT'")) {
            rows.next();
            return rows.getInt(1) > 0;
        }
    }

    private long version() {
        return jdbc.queryForObject("select version from meal where id = ?", Long.class, mealId);
    }
}
