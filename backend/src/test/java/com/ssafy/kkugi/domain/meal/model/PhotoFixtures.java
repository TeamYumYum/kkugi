package com.ssafy.kkugi.domain.meal.model;

import static com.ssafy.kkugi.domain.meal.model.NutritionPer100gTest.per100g;

import java.math.BigDecimal;
import java.util.Arrays;
import org.springframework.test.util.ReflectionTestUtils;

/** 사진 인식 테스트가 함께 쓰는 사진 바이트와 음식. 형식 판별은 앞 바이트만 보므로 뒤는 임의의 바이트다. */
public final class PhotoFixtures {

    private PhotoFixtures() {}

    public static byte[] jpeg(int size) {
        byte[] content = filled(size);
        content[0] = (byte) 0xFF;
        content[1] = (byte) 0xD8;
        content[2] = (byte) 0xFF;
        return content;
    }

    public static byte[] jpeg() {
        return jpeg(64);
    }

    public static byte[] png() {
        byte[] content = filled(64);
        byte[] signature = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
        System.arraycopy(signature, 0, content, 0, signature.length);
        return content;
    }

    public static byte[] webp() {
        byte[] content = filled(64);
        System.arraycopy(new byte[] {'R', 'I', 'F', 'F'}, 0, content, 0, 4);
        System.arraycopy(new byte[] {'W', 'E', 'B', 'P'}, 0, content, 8, 4);
        return content;
    }

    public static byte[] gif() {
        byte[] content = filled(64);
        System.arraycopy(new byte[] {'G', 'I', 'F', '8', '9', 'a'}, 0, content, 0, 6);
        return content;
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

    private static byte[] filled(int size) {
        byte[] content = new byte[size];
        Arrays.fill(content, (byte) 0x2A);
        return content;
    }
}
