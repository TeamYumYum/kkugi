package com.ssafy.kkugi.domain.meal.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import org.junit.jupiter.api.Test;

// 플랜 T2. 업로드한 사진의 크기와 형식(D7).
class MealPhotoTest {

    @Test
    void 사진의_형식과_크기를_기록한다() {
        MealPhoto photo = MealPhoto.of(PhotoFixtures.png());

        assertThat(photo.getFormat()).isEqualTo(PhotoFormat.PNG);
        assertThat(photo.getSizeBytes()).isEqualTo(64);
        assertThat(photo.getContent()).isEqualTo(PhotoFixtures.png());
    }

    @Test
    void 정확히_10MiB까지_받는다() {
        MealPhoto photo = MealPhoto.of(PhotoFixtures.jpeg(MealPhoto.MAX_BYTES));

        assertThat(photo.getSizeBytes()).isEqualTo(10 * 1024 * 1024);
    }

    @Test
    void 크기가_10MiB를_넘으면_CONTENT_TOO_LARGE다() {
        assertError(PhotoFixtures.jpeg(MealPhoto.MAX_BYTES + 1), ErrorCode.CONTENT_TOO_LARGE);
    }

    @Test
    void 비어_있으면_INVALID_INPUT이다() {
        assertError(new byte[0], ErrorCode.INVALID_INPUT);
        assertError(null, ErrorCode.INVALID_INPUT);
    }

    @Test
    void JPEG_PNG_WebP가_아니면_UNSUPPORTED_MEDIA_TYPE이다() {
        assertError(PhotoFixtures.gif(), ErrorCode.UNSUPPORTED_MEDIA_TYPE);
    }

    private static void assertError(byte[] content, ErrorCode expected) {
        assertThatThrownBy(() -> MealPhoto.of(content))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(expected);
    }
}
