package com.ssafy.kkugi.domain.meal.model;

import static com.ssafy.kkugi.domain.meal.model.ExifFixtures.GPS_INFO;
import static com.ssafy.kkugi.domain.meal.model.ExifFixtures.MAKE;
import static com.ssafy.kkugi.domain.meal.model.ExifFixtures.ORIENTATION;
import static com.ssafy.kkugi.domain.meal.model.ExifFixtures.SENSITIVITY_TYPE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Map;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

// 플랜 T13~T20. 관리자 사진의 GPS 제거(플랜 D11·D12, meal.md 6장).
class PhotoGpsRemoverTest {

    private static final byte[] EXIF = {'E', 'x', 'i', 'f', 0, 0};

    // T13·T14
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void JPEG는_GPS만_지우고_회전_정보와_길이와_EXIF_밖_바이트를_지킨다(boolean littleEndian) throws IOException {
        byte[] source = ExifFixtures.jpegWithExif(ExifFixtures.tiff(littleEndian, true));
        byte[] before = source.clone();
        int tiff = ExifFixtures.indexOf(source, EXIF) + EXIF.length;
        int exifEnd = tiff + ExifFixtures.tiff(littleEndian, true).length;

        byte[] result = PhotoGpsRemover.remove(source, PhotoFormat.JPEG);

        assertThat(source).isEqualTo(before);
        assertThat(result).hasSameSizeAs(source);
        assertThat(Arrays.copyOfRange(result, 0, tiff))
                .isEqualTo(Arrays.copyOfRange(source, 0, tiff));
        assertThat(Arrays.copyOfRange(result, exifEnd, result.length))
                .isEqualTo(Arrays.copyOfRange(source, exifEnd, source.length));
        assertGpsRemoved(result, tiff);
        assertThat(ImageIO.read(new ByteArrayInputStream(result))).isNotNull();
    }

    // T15
    @Test
    void PNG의_eXIf_청크는_GPS를_지우고_CRC를_다시_계산한다() throws IOException {
        byte[] source = ExifFixtures.pngWithChunk("eXIf", ExifFixtures.tiff(false, true));

        byte[] result = PhotoGpsRemover.remove(source, PhotoFormat.PNG);

        assertThat(result).hasSameSizeAs(source);
        assertThat(ExifFixtures.pngCrcValid(result)).isTrue();
        assertGpsRemoved(result, ExifFixtures.indexOf(result, "eXIf".getBytes()) + 4);
        assertThat(ImageIO.read(new ByteArrayInputStream(result))).isNotNull();
    }

    // T16. 앞에 "Exif\0\0"를 붙인 EXIF 청크도 처리한다
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void WebP의_EXIF_청크는_GPS를_지우고_RIFF_크기를_그대로_둔다(boolean exifPrefix) {
        byte[] tiff = ExifFixtures.tiff(true, true);
        byte[] data = exifPrefix ? ExifFixtures.concat(EXIF, tiff) : tiff;
        byte[] source = ExifFixtures.webp(0x08, ExifFixtures.webpChunk("EXIF", data));

        byte[] result = PhotoGpsRemover.remove(source, PhotoFormat.WEBP);

        assertThat(result).hasSameSizeAs(source);
        assertThat(ExifFixtures.webpChunks(result)).isEqualTo("VP8X|VP8L|EXIF|");
        int tiffStart = ExifFixtures.indexOf(result, "EXIF".getBytes()) + 8;
        assertGpsRemoved(result, exifPrefix ? tiffStart + EXIF.length : tiffStart);
        assertThat(result[20] & 0x08).isEqualTo(0x08);
    }

    // T17
    @Test
    void GPS가_없으면_바이트가_같다() {
        byte[][] noGps = {
            ExifFixtures.jpegWithExif(ExifFixtures.tiff(true, false)),
            ExifFixtures.jpegWithApp1(
                    ExifFixtures.concat(
                            "http://ns.adobe.com/xap/1.0/\0".getBytes(), ExifFixtures.xmp(false))),
            ExifFixtures.pngWithChunk("eXIf", ExifFixtures.tiff(false, false)),
            ExifFixtures.pngWithChunk("tEXt", "Comment\0hello".getBytes()),
            ExifFixtures.webp(0x08, ExifFixtures.webpChunk("EXIF", ExifFixtures.tiff(true, false))),
            ExifFixtures.webp(0)
        };
        PhotoFormat[] formats = {
            PhotoFormat.JPEG,
            PhotoFormat.JPEG,
            PhotoFormat.PNG,
            PhotoFormat.PNG,
            PhotoFormat.WEBP,
            PhotoFormat.WEBP
        };
        for (int i = 0; i < noGps.length; i++) {
            byte[] result = PhotoGpsRemover.remove(noGps[i], formats[i]);

            assertThat(result).isEqualTo(noGps[i]).isNotSameAs(noGps[i]);
        }
    }

