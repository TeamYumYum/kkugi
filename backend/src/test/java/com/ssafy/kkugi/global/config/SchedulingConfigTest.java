package com.ssafy.kkugi.global.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

class SchedulingConfigTest {

    @Test
    void 결제_대사_하나가_오래_걸려도_복구는_기다리지_않는다() throws Exception {
        ThreadPoolTaskScheduler scheduler = new SchedulingConfig().paymentTaskScheduler();
        scheduler.initialize();
        CountDownLatch reconciling = new CountDownLatch(1);
        CountDownLatch finish = new CountDownLatch(1);
        CountDownLatch recovered = new CountDownLatch(1);
        try {
            scheduler.execute(
                    () -> {
                        reconciling.countDown();
                        await(finish);
                    });
            assertThat(reconciling.await(5, TimeUnit.SECONDS)).isTrue();

            scheduler.execute(recovered::countDown);

            assertThat(recovered.await(5, TimeUnit.SECONDS)).isTrue();
        } finally {
            finish.countDown();
            scheduler.shutdown();
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
