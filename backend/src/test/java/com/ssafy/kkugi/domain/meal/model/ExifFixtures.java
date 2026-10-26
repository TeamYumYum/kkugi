package com.ssafy.kkugi.domain.meal.model;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.CRC32;
import javax.imageio.ImageIO;

/**
 * GPS 제거 테스트가 쓰는 위치 정보가 든 사진. JPEG·PNG는 ImageIO로 만든 진짜 이미지에 EXIF·XMP를 끼우고, WebP는 ImageIO가 쓰지 못하므로
 * 컨테이너 구조만 맞춘다(제거기는 청크 구조만 본다).
 *
 * <p>IFD0에는 Make, Orientation=6, GPSInfo, SensitivityType=2가 이 차례로 있다. GPS IFD에는 위도·경도와 그 방향이 있다.
 */
public final class ExifFixtures {

    public static final int MAKE = 0x010F;
    public static final int ORIENTATION = 0x0112;
    public static final int GPS_INFO = 0x8825;
    public static final int SENSITIVITY_TYPE = 0x8830;

    /** GPS 위도 37/1, 30/1, 1234/100의 RATIONAL 값 바이트에 들어 있는 1234. 지운 뒤에는 남지 않아야 한다. */
    private static final int LATITUDE_SECONDS = 1234;

    private ExifFixtures() {}

    /** 위치 정보가 든 TIFF(EXIF 본문). {@code gps}가 거짓이면 GPSInfo가 없다. */
    public static byte[] tiff(boolean littleEndian, boolean gps) {
        ByteBuffer b =
                ByteBuffer.allocate(256)
                        .order(littleEndian ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN);
        b.put(littleEndian ? (byte) 'I' : (byte) 'M').put(littleEndian ? (byte) 'I' : (byte) 'M');
        b.putShort((short) 42).putInt(8);
        int entries = gps ? 4 : 3;
        int ifd0End = 8 + 2 + entries * 12 + 4;
        int makeValue = ifd0End; // "Phone12\0" 8바이트
        int gpsIfd = makeValue + 8;
        int gpsEntries = 4;
        int gpsIfdEnd = gpsIfd + 2 + gpsEntries * 12 + 4;
        int latitude = gpsIfdEnd;
        int longitude = latitude + 24;

        b.position(8);
        b.putShort((short) entries);
        entry(b, MAKE, 2, 8, makeValue);
        b.putShort((short) ORIENTATION).putShort((short) 3).putInt(1);
        b.putShort((short) 6).putShort((short) 0);
        if (gps) {
            entry(b, GPS_INFO, 4, 1, gpsIfd);
        }
        b.putShort((short) SENSITIVITY_TYPE).putShort((short) 3).putInt(1);
        b.putShort((short) 2).putShort((short) 0);
        b.putInt(0);
        b.position(makeValue);
        b.put("Phone12\0".getBytes(StandardCharsets.US_ASCII));
        if (!gps) {
            return Arrays.copyOf(b.array(), gpsIfd);
        }
        b.position(gpsIfd);
        b.putShort((short) gpsEntries);
        b.putShort((short) 1).putShort((short) 2).putInt(2).put(new byte[] {'N', 0, 0, 0});
        entry(b, 2, 5, 3, latitude);
        b.putShort((short) 3).putShort((short) 2).putInt(2).put(new byte[] {'E', 0, 0, 0});
        entry(b, 4, 5, 3, longitude);
        b.putInt(0);
        b.position(latitude);
        b.putInt(37).putInt(1).putInt(30).putInt(1).putInt(LATITUDE_SECONDS).putInt(100);
        b.putInt(127).putInt(1).putInt(2).putInt(1).putInt(5678).putInt(100);
        return Arrays.copyOf(b.array(), b.position());
    }

    /** GPS 위도 값이 남아 있는지. 두 바이트 순서를 모두 본다. */
    public static boolean hasGpsValue(byte[] bytes) {
        return indexOf(bytes, rational(LATITUDE_SECONDS, ByteOrder.BIG_ENDIAN)) >= 0
                || indexOf(bytes, rational(LATITUDE_SECONDS, ByteOrder.LITTLE_ENDIAN)) >= 0;
    }

