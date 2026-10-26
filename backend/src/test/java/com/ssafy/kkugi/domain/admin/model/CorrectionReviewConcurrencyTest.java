package com.ssafy.kkugi.domain.admin.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

// 플랜 S15P31E101-203 T8. 두 관리자가 같은 쌍을 동시에 검수해도 유일 키로 한 건만 저장된다.
// 두 트랜잭션이 같은 시점에 출발하도록 맞춘다. 테스트를 트랜잭션으로 감싸지 않으므로 만든 행은 끝나고 지운다.
// 저장소는 삭제를 열지 않으므로(Q-ADMIN-05) 정리와 행 수 확인은 SQL로 한다.
@SpringBootTest
class CorrectionReviewConcurrencyTest {

    private static final long PHOTO_RECOGNITION_ID = 960_001L;

    @Autowired private CorrectionReviewRepository repository;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private JdbcTemplate jdbcTemplate;

    @AfterEach
    void cleanUp() {
        jdbcTemplate.update(
                "DELETE FROM correction_review WHERE photo_recognition_id = ?",
                PHOTO_RECOGNITION_ID);
    }

    @Test
    void 두_검수가_동시에_들어오면_한_건만_저장된다() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            List<Future<Boolean>> results =
                    List.of(
                            executor.submit(
                                    save(start, CorrectionReview.approve(PHOTO_RECOGNITION_ID, 3))),
                            executor.submit(
                                    save(
                                            start,
                                            CorrectionReview.reject(
                                                    PHOTO_RECOGNITION_ID,
                                                    4,
                                                    RejectReason.WRONG_VALUE))));
            start.countDown();

            int saved = 0;
            for (Future<Boolean> result : results) {
                if (result.get(10, TimeUnit.SECONDS)) {
                    saved++;
                }
            }

            assertThat(saved).isEqualTo(1);
            assertThat(
                            jdbcTemplate.queryForObject(
                                    "SELECT COUNT(*) FROM correction_review"
                                            + " WHERE photo_recognition_id = ?",
                                    Long.class,
                                    PHOTO_RECOGNITION_ID))
                    .isEqualTo(1L);
        } finally {
            executor.shutdownNow();
        }
    }

    /** 저장에 성공하면 true, 유일 키에 막히면 false. 다른 실패는 그대로 던진다. */
    private Callable<Boolean> save(CountDownLatch start, CorrectionReview review) {
        return () -> {
            start.await();
            try {
                transactionTemplate.executeWithoutResult(status -> repository.saveAndFlush(review));
                return true;
            } catch (DataIntegrityViolationException e) {
                return false;
            }
        };
    }
}