    // T18. IFD0 오프셋이 EXIF 밖을 가리킨다
    @Test
    void EXIF를_해석할_수_없으면_EXIF_블록을_통째로_뺀다() throws IOException {
        byte[] broken = ExifFixtures.tiff(true, true);
        broken[4] = (byte) 0xF0;

        byte[] jpeg = ExifFixtures.jpegWithExif(broken);
        byte[] jpegResult = PhotoGpsRemover.remove(jpeg, PhotoFormat.JPEG);
        assertThat(jpegResult).hasSize(jpeg.length - (4 + EXIF.length + broken.length));
        assertThat(ExifFixtures.indexOf(jpegResult, EXIF)).isNegative();
        assertThat(ImageIO.read(new ByteArrayInputStream(jpegResult))).isNotNull();

        byte[] png = ExifFixtures.pngWithChunk("eXIf", broken);
        byte[] pngResult = PhotoGpsRemover.remove(png, PhotoFormat.PNG);
        assertThat(pngResult).hasSize(png.length - (12 + broken.length));
        assertThat(ExifFixtures.pngCrcValid(pngResult)).isTrue();
        assertThat(ImageIO.read(new ByteArrayInputStream(pngResult))).isNotNull();

        byte[] webp = ExifFixtures.webp(0x08 | 0x10, ExifFixtures.webpChunk("EXIF", broken));
        byte[] webpResult = PhotoGpsRemover.remove(webp, PhotoFormat.WEBP);
        assertThat(ExifFixtures.webpChunks(webpResult)).isEqualTo("VP8X|VP8L|");
        assertThat(webpResult[20] & 0xFF).isEqualTo(0x10);
    }

    // T19
    @Test
    void GPS가_든_XMP는_블록을_통째로_뺀다() {
        byte[] xmp = ExifFixtures.xmp(true);

        byte[] jpeg =
                ExifFixtures.jpegWithApp1(
                        ExifFixtures.concat(
                                "http://ns.adobe.com/xap/1.0/\0"
                                        .getBytes(StandardCharsets.US_ASCII),
                                xmp));
        assertThat(PhotoGpsRemover.remove(jpeg, PhotoFormat.JPEG))
                .isEqualTo(ExifFixtures.plainJpeg());

        byte[] itxt =
                ExifFixtures.concat(
                        "XML:com.adobe.xmp\0".getBytes(StandardCharsets.US_ASCII),
                        new byte[] {0, 0, 0, 0},
                        xmp);
        byte[] png = ExifFixtures.pngWithChunk("iTXt", itxt);
        byte[] pngResult = PhotoGpsRemover.remove(png, PhotoFormat.PNG);
        assertThat(pngResult).hasSize(png.length - (12 + itxt.length));
        assertThat(ExifFixtures.pngCrcValid(pngResult)).isTrue();

        byte[] webp =
                ExifFixtures.webp(
                        0x04 | 0x08,
                        ExifFixtures.webpChunk("EXIF", ExifFixtures.tiff(true, false)),
                        ExifFixtures.webpChunk("XMP ", xmp));
        byte[] webpResult = PhotoGpsRemover.remove(webp, PhotoFormat.WEBP);
        assertThat(ExifFixtures.webpChunks(webpResult)).isEqualTo("VP8X|VP8L|EXIF|");
        assertThat(webpResult[20] & 0xFF).isEqualTo(0x08);
    }

    // T20
    @Test
    void 컨테이너_구조가_깨지면_정해진_예외를_던진다() {
        byte[] jpeg = ExifFixtures.jpegWithGps();
        // 첫 세그먼트(APP0) 길이를 파일보다 크게 바꾼다
        jpeg[4] = (byte) 0x7F;
        jpeg[5] = (byte) 0xFF;
        assertThatThrownBy(() -> PhotoGpsRemover.remove(jpeg, PhotoFormat.JPEG))
                .isInstanceOf(PhotoGpsRemover.BrokenPhotoException.class);

        byte[] png =
                Arrays.copyOf(ExifFixtures.pngWithChunk("eXIf", ExifFixtures.tiff(true, true)), 40);
        assertThatThrownBy(() -> PhotoGpsRemover.remove(png, PhotoFormat.PNG))
                .isInstanceOf(PhotoGpsRemover.BrokenPhotoException.class);

        byte[] webp = ExifFixtures.webp(0);
        webp[4] = (byte) 0x7F;
        assertThatThrownBy(() -> PhotoGpsRemover.remove(webp, PhotoFormat.WEBP))
                .isInstanceOf(PhotoGpsRemover.BrokenPhotoException.class);

        assertThatThrownBy(
                        () -> PhotoGpsRemover.remove(PhotoFixtures.brokenJpeg(), PhotoFormat.JPEG))
                .isInstanceOf(PhotoGpsRemover.BrokenPhotoException.class);
    }

