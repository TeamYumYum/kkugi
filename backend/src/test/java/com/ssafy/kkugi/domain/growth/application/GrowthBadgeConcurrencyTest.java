package com.ssafy.kkugi.domain.growth.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class GrowthBadgeConcurrencyTest extends GrowthIntegrationTestSupport {
    // T11
    @Test
    void parallelDailyResults() throws Exception {
        startWithDiet(1L, 1, 2);
        var barrier = new CyclicBarrier(3);
        try (var pool = Executors.newFixedThreadPool(3)) {
            var futures = new java.util.ArrayList<Future<?>>();
            for (int day : List.of(3, 4, 3))
                futures.add(
                        pool.submit(
                                () -> {
                                    try {
                                        barrier.await(10, TimeUnit.SECONDS);
                                    } catch (Exception e) {
                                        throw new RuntimeException(e);
                                    }
                                    service.applyDailyResult(1L, d(10, day), true);
                                }));
            for (var f : futures) f.get(30, TimeUnit.SECONDS);
        }
        assertThat(dietDays(1L)).isEqualTo(4);
        assertThat(dailyJudgmentRepository.findAllByMemberIdOrderByGoalDateAsc(1L)).hasSize(4);
        assertThat(memberBadgeRepository.findAllByMemberIdOrderByIdAsc(1L)).hasSize(1);
    }
}