    /** {@code tiff}의 IFD0 항목. 태그마다 [형식, 개수, 값 또는 오프셋]이다. SHORT 하나는 값이다. */
    public static Map<Integer, long[]> ifd0(byte[] bytes, int tiffStart) {
        boolean little = bytes[tiffStart] == 'I';
        ByteBuffer b =
                ByteBuffer.wrap(bytes)
                        .order(little ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN);
        int ifd0 = tiffStart + b.getInt(tiffStart + 4);
        int count = Short.toUnsignedInt(b.getShort(ifd0));
        Map<Integer, long[]> entries = new HashMap<>();
        for (int i = 0; i < count; i++) {
            int at = ifd0 + 2 + i * 12;
            int tag = Short.toUnsignedInt(b.getShort(at));
            int type = Short.toUnsignedInt(b.getShort(at + 2));
            long n = Integer.toUnsignedLong(b.getInt(at + 4));
            long value =
                    type == 3 && n == 1
                            ? Short.toUnsignedInt(b.getShort(at + 8))
                            : Integer.toUnsignedLong(b.getInt(at + 8));
            entries.put(tag, new long[] {type, n, value});
        }
        long next = Integer.toUnsignedLong(b.getInt(ifd0 + 2 + count * 12));
        entries.put(-1, new long[] {0, 0, next});
        return entries;
    }

    /** 메타데이터를 끼우기 전의 8x8 진짜 JPEG. 같은 이미지라 매번 같은 바이트다. */
    public static byte[] plainJpeg() {
        return encode("jpg");
    }

    /** 메타데이터를 끼우기 전의 8x8 진짜 PNG. */
    public static byte[] plainPng() {
        return encode("png");
    }

    /** JPEG APP1 세그먼트(마커와 길이 포함). */
    public static byte[] app1(byte[] payload) {
        return segment(0xE1, payload);
    }

    /** 8x8 진짜 JPEG에서 JFIF APP0 뒤에 APP1 {@code payload}를 끼운다. */
    public static byte[] jpegWithApp1(byte[] payload) {
        byte[] jpeg = encode("jpg");
        int app0End = 4 + u16(jpeg, 4);
        return insert(jpeg, app0End, segment(0xE1, payload));
    }

    public static byte[] jpegWithExif(byte[] tiff) {
        return jpegWithApp1(concat(new byte[] {'E', 'x', 'i', 'f', 0, 0}, tiff));
    }

    public static byte[] jpegWithGps() {
        return jpegWithExif(tiff(true, true));
    }

    /** 8x8 진짜 PNG의 IHDR 뒤에 청크를 끼운다. */
    public static byte[] pngWithChunk(String type, byte[] data) {
        byte[] png = encode("png");
        int ihdrEnd = 8 + 8 + 13 + 4;
        return insert(png, ihdrEnd, pngChunk(type, data));
    }

    public static byte[] pngChunk(String type, byte[] data) {
        ByteBuffer b = ByteBuffer.allocate(12 + data.length);
        b.putInt(data.length).put(type.getBytes(StandardCharsets.US_ASCII)).put(data);
        CRC32 crc = new CRC32();
        crc.update(b.array(), 4, 4 + data.length);
        b.putInt((int) crc.getValue());
        return b.array();
    }

    /** PNG 청크의 CRC가 모두 맞는지. */
    public static boolean pngCrcValid(byte[] png) {
        int pos = 8;
        while (pos < png.length) {
            int length = ByteBuffer.wrap(png, pos, 4).getInt();
            CRC32 crc = new CRC32();
            crc.update(png, pos + 4, 4 + length);
            int stored = ByteBuffer.wrap(png, pos + 8 + length, 4).getInt();
            if ((int) crc.getValue() != stored) {
                return false;
            }
            pos += 12 + length;
        }
        return pos == png.length;
    }

