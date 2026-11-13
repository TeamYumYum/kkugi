package com.ssafy.kkugi.infrastructure.ai;

import com.ssafy.kkugi.domain.meal.application.FoodPhotoRecognizer;
import com.ssafy.kkugi.domain.meal.model.MealPhotoRecognition;
import com.ssafy.kkugi.domain.meal.model.PhotoFormat;
import com.ssafy.kkugi.domain.meal.model.RecognitionFailure;
import com.ssafy.kkugi.global.properties.FakeVisionProperties;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 로컬 개발용 가짜 사진 인식기. {@code kkugi.ai.vision.fake.enabled=true}일 때만 {@link VisionFoodPhotoRecognizer}
 * 대신 등록된다. 사진 내용과 상관없이 설정한 결과를 돌려준다.
 *
 * <p>모델 이름을 {@value #MODEL_NAME}로 남겨 가짜로 만든 인식 기록을 실제 기록과 구분한다. 설정이 잘못되면 조용히 실패 결과로 바꾸지 않고 기동을 멈춘다.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "kkugi.ai.vision.fake.enabled", havingValue = "true")
public class FakeFoodPhotoRecognizer implements FoodPhotoRecognizer {

    static final String MODEL_NAME = "local-fake";
    static final String MODEL_VERSION = "0";

    /** 순위별 확률. 실제 응답처럼 내림차순이다. */
    private static final List<BigDecimal> CONFIDENCES =
            List.of(new BigDecimal("0.9000"), new BigDecimal("0.0600"), new BigDecimal("0.0400"));

    /** 후보 음식 이름 상한. 사진 인식 후보가 받는 이름 길이({@code MealItem.NAME_MAX_LENGTH})와 같다. */
    static final int MAX_NAME_LENGTH = 50;

    static final int MAX_REGIONS = MealPhotoRecognition.MAX_REGIONS;

    private final FakeVisionProperties properties;

    public FakeFoodPhotoRecognizer(FakeVisionProperties properties) {
        if (properties.mode() == FakeVisionProperties.Mode.RECOGNIZED) {
            validateFoods(properties.foods());
            validateRegions(properties.regions());
        }
        this.properties = properties;
        log.warn(
                "가짜 사진 인식기를 쓴다. FastAPI를 부르지 않는다. mode={}, foods={}",
                properties.mode(),
                properties.foods());
    }

    @Override
    public Result recognize(byte[] photo, PhotoFormat format) {
        waitDelay();
        return switch (properties.mode()) {
            case RECOGNIZED -> recognized();
            case FAILED -> new Failed(RecognitionFailure.UNAVAILABLE);
            case TIMEOUT -> new Failed(RecognitionFailure.TIMEOUT);
        };
    }

    private Recognized recognized() {
        if (properties.regions() == 1) {
            return new Recognized(
                    MODEL_NAME,
                    MODEL_VERSION,
                    null,
                    List.of(RecognizedRegion.wholePhoto(foodsFrom(0))));
        }
        List<RecognizedRegion> regions = new ArrayList<>();
        for (int i = 0; i < properties.regions(); i++) {
            regions.add(new RecognizedRegion(i + 1, boxOf(i), foodsFrom(i)));
        }
        return new Recognized(MODEL_NAME, MODEL_VERSION, null, regions);
    }

    /** 영역마다 같은 음식 목록을 {@code shift}칸 돌려 서로 다른 후보를 만든다. */
    private List<RecognizedFood> foodsFrom(int shift) {
        List<String> names = properties.foods();
        List<RecognizedFood> foods = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) {
            int rank = i + 1;
            foods.add(
                    new RecognizedFood(
                            rank,
                            "fake-" + rank,
                            names.get((i + shift) % names.size()),
                            CONFIDENCES.get(i)));
        }
        return foods;
    }

    /** 3열 격자에 겹치지 않게 놓은 상자. */
    private static Box boxOf(int index) {
        BigDecimal x =
                new BigDecimal("0.05")
                        .add(new BigDecimal("0.3").multiply(BigDecimal.valueOf(index % 3)));
        BigDecimal y =
                new BigDecimal("0.05")
                        .add(new BigDecimal("0.45").multiply(BigDecimal.valueOf(index / 3)));
        return new Box(x, y, new BigDecimal("0.25"), new BigDecimal("0.4"));
    }

    private void waitDelay() {
        if (properties.delay().isZero()) {
            return;
        }
        try {
            Thread.sleep(properties.delay());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void validateRegions(int regions) {
        if (regions < 1 || regions > MAX_REGIONS) {
            throw new IllegalArgumentException(
                    "kkugi.ai.vision.fake.regions는 1~" + MAX_REGIONS + "이어야 한다: " + regions);
        }
    }

    private static void validateFoods(List<String> foods) {
        if (foods == null || foods.isEmpty() || foods.size() > CONFIDENCES.size()) {
            throw new IllegalArgumentException(
                    "kkugi.ai.vision.fake.foods는 1~" + CONFIDENCES.size() + "개여야 한다: " + foods);
        }
        if (foods.stream().anyMatch(name -> name == null || name.isBlank())) {
            throw new IllegalArgumentException("kkugi.ai.vision.fake.foods에 빈 이름이 있다: " + foods);
        }
        if (foods.stream().anyMatch(name -> name.length() > MAX_NAME_LENGTH)) {
            throw new IllegalArgumentException(
                    "kkugi.ai.vision.fake.foods의 이름은 " + MAX_NAME_LENGTH + "자 이하여야 한다: " + foods);
        }
        if (new HashSet<>(foods).size() != foods.size()) {
            throw new IllegalArgumentException("kkugi.ai.vision.fake.foods에 같은 이름이 있다: " + foods);
        }
    }
}
