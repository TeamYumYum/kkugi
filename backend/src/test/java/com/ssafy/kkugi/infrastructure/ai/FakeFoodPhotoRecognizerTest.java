package com.ssafy.kkugi.infrastructure.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.domain.meal.application.FoodPhotoRecognizer.Failed;
import com.ssafy.kkugi.domain.meal.application.FoodPhotoRecognizer.Recognized;
import com.ssafy.kkugi.domain.meal.application.FoodPhotoRecognizer.RecognizedFood;
import com.ssafy.kkugi.domain.meal.application.FoodPhotoRecognizer.Result;
import com.ssafy.kkugi.domain.meal.model.PhotoFormat;
import com.ssafy.kkugi.domain.meal.model.RecognitionFailure;
import com.ssafy.kkugi.global.properties.FakeVisionProperties;
import com.ssafy.kkugi.global.properties.FakeVisionProperties.Mode;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

// 플랜 T1~T4. 로컬 개발용 가짜 인식기의 결과와 설정 검증(S15P31E101-378).
class FakeFoodPhotoRecognizerTest {

    private static final byte[] PHOTO = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1};
    private static final List<String> FOODS = List.of("김치찌개", "비빔밥", "된장찌개");

    // T1
    @Test
    void recognizedReturnsConfiguredFoodsByRank() {
        Result result = recognizer(Mode.RECOGNIZED, FOODS).recognize(PHOTO, PhotoFormat.JPEG);

        assertThat(result).isInstanceOf(Recognized.class);
        Recognized recognized = (Recognized) result;
        assertThat(recognized.modelName()).isEqualTo("local-fake");
        assertThat(recognized.modelVersion()).isEqualTo("0");
        assertThat(recognized.modelStage()).isNull();
        assertThat(recognized.regions()).hasSize(1);
        assertThat(recognized.regions().getFirst().regionNo()).isEqualTo(1);
        assertThat(recognized.regions().getFirst().box()).isNull();
        assertThat(recognized.regions().getFirst().foods())
                .extracting(RecognizedFood::rank)
                .containsExactly(1, 2, 3);
        assertThat(recognized.regions().getFirst().foods())
                .extracting(RecognizedFood::name)
                .containsExactlyElementsOf(FOODS);
        assertThat(recognized.regions().getFirst().foods().get(0).confidence())
                .isGreaterThan(recognized.regions().getFirst().foods().get(1).confidence());
        assertThat(recognized.regions().getFirst().foods().get(1).confidence())
                .isGreaterThan(recognized.regions().getFirst().foods().get(2).confidence());
    }

    // S15P31E101-661 D22
    @Test
    void twoRegionsReturnBoxesAndKeepWholePhotoByDefault() {
        Recognized wholePhoto =
                (Recognized) recognizer(Mode.RECOGNIZED, FOODS).recognize(PHOTO, PhotoFormat.JPEG);
        assertThat(wholePhoto.regions()).hasSize(1);
        assertThat(wholePhoto.regions().getFirst().box()).isNull();

        FakeFoodPhotoRecognizer two =
                new FakeFoodPhotoRecognizer(
                        new FakeVisionProperties(true, Mode.RECOGNIZED, FOODS, 2, Duration.ZERO));
        Recognized recognized = (Recognized) two.recognize(PHOTO, PhotoFormat.JPEG);

        assertThat(recognized.regions()).hasSize(2);
        assertThat(recognized.regions()).allSatisfy(region -> assertThat(region.box()).isNotNull());
        assertThat(recognized.regions().get(1).regionNo()).isEqualTo(2);
        assertThat(recognized.regions().get(1).foods().getFirst().name()).isEqualTo("비빔밥");
        assertThatThrownBy(
                        () ->
                                new FakeFoodPhotoRecognizer(
                                        new FakeVisionProperties(
                                                true, Mode.RECOGNIZED, FOODS, 7, Duration.ZERO)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // T2
    @Test
    void failedModeReturnsUnavailable() {
        Result result = recognizer(Mode.FAILED, FOODS).recognize(PHOTO, PhotoFormat.JPEG);

        assertThat(result).isEqualTo(new Failed(RecognitionFailure.UNAVAILABLE));
    }

    // T3
    @Test
    void timeoutModeReturnsTimeout() {
        Result result = recognizer(Mode.TIMEOUT, FOODS).recognize(PHOTO, PhotoFormat.JPEG);

        assertThat(result).isEqualTo(new Failed(RecognitionFailure.TIMEOUT));
    }

    // T4
    @Test
    void rejectsInvalidFoods() {
        assertThatThrownBy(() -> recognizer(Mode.RECOGNIZED, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> recognizer(Mode.RECOGNIZED, List.of("쌀밥", "라면", "비빔밥", "떡볶이")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> recognizer(Mode.RECOGNIZED, List.of("쌀밥", "쌀밥")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> recognizer(Mode.RECOGNIZED, Arrays.asList("쌀밥", " ")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> recognizer(Mode.RECOGNIZED, Arrays.asList("쌀밥", null)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> recognizer(Mode.RECOGNIZED, List.of("가".repeat(51))))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(recognizer(Mode.RECOGNIZED, List.of("가".repeat(50)))).isNotNull();
    }

    // T8
    @Test
    void delayWaitsBeforeResponding() {
        Duration delay = Duration.ofMillis(200);
        FakeFoodPhotoRecognizer recognizer =
                new FakeFoodPhotoRecognizer(
                        new FakeVisionProperties(true, Mode.TIMEOUT, FOODS, delay));

        long started = System.nanoTime();
        Result result = recognizer.recognize(PHOTO, PhotoFormat.JPEG);

        assertThat(Duration.ofNanos(System.nanoTime() - started)).isGreaterThanOrEqualTo(delay);
        assertThat(result).isEqualTo(new Failed(RecognitionFailure.TIMEOUT));
    }

    private static FakeFoodPhotoRecognizer recognizer(Mode mode, List<String> foods) {
        return new FakeFoodPhotoRecognizer(
                new FakeVisionProperties(true, mode, foods, Duration.ZERO));
    }
}