    /** VP8X(플래그 {@code flags}), 이미지 청크, 그리고 {@code extra} 청크들로 된 WebP. */
    public static byte[] webp(int flags, byte[]... extra) {
        byte[] vp8x = webpChunk("VP8X", new byte[] {(byte) flags, 0, 0, 0, 7, 0, 0, 7, 0, 0});
        byte[] image = webpChunk("VP8L", new byte[] {0x2F, 7, (byte) 0xC0, 1, 0});
        byte[] body = concat(new byte[] {'W', 'E', 'B', 'P'}, vp8x, image);
        for (byte[] chunk : extra) {
            body = concat(body, chunk);
        }
        ByteBuffer header = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);
        header.put(new byte[] {'R', 'I', 'F', 'F'}).putInt(body.length);
        return concat(header.array(), body);
    }

    public static byte[] webpChunk(String fourcc, byte[] data) {
        int padded = data.length + (data.length & 1);
        ByteBuffer b = ByteBuffer.allocate(8 + padded).order(ByteOrder.LITTLE_ENDIAN);
        b.put(fourcc.getBytes(StandardCharsets.US_ASCII)).putInt(data.length).put(data);
        return b.array();
    }

    /** WebP의 청크 이름 차례. RIFF 크기가 파일과 맞지 않으면 실패한다. */
    public static String webpChunks(byte[] webp) {
        ByteBuffer b = ByteBuffer.wrap(webp).order(ByteOrder.LITTLE_ENDIAN);
        if (b.getInt(4) + 8 != webp.length) {
            throw new AssertionError("RIFF 크기가 파일 길이와 다르다");
        }
        StringBuilder names = new StringBuilder();
        int pos = 12;
        while (pos < webp.length) {
            names.append(new String(webp, pos, 4, StandardCharsets.US_ASCII)).append('|');
            int size = b.getInt(pos + 4);
            pos += 8 + size + (size & 1);
        }
        if (pos != webp.length) {
            throw new AssertionError("청크가 파일 끝과 맞지 않는다");
        }
        return names.toString();
    }

    public static byte[] xmp(boolean gps) {
        String body =
                "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"><rdf:RDF><rdf:Description"
                        + (gps ? " exif:GPSLatitude=\"37,30.2N\"" : " xmp:CreatorTool=\"cam\"")
                        + "/></rdf:RDF></x:xmpmeta>";
        return body.getBytes(StandardCharsets.UTF_8);
    }

    public static byte[] concat(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] part : parts) {
            out.writeBytes(part);
        }
        return out.toByteArray();
    }

    public static int indexOf(byte[] bytes, byte[] needle) {
        for (int i = 0; i + needle.length <= bytes.length; i++) {
            if (Arrays.equals(bytes, i, i + needle.length, needle, 0, needle.length)) {
                return i;
            }
        }
        return -1;
    }

    private static void entry(ByteBuffer b, int tag, int type, int count, int offset) {
        b.putShort((short) tag).putShort((short) type).putInt(count).putInt(offset);
    }

    private static byte[] rational(int numerator, ByteOrder order) {
        return ByteBuffer.allocate(8).order(order).putInt(numerator).putInt(100).array();
    }

    private static byte[] segment(int marker, byte[] payload) {
        ByteBuffer b = ByteBuffer.allocate(4 + payload.length);
        b.put((byte) 0xFF).put((byte) marker).putShort((short) (payload.length + 2)).put(payload);
        return b.array();
    }

    private static byte[] encode(String format) {
        BufferedImage image = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB);
        image.setRGB(2, 3, 0xFF8800);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            ImageIO.write(image, format, out);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }

    private static byte[] insert(byte[] bytes, int at, byte[] part) {
        return concat(
                Arrays.copyOfRange(bytes, 0, at),
                part,
                Arrays.copyOfRange(bytes, at, bytes.length));
    }

    private static int u16(byte[] bytes, int at) {
        return ((bytes[at] & 0xFF) << 8) | (bytes[at + 1] & 0xFF);
    }
}
