package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.ssafy.kkugi.global.properties.LastMealConfig;
import com.ssafy.kkugi.global.properties.LastMealProperties;
import java.time.LocalTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class LastMealSchedulerTest {
    private final LastMealBatch batch = mock(LastMealBatch.class);
    private final ApplicationContextRunner runner =
            new ApplicationContextRunner()
                    .withUserConfiguration(LastMealConfig.class, LastMealScheduler.class)
                    .withBean(LastMealBatch.class, () -> batch);

    @Test
    void enabledByDefault() {
        runner.run(
                context -> {
                    assertThat(context).hasSingleBean(LastMealScheduler.class);
                    context.getBean(LastMealScheduler.class).everyMinute();
                    verify(batch).run();
                });
    }

    @Test
    void disabledBatchKeepsPropertiesAndDirectExecution() {
        runner.withPropertyValues(
                        "kkugi.coaching.last-meal.batch-enabled=false",
                        "kkugi.coaching.last-meal.start-time=10:00")
                .run(
                        context -> {
                            assertThat(context)
                                    .doesNotHaveBean(LastMealScheduler.class)
                                    .hasSingleBean(LastMealProperties.class);
                            assertThat(context.getBean(LastMealProperties.class).startTime())
                                    .isEqualTo(LocalTime.of(10, 0));
                            context.getBean(LastMealBatch.class).run();
                            verify(batch).run();
                        });
    }

    @Test
    void failureLogsStackTrace(CapturedOutput output) {
        doThrow(new IllegalStateException("scheduler test failure")).when(batch).run();
        new LastMealScheduler(batch).everyMinute();
        assertThat(output)
                .contains(
                        "IllegalStateException", "scheduler test failure", "failureLogsStackTrace");
    }
}
