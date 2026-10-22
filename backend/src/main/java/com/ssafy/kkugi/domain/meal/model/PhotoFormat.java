package com.ssafy.kkugi.domain.meal.model;

import java.util.Optional;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 보관하는 식사 사진의 형식. FastAPI 인식이 받는 형식(JPEG·PNG·WebP)과 같다.
 *
 * <p>클라이언트가 보낸 Content-Type은 믿지 않고 파일 앞 바이트(시그니처)로 판별한다. 사진을 다시 내보낼 때 이 형식을 Content-Type으로 쓰므로,
 * 이미지가 아닌 파일이 이미지로 저장되어 다른 형식으로 해석되는 일을 막는다.
 */
@Getter
@RequiredArgsConstructor
public enum PhotoFormat {
    JPEG("image/jpeg"),
    PNG("image/png"),
    WEBP("image/webp");

    private static final byte[] JPEG_SIGNATURE = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
    private static final byte[] PNG_SIGNATURE = {
        (byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'
    };
    private static final byte[] RIFF = {'R', 'I', 'F', 'F'};
    private static final byte[] WEBP_FOURCC = {'W', 'E', 'B', 'P'};

    /** 응답 Content-Type으로 쓰는 미디어 타입. */
    private final String mediaType;

    /** 앞 바이트로 형식을 판별한다. 세 형식이 아니면 비어 있다. */
    public static Optional<PhotoFormat> detect(byte[] content) {
        if (content == null) {
            return Optional.empty();
        }
        if (startsWith(content, 0, JPEG_SIGNATURE)) {
            return Optional.of(JPEG);
        }
        if (startsWith(content, 0, PNG_SIGNATURE)) {
            return Optional.of(PNG);
        }
        // WebP는 RIFF 컨테이너다. 4~7바이트는 길이이고 8~11바이트가 WEBP다
        if (startsWith(content, 0, RIFF) && startsWith(content, 8, WEBP_FOURCC)) {
            return Optional.of(WEBP);
        }
        return Optional.empty();
    }

    private static boolean startsWith(byte[] content, int offset, byte[] signature) {
        if (content.length < offset + signature.length) {
            return false;
        }
        for (int i = 0; i < signature.length; i++) {
            if (content[offset + i] != signature[i]) {
                return false;
            }
        }
        return true;
    }
}