    // 리뷰 U1. 끝 표시 뒤에는 부속 이미지(MPF)나 모션 포토 동영상이 붙을 수 있다
    @Test
    void 첫_이미지_끝_뒤에_붙은_바이트는_잘라_낸다() {
        byte[] attached = ExifFixtures.jpegWithGps();

        byte[] jpeg = ExifFixtures.plainJpeg();
        assertThat(PhotoGpsRemover.remove(ExifFixtures.concat(jpeg, attached), PhotoFormat.JPEG))
                .isEqualTo(jpeg);
        byte[] png = ExifFixtures.plainPng();
        assertThat(PhotoGpsRemover.remove(ExifFixtures.concat(png, attached), PhotoFormat.PNG))
                .isEqualTo(png);
        byte[] webp = ExifFixtures.webp(0);
        assertThat(PhotoGpsRemover.remove(ExifFixtures.concat(webp, attached), PhotoFormat.WEBP))
                .isEqualTo(webp);
    }

    // 리뷰 U1. 점진 JPEG처럼 스캔 사이에 세그먼트가 있어도 첫 EOI를 찾고, 그 사이의 APP1은 뺀다
    @Test
    void SOS_뒤의_압축_데이터와_세그먼트를_건너_첫_EOI까지_남긴다() {
        byte[] soi = {(byte) 0xFF, (byte) 0xD8};
        byte[] sos = {(byte) 0xFF, (byte) 0xDA, 0, 8, 1, 1, 0, 0, 0x3F, 0};
        // 압축 데이터 안의 FF 00과 재시작 마커 FF D0
        byte[] scan = {0x12, (byte) 0xFF, 0, 0x34, (byte) 0xFF, (byte) 0xD0, 0x56};
        byte[] app1 = ExifFixtures.app1(ExifFixtures.concat(EXIF, ExifFixtures.tiff(true, true)));
        byte[] eoi = {(byte) 0xFF, (byte) 0xD9};
        byte[] source =
                ExifFixtures.concat(soi, sos, scan, app1, scan, eoi, ExifFixtures.jpegWithGps());

        assertThat(PhotoGpsRemover.remove(source, PhotoFormat.JPEG))
                .isEqualTo(ExifFixtures.concat(soi, sos, scan, scan, eoi));
    }

    // 리뷰 U2
    @Test
    void PNG_텍스트_청크의_Raw_profile은_통째로_뺀다() {
        for (String type : new String[] {"tEXt", "zTXt", "iTXt"}) {
            byte[] text =
                    "Raw profile type exif\0\nexif\n 12\n457869660000"
                            .getBytes(StandardCharsets.US_ASCII);
            byte[] png = ExifFixtures.pngWithChunk(type, text);

            assertThat(PhotoGpsRemover.remove(png, PhotoFormat.PNG))
                    .isEqualTo(ExifFixtures.plainPng());
        }
    }

    // 리뷰 U3. 대소문자가 다른 GPS 표기와 조각으로 나뉘는 ExtendedXMP
    @Test
    void 소문자_GPS_표기의_XMP와_ExtendedXMP는_뺀다() {
        byte[] lower = "<rdf:Description drone-dji:GpsLatitude=\"37.5\"/>".getBytes();
        byte[] webp = ExifFixtures.webp(0x04, ExifFixtures.webpChunk("XMP ", lower));
        assertThat(ExifFixtures.webpChunks(PhotoGpsRemover.remove(webp, PhotoFormat.WEBP)))
                .isEqualTo("VP8X|VP8L|");

        byte[] extended =
                ExifFixtures.jpegWithApp1(
                        ExifFixtures.concat(
                                "http://ns.adobe.com/xmp/extension/\0"
                                        .getBytes(StandardCharsets.US_ASCII),
                                ExifFixtures.xmp(false)));
        assertThat(PhotoGpsRemover.remove(extended, PhotoFormat.JPEG))
                .isEqualTo(ExifFixtures.plainJpeg());
    }

