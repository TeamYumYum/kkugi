package com.ssafy.kkugi.domain.meal.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import org.junit.jupiter.api.Test;

// 플랜 T2. 업로드한 사진의 크기와 형식(D7). S15P31E101-328 T1~T4. 저장하기 전에 GPS를 지운다.
class MealPhotoTest {

    private static final byte[] EXIF = {'E', 'x', 'i', 'f', 0, 0};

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

    // S15P31E101-328 T1
    @Test
    void JPEG의_GPS를_지우고_회전_정보를_남긴다() {
        byte[] source = ExifFixtures.jpegWithGps();

        MealPhoto photo = MealPhoto.of(source);

        assertThat(photo.getFormat()).isEqualTo(PhotoFormat.JPEG);
        assertThat(photo.getContent()).isEqualTo(PhotoGpsRemover.remove(source, PhotoFormat.JPEG));
        assertThat(photo.getSizeBytes()).isEqualTo(photo.getContent().length);
        assertThat(ExifFixtures.hasGpsValue(photo.getContent())).isFalse();
        int tiff = ExifFixtures.indexOf(photo.getContent(), EXIF) + EXIF.length;
        assertThat(ExifFixtures.ifd0(photo.getContent(), tiff))
                .doesNotContainKey(ExifFixtures.GPS_INFO)
                .containsKey(ExifFixtures.ORIENTATION);
    }

    // S15P31E101-328 T2
    @Test
    void PNG와_WebP의_GPS를_지운다() {
        byte[] png = ExifFixtures.pngWithChunk("eXIf", ExifFixtures.tiff(false, true));
        byte[] webp =
                ExifFixtures.webp(
                        0x08, ExifFixtures.webpChunk("EXIF", ExifFixtures.tiff(true, true)));
        assertThat(ExifFixtures.hasGpsValue(png)).isTrue();
        assertThat(ExifFixtures.hasGpsValue(webp)).isTrue();

        assertThat(ExifFixtures.hasGpsValue(MealPhoto.of(png).getContent())).isFalse();
        assertThat(ExifFixtures.hasGpsValue(MealPhoto.of(webp).getContent())).isFalse();
    }

    // S15P31E101-328 T3
    @Test
    void GPS가_없는_사진은_올린_바이트_그대로다() {
        assertThat(MealPhoto.of(PhotoFixtures.jpeg()).getContent()).isEqualTo(PhotoFixtures.jpeg());
        assertThat(MealPhoto.of(PhotoFixtures.png()).getContent()).isEqualTo(PhotoFixtures.png());
        assertThat(MealPhoto.of(PhotoFixtures.webp()).getContent()).isEqualTo(PhotoFixtures.webp());
    }

    // S15P31E101-328 T4. GPS가 없다고 확인할 수 없으므로 받지 않는다
    @Test
    void 구조를_읽을_수_없는_사진은_UNSUPPORTED_MEDIA_TYPE이다() {
        assertError(PhotoFixtures.brokenJpeg(), ErrorCode.UNSUPPORTED_MEDIA_TYPE);
    }

    private static void assertError(byte[] content, ErrorCode expected) {
        assertThatThrownBy(() -> MealPhoto.of(content))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(expected);
    }
}
