package com.ssafy.kkugi.domain.meal.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.YearMonth;
import java.util.UUID;
import org.junit.jupiter.api.Test;

// 플랜 T5. S3 객체 키 형식(S15P31E101-387).
class MealPhotoObjectKeyTest {

    private static final UUID ID = UUID.fromString("0b7e3c2a-5f1d-4c8e-9a6b-2d4f8e1c7a90");

    // T5
    @Test
    void keyHasNoMemberIdAndMatchesFormat() {
        YearMonth month = YearMonth.of(2026, 3);

        assertThat(MealPhotoObjectKey.generate(PhotoFormat.JPEG, month, ID))
                .isEqualTo("meal-photos/2026/03/0b7e3c2a-5f1d-4c8e-9a6b-2d4f8e1c7a90.jpeg");
        assertThat(MealPhotoObjectKey.generate(PhotoFormat.PNG, month, ID)).endsWith(".png");
        assertThat(MealPhotoObjectKey.generate(PhotoFormat.WEBP, month, ID)).endsWith(".webp");
        assertThat(MealPhotoObjectKey.generate(PhotoFormat.JPEG))
                .matches("meal-photos/\\d{4}/\\d{2}/[0-9a-f-]{36}\\.jpeg");
        assertThat(MealPhotoObjectKey.generate(PhotoFormat.JPEG))
                .isNotEqualTo(MealPhotoObjectKey.generate(PhotoFormat.JPEG));
        assertThat(MealPhoto.of(PhotoFixtures.jpeg()).getObjectKey()).startsWith("meal-photos/");
    }
}
