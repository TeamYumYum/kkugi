package com.ssafy.kkugi.domain.growth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;

import java.sql.Connection;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** MySQL 8.4의 consistent snapshot 검증. H2의 RR phantom 동작을 운영 DB 보장으로 대체하지 않는다. */
@EnabledIfEnvironmentVariable(named = "KKUGI_GROWTH_QUERY_MYSQL", matches = "true")
class GrowthQueryConcurrencyTest extends GrowthIntegrationTestSupport {

    @Autowired private GrowthQueryService queries;
    @Autowired private DataSource dataSource;
    @MockitoBean private GrowthToday today;

    @DynamicPropertySource
    static void isolatedDatabaseOnly(DynamicPropertyRegistry registry) {
        String url = System.getenv("SPRING_DATASOURCE_URL");
        String dedicated = "jdbc:mysql://127.0.0.1:13399/growth299_snapshot";
        if (url == null || !(url.equals(dedicated) || url.startsWith(dedicated + "?"))) {
            throw new IllegalStateException(
                    "T20 requires the dedicated growth299_snapshot database on 127.0.0.1:13399");
        }
        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "create-drop");
        registry.add("spring.flyway.enabled", () -> "false");
    }

    @BeforeEach
    void fixedToday() throws Exception {
        try (var connection = dataSource.getConnection()) {
            assertThat(connection.getMetaData().getDatabaseProductName()).isEqualTo("MySQL");
            assertThat(connection.getMetaData().getDatabaseProductVersion()).startsWith("8.4.");
            assertThat(connection.getCatalog()).isEqualTo("growth299_snapshot");
        }
        given(today.get()).willReturn(d(10, 3));
    }

    @Test
    void judgmentCommitCannotMixNewBadgeWithOldStreak() throws Exception {
        startWithDiet(1L, 1, 2);

        var old = queryWhile(() -> service.applyDailyResult(1L, d(10, 3), true));

        assertThat(old.diet().getCurrent()).isEqualTo(2);
        assertThat(old.path().days().getLast().dietAchieved()).isNull();
        assertThat(old.badges()).allSatisfy(b -> assertThat(b.earnedAt()).isNull());
        var next = queries.summary(1L);
        assertThat(next.diet().getCurrent()).isEqualTo(3);
        assertThat(next.path().days().getLast().dietAchieved()).isTrue();
        assertThat(next.badges().getFirst().earnedAt()).isNotNull();
    }

    @Test
    void eraseCommitCannotProduceHalfDeletedResponseOrRecreateData() throws Exception {
        startWithDiet(1L, 1, 2, 3);

        var old = queryWhile(() -> service.erase(1L));

        assertThat(old.started()).isTrue();
        assertThat(old.diet().getCurrent()).isEqualTo(3);
        assertThat(old.path().days().getLast().dietAchieved()).isTrue();
        assertThat(old.badges().getFirst().earnedAt()).isNotNull();
        var next = queries.summary(1L);
        assertThat(next.started()).isFalse();
        assertThat(next.path().days()).isEmpty();
        assertThat(next.badges()).allSatisfy(b -> assertThat(b.earnedAt()).isNull());
        assertThat(growthRecordRepository.existsByMemberId(1L)).isFalse();
        assertThat(memberBadgeRepository.findAllByMemberIdOrderByIdAsc(1L)).isEmpty();
    }

    private GrowthSummary queryWhile(Runnable write) throws Exception {
        CountDownLatch readSnapshot = new CountDownLatch(1);
        CountDownLatch writerDone = new CountDownLatch(1);
        AtomicReference<Thread> reader = new AtomicReference<>();
        doAnswer(
                        invocation -> {
                            var value = callReal(growthRecordRepository, invocation);
                            if (Thread.currentThread() == reader.get()) {
                                assertThat(
                                                TransactionSynchronizationManager
                                                        .isActualTransactionActive())
                                        .isTrue();
                                assertThat(
                                                TransactionSynchronizationManager
                                                        .isCurrentTransactionReadOnly())
                                        .isTrue();
                                assertThat(
                                                DataSourceUtils.getConnection(dataSource)
                                                        .getTransactionIsolation())
                                        .isEqualTo(Connection.TRANSACTION_REPEATABLE_READ);
                                readSnapshot.countDown();
                                if (!writerDone.await(10, TimeUnit.SECONDS)) {
                                    throw new IllegalStateException("writer did not finish");
                                }
                            }
                            return value;
                        })
                .when(growthRecordRepository)
                .findByMemberId(1L);
        try (var executor = Executors.newSingleThreadExecutor()) {
            var future =
                    executor.submit(
                            () -> {
                                reader.set(Thread.currentThread());
                                return queries.summary(1L);
                            });
            try {
                assertThat(readSnapshot.await(10, TimeUnit.SECONDS)).isTrue();
                write.run();
            } finally {
                writerDone.countDown();
            }
            return future.get(15, TimeUnit.SECONDS);
        }
    }
}