    // 리뷰 U6. 압축된 PNG XMP는 GPS를 볼 수 없어 뺀다(플랜 이탈 5)
    @Test
    void 압축된_PNG_XMP는_뺀다() {
        byte[] itxt =
                ExifFixtures.concat(
                        "XML:com.adobe.xmp\0".getBytes(StandardCharsets.US_ASCII),
                        new byte[] {1, 0, 0, 0},
                        new byte[] {0x78, (byte) 0x9C, 3, 0});
        byte[] png = ExifFixtures.pngWithChunk("iTXt", itxt);

        assertThat(PhotoGpsRemover.remove(png, PhotoFormat.PNG)).isEqualTo(ExifFixtures.plainPng());
    }

    // 리뷰 U6. 홀수 크기 청크의 채움 바이트를 건너 다음 청크를 읽는다
    @Test
    void WebP의_홀수_크기_청크_뒤의_EXIF도_처리한다() {
        byte[] source =
                ExifFixtures.webp(
                        0x08 | 0x20,
                        ExifFixtures.webpChunk("ICCP", new byte[] {1, 2, 3}),
                        ExifFixtures.webpChunk("EXIF", ExifFixtures.tiff(true, true)));

        byte[] result = PhotoGpsRemover.remove(source, PhotoFormat.WEBP);

        assertThat(result).hasSameSizeAs(source);
        assertThat(ExifFixtures.webpChunks(result)).isEqualTo("VP8X|VP8L|ICCP|EXIF|");
        assertGpsRemoved(result, ExifFixtures.indexOf(result, "EXIF".getBytes()) + 8);
    }

    // S15P31E101-328 리뷰 R2 F1. tEXt·zTXt 청크에 넣은 XMP도 iTXt처럼 다룬다
    @Test
    void PNG의_tEXt에_든_GPS_XMP와_zTXt_XMP는_뺀다() {
        byte[] keyword = "XML:com.adobe.xmp\0".getBytes(StandardCharsets.US_ASCII);
        byte[] text =
                ExifFixtures.pngWithChunk(
                        "tEXt", ExifFixtures.concat(keyword, ExifFixtures.xmp(true)));
        byte[] compressed =
                ExifFixtures.pngWithChunk(
                        "zTXt", ExifFixtures.concat(keyword, new byte[] {0, 1, 2}));
        byte[] plainText =
                ExifFixtures.pngWithChunk(
                        "tEXt", ExifFixtures.concat(keyword, ExifFixtures.xmp(false)));

        assertThat(PhotoGpsRemover.remove(text, PhotoFormat.PNG))
                .isEqualTo(ExifFixtures.plainPng());
        assertThat(PhotoGpsRemover.remove(compressed, PhotoFormat.PNG))
                .isEqualTo(ExifFixtures.plainPng());
        assertThat(PhotoGpsRemover.remove(plainText, PhotoFormat.PNG)).isEqualTo(plainText);
    }

    // S15P31E101-328 리뷰 R1 F1. RIFF 크기가 WebP 머리(12바이트)보다 작으면 사진을 잘라 내지 않고 깨진 사진으로 본다
    @Test
    void RIFF_크기가_WebP_머리보다_작으면_깨진_사진이다() {
        for (int size = 0; size < 4; size++) {
            byte[] webp = PhotoFixtures.webp();
            webp[4] = (byte) size;
            webp[5] = 0;
            webp[6] = 0;
            webp[7] = 0;
            assertThatThrownBy(() -> PhotoGpsRemover.remove(webp, PhotoFormat.WEBP))
                    .isInstanceOf(PhotoGpsRemover.BrokenPhotoException.class);
        }
    }

    // IFD0에서 GPSInfo가 빠지고, 다른 태그와 다음 IFD 오프셋이 그대로 읽히며, GPS 값이 남지 않는다
    private static void assertGpsRemoved(byte[] result, int tiffStart) {
        Map<Integer, long[]> ifd0 = ExifFixtures.ifd0(result, tiffStart);
        assertThat(ifd0).doesNotContainKey(GPS_INFO);
        assertThat(ifd0).containsKeys(MAKE, ORIENTATION, SENSITIVITY_TYPE);
        assertThat(ifd0.get(ORIENTATION)[2]).isEqualTo(6);
        assertThat(ifd0.get(SENSITIVITY_TYPE)[2]).isEqualTo(2);
        assertThat(ifd0.get(-1)[2]).isZero();
        assertThat(ExifFixtures.hasGpsValue(result)).isFalse();
    }
}
