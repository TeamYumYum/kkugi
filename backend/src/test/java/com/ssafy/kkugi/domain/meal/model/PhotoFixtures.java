package com.ssafy.kkugi.domain.meal.model;

import static com.ssafy.kkugi.domain.meal.model.NutritionPer100gTest.per100g;

import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.CRC32;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * 사진 인식 테스트가 함께 쓰는 사진 바이트와 음식. 사진은 컨테이너 구조만 맞고 GPS가 없어서, 위치 정보를 지워도 바이트가 그대로다 (S15P31E101-328). 픽셀
 * 데이터는 없다.
 */
public final class PhotoFixtures {

    private static final int MAX_JPEG_SEGMENT = 2 + 0xFFFF;

    private PhotoFixtures() {}

    /** SOI, 주석(COM) 세그먼트, EOI로 된 {@code size}바이트 JPEG. 세그먼트로 채우지 못한 몇 바이트는 마커 앞 채움 바이트(0xFF)다. */
    public static byte[] jpeg(int size) {
        byte[] content = filled(size);
        content[0] = (byte) 0xFF;
        content[1] = (byte) 0xD8;
        int end = size - 2;
        int pos = 2;
        while (end - pos >= 4) {
            int segment = Math.min(end - pos, MAX_JPEG_SEGMENT);
            if (end - pos - segment > 0 && end - pos - segment < 4) {
                segment -= 4;
            }
            content[pos] = (byte) 0xFF;
            content[pos + 1] = (byte) 0xFE;
            content[pos + 2] = (byte) ((segment - 2) >> 8);
            content[pos + 3] = (byte) (segment - 2);
            pos += segment;
        }
        Arrays.fill(content, pos, end, (byte) 0xFF);
        content[end] = (byte) 0xFF;
        content[end + 1] = (byte) 0xD9;
        return content;
    }

    public static byte[] jpeg() {
        return jpeg(64);
    }

    /** 서명, tEXt 청크, IEND로 된 64바이트 PNG. */
    public static byte[] png() {
        ByteBuffer b = ByteBuffer.allocate(64);
        b.put(new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'});
        byte[] text = filled(32);
        System.arraycopy("Comment\0".getBytes(StandardCharsets.US_ASCII), 0, text, 0, 8);
        pngChunk(b, "tEXt", text);
        pngChunk(b, "IEND", new byte[0]);
        return b.array();
    }

    /** "VP8 " 청크 하나로 된 64바이트 WebP. */
    public static byte[] webp() {
        ByteBuffer b = ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(56);
        b.put("WEBP".getBytes(StandardCharsets.US_ASCII));
        b.put("VP8 ".getBytes(StandardCharsets.US_ASCII)).putInt(44).put(filled(44));
        return b.array();
    }

    /** 앞 바이트는 JPEG이지만 세그먼트 길이가 파일 끝을 넘어 구조를 읽을 수 없는 바이트. */
    public static byte[] brokenJpeg() {
        byte[] content = filled(64);
        content[0] = (byte) 0xFF;
        content[1] = (byte) 0xD8;
        content[2] = (byte) 0xFF;
        return content;
    }

    public static byte[] gif() {
        byte[] content = filled(64);
        System.arraycopy(new byte[] {'G', 'I', 'F', '8', '9', 'a'}, 0, content, 0, 6);
        return content;
    }

    /** S3로 옮기기 전에 DB에 바이트로 저장된 사진(S15P31E101-387). 객체 키가 없다. 바이트 컬럼은 엔티티가 더는 매핑하지 않는다. */
    public static MealPhoto legacy() {
        MealPhoto photo = MealPhoto.of(jpeg());
        ReflectionTestUtils.setField(photo, "objectKey", null);
        return photo;
    }

    /** 저장된 것처럼 ID가 있는 쌀밥. 기준 중량 210g, 100그램당 130kcal·28.1·2.5·0.3. */
    public static Food rice(long id) {
        return withId(new Food("S-쌀밥", "쌀밥", per100g("130", "28.1", "2.5", "0.3"), 210, true), id);
    }

    public static Food withId(Food food, long id) {
        ReflectionTestUtils.setField(food, "id", id);
        return food;
    }

    public static RecognitionModel model() {
        return new RecognitionModel("nyamnyam-vision", "3", "Production");
    }

    public static RecognitionCandidate unlisted(int rank, String name) {
        return RecognitionCandidate.unlisted(rank, "0" + rank, new BigDecimal("0.5"), name);
    }

    /**
     * 후보마다 서로 다른 음식인 사진 인식. 후보 순위 n을 영역 n의 순위 1 후보로 둔다. 기존 데이터 이전(S15P31E101-660 플랜 Q4 안 B)과 같은
     * 모양이라, 음식 여러 개를 담은 사진 식사를 만드는 테스트가 쓴다. 그 항목은 {@code fromCandidate(n, 1)}로 만든다.
     *
     * <p>이전된 행은 상자 없는 영역이 여러 개이다. 인식 결과로는 더는 받지 않는 모양이므로(S15P31E101-661), 첫 영역만 {@code recognized}로
     * 만들고 나머지 후보 행은 이전 데이터처럼 그대로 붙인다.
     */
    @SuppressWarnings("unchecked")
    public static MealPhotoRecognition separateFoods(
            long memberId,
            MealPhoto photo,
            RecognitionModel model,
            List<RecognitionCandidate> candidates) {
        List<RecognitionRegion> regions = new ArrayList<>();
        for (RecognitionCandidate candidate : candidates) {
            int regionNo = candidate.getRank();
            RecognitionCandidate top = candidate.placedIn(regionNo, null);
            ReflectionTestUtils.setField(top, "rank", 1);
            regions.add(new RecognitionRegion(regionNo, null, List.of(top)));
        }
        MealPhotoRecognition recognition =
                MealPhotoRecognition.recognized(memberId, photo, model, regions.subList(0, 1));
        List<RecognitionCandidate> rows =
                (List<RecognitionCandidate>)
                        ReflectionTestUtils.getField(recognition, "candidates");
        regions.stream().skip(1).forEach(region -> rows.addAll(region.candidates()));
        return recognition;
    }

    private static void pngChunk(ByteBuffer b, String type, byte[] data) {
        byte[] typeBytes = type.getBytes(StandardCharsets.US_ASCII);
        CRC32 crc = new CRC32();
        crc.update(typeBytes);
        crc.update(data);
        b.putInt(data.length).put(typeBytes).put(data).putInt((int) crc.getValue());
    }

    private static byte[] filled(int size) {
        byte[] content = new byte[size];
        Arrays.fill(content, (byte) 0x2A);
        return content;
    }
}
