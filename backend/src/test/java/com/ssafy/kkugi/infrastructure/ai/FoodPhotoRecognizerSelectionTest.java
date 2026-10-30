package com.ssafy.kkugi.infrastructure.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.meal.application.FoodPhotoRecognizer;
import com.ssafy.kkugi.global.properties.FakeVisionProperties;
import com.ssafy.kkugi.global.properties.FakeVisionProperties.Mode;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

// 플랜 T5·T6. 설정에 따라 인식기 구현이 하나만 등록된다(S15P31E101-378).
class FoodPhotoRecognizerSelectionTest {

    private final ApplicationContextRunner runner =
            new ApplicationContextRunner()
                    .withUserConfiguration(
                            AiClientConfig.class,
                            VisionFoodPhotoRecognizer.class,
                            FakeFoodPhotoRecognizer.class);

    // T5
    @Test
    void defaultRegistersVisionOnly() {
        runner.run(
                context -> {
                    assertThat(context).hasSingleBean(FoodPhotoRecognizer.class);
                    assertThat(context.getBean(FoodPhotoRecognizer.class))
                            .isInstanceOf(VisionFoodPhotoRecognizer.class);
                });
    }

    // T6
    @Test
    void fakeEnabledRegistersFakeOnly() {
        runner.withPropertyValues("kkugi.ai.vision.fake.enabled=true")
                .run(
                        context -> {
                            assertThat(context).hasSingleBean(FoodPhotoRecognizer.class);
                            assertThat(context.getBean(FoodPhotoRecognizer.class))
                                    .isInstanceOf(FakeFoodPhotoRecognizer.class);
                        });
    }

    // T9
    @Test
    void bindsFakeSettings() {
        runner.withPropertyValues(
                        "kkugi.ai.vision.fake.enabled=true",
                        "kkugi.ai.vision.fake.mode=TIMEOUT",
                        "kkugi.ai.vision.fake.foods=쌀밥,라면",
                        "kkugi.ai.vision.fake.delay=10s")
                .run(
                        context ->
                                assertThat(context.getBean(FakeVisionProperties.class))
                                        .isEqualTo(
                                                new FakeVisionProperties(
                                                        true,
                                                        Mode.TIMEOUT,
                                                        List.of("쌀밥", "라면"),
                                                        Duration.ofSeconds(10))));
    }
}
