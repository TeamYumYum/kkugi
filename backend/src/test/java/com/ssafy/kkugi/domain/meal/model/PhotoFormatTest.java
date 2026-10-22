package com.ssafy.kkugi.domain.meal.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

// 플랜 T1. 형식은 클라이언트가 보낸 Content-Type이 아니라 앞 바이트로 판별한다.
class PhotoFormatTest {

    @Test
    void JPEG_PNG_WebP를_앞_바이트로_판별한다() {
        assertThat(PhotoFormat.detect(PhotoFixtures.jpeg())).contains(PhotoFormat.JPEG);
        assertThat(PhotoFormat.detect(PhotoFixtures.png())).contains(PhotoFormat.PNG);
        assertThat(PhotoFormat.detect(PhotoFixtures.webp())).contains(PhotoFormat.WEBP);
        assertThat(PhotoFormat.JPEG.getMediaType()).isEqualTo("image/jpeg");
        assertThat(PhotoFormat.PNG.getMediaType()).isEqualTo("image/png");
        assertThat(PhotoFormat.WEBP.getMediaType()).isEqualTo("image/webp");
    }

    @Test
    void 세_형식이_아니거나_짧으면_판별하지_않는다() {
        assertThat(PhotoFormat.detect(PhotoFixtures.gif())).isEmpty();
        assertThat(PhotoFormat.detect("<html></html>".getBytes(StandardCharsets.UTF_8))).isEmpty();
        assertThat(PhotoFormat.detect(new byte[] {(byte) 0xFF, (byte) 0xD8})).isEmpty();
        // RIFF로 시작해도 WEBP가 아니면(예: WAV) 판별하지 않는다
        byte[] wav = PhotoFixtures.webp();
        System.arraycopy(new byte[] {'W', 'A', 'V', 'E'}, 0, wav, 8, 4);
        assertThat(PhotoFormat.detect(wav)).isEmpty();
        assertThat(PhotoFormat.detect(new byte[0])).isEmpty();
        assertThat(PhotoFormat.detect(null)).isEmpty();
    }
}
