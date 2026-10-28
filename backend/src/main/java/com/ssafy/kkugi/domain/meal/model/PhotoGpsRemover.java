package com.ssafy.kkugi.domain.meal.model;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.CRC32;

/**
 * 사진에서 위치 정보를 지운다. 업로드한 사진은 저장하기 전에, 관리자에게 보내는 사진은 그 전에 저장된 사진 때문에 다시 지운다
 * (docs/design/models/meal.md 6장 "Admin 공개 조회 계약", S15P31E101-202 플랜 D11·D12, S15P31E101-328).
 *
 * <p>EXIF 안의 GPS 태그만 지우고 회전 정보(Orientation)와 나머지 바이트는 그대로 둔다. 다시 인코딩하지 않는다. GPS를 지웠다고 확신할 수 없으면 사진을
 * 덜 보여 주는 쪽을 고른다. EXIF를 해석할 수 없으면 EXIF 블록을 통째로 빼고, XMP에 GPS가 있으면 XMP 블록을 빼며, 컨테이너 구조를 해석할 수 없으면
 * {@link BrokenPhotoException}을 던진다. 첫 이미지의 끝(JPEG EOI, PNG IEND, WebP RIFF 끝) 뒤에 붙은 바이트는 부속 이미지나
 * 동영상일 수 있어 잘라 낸다.
 *
 * <p>입력 배열은 고치지 않고 새 배열을 돌려준다. 이미 지운 사진을 다시 넣으면 같은 바이트가 나온다.
 */
public final class PhotoGpsRemover {

    private static final byte[] EXIF_HEADER = {'E', 'x', 'i', 'f', 0, 0};
    private static final byte[] XMP_HEADER =
            "http://ns.adobe.com/xap/1.0/\0".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] XMP_EXTENSION_HEADER =
            "http://ns.adobe.com/xmp/extension/\0".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] XMP_KEYWORD =
            "XML:com.adobe.xmp\0".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] RAW_PROFILE_KEYWORD =
            "Raw profile type ".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] GPS = {'G', 'P', 'S'};

    private PhotoGpsRemover() {}

    /** 컨테이너 구조(세그먼트·청크 길이)를 해석할 수 없는 사진. GPS가 없다고 확인하지 못했으므로 내보내지 않는다. */
    public static final class BrokenPhotoException extends IllegalStateException {
        BrokenPhotoException(String message) {
            super(message);
        }
    }

    /** {@code content}에서 GPS를 지운 새 배열. GPS가 없으면 같은 내용의 복사본이다. */
    public static byte[] remove(byte[] content, PhotoFormat format) {
        return switch (format) {
            case JPEG -> jpeg(content);
            case PNG -> png(content);
            case WEBP -> webp(content);
        };
    }

    // JPEG: SOI 뒤의 마커 세그먼트를 SOS까지 훑고, SOS 뒤는 첫 EOI까지만 남긴다
    private static byte[] jpeg(byte[] source) {
        byte[] out = source.clone();
        List<int[]> drops = new ArrayList<>();
        int imageEnd;
        int pos = 2;
        while (true) {
            if (pos + 1 >= out.length || (out[pos] & 0xFF) != 0xFF) {
                throw new BrokenPhotoException("JPEG 마커가 없다. offset=" + pos);
            }
            int marker = out[pos + 1] & 0xFF;
            if (marker == 0xFF) {
                pos++; // 채움 바이트
                continue;
            }
            if (marker == 0xD9) {
                imageEnd = pos + 2;
                break;
            }
            if (marker == 0xDA) {
                imageEnd = jpegImageEnd(out, pos, drops);
                break;
            }
            if (marker == 0x01 || (marker >= 0xD0 && marker <= 0xD7)) {
                pos += 2; // 길이 없는 마커
                continue;
            }
            if (pos + 4 > out.length) {
                throw new BrokenPhotoException("JPEG 세그먼트 길이가 없다. offset=" + pos);
            }
            int length = u16(out, pos + 2, false);
            int end = pos + 2 + length;
            if (length < 2 || end > out.length) {
                throw new BrokenPhotoException("JPEG 세그먼트가 파일 끝을 넘는다. offset=" + pos);
            }
            int data = pos + 4;
            if (marker == 0xE1) {
                if (startsWith(out, data, end, EXIF_HEADER)) {
                    if (!eraseGps(out, data + EXIF_HEADER.length, end)) {
                        drops.add(new int[] {pos, end});
                    }
                } else if (startsWith(out, data, end, XMP_EXTENSION_HEADER)
                        || (startsWith(out, data, end, XMP_HEADER)
                                && containsIgnoreCase(out, data, end, GPS))) {
                    // ExtendedXMP는 조각으로 나뉘어 GPS 글자가 경계에 걸칠 수 있으므로 늘 뺀다
                    drops.add(new int[] {pos, end});
                }
            }
            pos = end;
        }
        return without(out, drops, imageEnd);
    }

    /**
     * SOS부터 압축 데이터와 그 사이의 마커 세그먼트(점진 JPEG의 DHT·SOS 등)를 건너 첫 EOI 바로 뒤의 위치를 돌려준다. EOI가 없으면 파일 끝이다. 스캔
     * 사이에 APP1이 있으면 확인하지 않고 뺀다.
     */
    private static int jpegImageEnd(byte[] bytes, int pos, List<int[]> drops) {
        while (pos + 1 < bytes.length) {
            if ((bytes[pos] & 0xFF) != 0xFF) {
                pos++;
                continue;
            }
            int marker = bytes[pos + 1] & 0xFF;
            if (marker == 0xFF) {
                pos++;
                continue;
            }
            if (marker == 0x00 || marker == 0x01 || (marker >= 0xD0 && marker <= 0xD7)) {
                pos += 2; // 압축 데이터 안의 FF 바이트, 재시작 마커
                continue;
            }
            if (marker == 0xD9) {
                return pos + 2;
            }
            if (pos + 4 > bytes.length) {
                throw new BrokenPhotoException("JPEG 세그먼트 길이가 없다. offset=" + pos);
            }
            int end = pos + 2 + u16(bytes, pos + 2, false);
            if (end < pos + 4 || end > bytes.length) {
                throw new BrokenPhotoException("JPEG 세그먼트가 파일 끝을 넘는다. offset=" + pos);
            }
            if (marker == 0xE1) {
                drops.add(new int[] {pos, end});
            }
            pos = end;
        }
        return bytes.length;
    }

    // PNG: 서명 뒤의 청크를 IEND까지 훑는다. 고친 청크는 CRC를 다시 계산한다
    private static byte[] png(byte[] source) {
        byte[] out = source.clone();
        List<int[]> drops = new ArrayList<>();
        int pos = 8;
        while (true) {
            if (pos + 8 > out.length) {
                throw new BrokenPhotoException("PNG 청크 머리가 없다. offset=" + pos);
            }
            long length = u32(out, pos, false);
            int data = pos + 8;
            long end = data + length + 4;
            if (end > out.length) {
                throw new BrokenPhotoException("PNG 청크가 파일 끝을 넘는다. offset=" + pos);
            }
            int dataEnd = (int) (data + length);
            String type = new String(out, pos + 4, 4, StandardCharsets.US_ASCII);
            if (type.equals("eXIf")) {
                if (eraseGps(out, data, dataEnd)) {
                    writeCrc(out, pos + 4, dataEnd);
                } else {
                    drops.add(new int[] {pos, (int) end});
                }
            } else if ((type.equals("iTXt") || type.equals("tEXt") || type.equals("zTXt"))
                    && startsWith(out, data, dataEnd, XMP_KEYWORD)) {
                // 압축된 XMP(zTXt, 압축 플래그가 켜진 iTXt)는 GPS가 있는지 볼 수 없으므로 뺀다
                int compressionFlag = data + XMP_KEYWORD.length;
                boolean compressed =
                        type.equals("zTXt")
                                || (type.equals("iTXt")
                                        && (compressionFlag >= dataEnd
                                                || out[compressionFlag] != 0));
                if (compressed || containsIgnoreCase(out, data, dataEnd, GPS)) {
                    drops.add(new int[] {pos, (int) end});
                }
            } else if ((type.equals("tEXt") || type.equals("zTXt") || type.equals("iTXt"))
                    && startsWith(out, data, dataEnd, RAW_PROFILE_KEYWORD)) {
                // ImageMagick이 EXIF·XMP를 16진수 글로 넣는 청크다. 해석하지 않고 뺀다
                drops.add(new int[] {pos, (int) end});
            }
            pos = (int) end;
            if (type.equals("IEND")) {
                break;
            }
        }
        return without(out, drops, pos);
    }

    // WebP: RIFF 컨테이너의 청크를 훑는다. 청크를 빼면 RIFF 크기와 VP8X 플래그를 고친다
    private static byte[] webp(byte[] source) {
        byte[] out = source.clone();
        if (out.length < 12) {
            throw new BrokenPhotoException("WebP 머리가 없다");
        }
        long riffEnd = 8 + u32(out, 4, true);
        if (riffEnd > out.length) {
            throw new BrokenPhotoException("RIFF 크기가 파일보다 크다");
        }
        if (riffEnd < 12) {
            throw new BrokenPhotoException("RIFF 크기가 WebP 머리보다 작다");
        }
        List<int[]> drops = new ArrayList<>();
        int vp8xFlags = -1;
        boolean droppedExif = false;
        boolean droppedXmp = false;
        int pos = 12;
        while (pos < riffEnd) {
            if (pos + 8 > riffEnd) {
                throw new BrokenPhotoException("WebP 청크 머리가 없다. offset=" + pos);
            }
            String fourcc = new String(out, pos, 4, StandardCharsets.US_ASCII);
            long size = u32(out, pos + 4, true);
            int data = pos + 8;
            long end = data + size + (size & 1);
            if (data + size > riffEnd) {
                throw new BrokenPhotoException("WebP 청크가 RIFF 끝을 넘는다. offset=" + pos);
            }
            end = Math.min(end, riffEnd);
            int dataEnd = (int) (data + size);
            switch (fourcc) {
                case "VP8X" -> vp8xFlags = size > 0 ? data : -1;
                case "EXIF" -> {
                    // 앞에 JPEG처럼 "Exif\0\0"를 붙여 쓰는 도구가 있다
                    int tiff = startsWith(out, data, dataEnd, EXIF_HEADER) ? data + 6 : data;
                    if (!eraseGps(out, tiff, dataEnd)) {
                        drops.add(new int[] {pos, (int) end});
                        droppedExif = true;
                    }
                }
                case "XMP " -> {
                    if (containsIgnoreCase(out, data, dataEnd, GPS)) {
                        drops.add(new int[] {pos, (int) end});
                        droppedXmp = true;
                    }
                }
                default -> {}
            }
            pos = (int) end;
        }
        if (drops.isEmpty()) {
            return without(out, drops, (int) riffEnd);
        }
        if (vp8xFlags >= 0) {
            // VP8X 플래그: 0x08 EXIF, 0x04 XMP
            int flags = out[vp8xFlags] & 0xFF;
            if (droppedExif) {
                flags &= ~0x08;
            }
            if (droppedXmp) {
                flags &= ~0x04;
            }
            out[vp8xFlags] = (byte) flags;
        }
        long removed = drops.stream().mapToLong(range -> range[1] - range[0]).sum();
        writeU32LittleEndian(out, 4, riffEnd - 8 - removed);
        return without(out, drops, (int) riffEnd);
    }

    /**
     * {@code [start, end)}의 TIFF 구조에서 IFD0의 GPSInfo 항목을 빼고 GPS IFD와 그 값을 0으로 덮는다. 길이와 다른 오프셋은 바뀌지
     * 않는다.
     *
     * @return 해석했으면(GPS가 없었던 경우 포함) true, 해석할 수 없으면 false. false면 아무것도 고치지 않았다
     */
    static boolean eraseGps(byte[] bytes, int start, int end) {
        try {
            Tiff tiff = Tiff.read(bytes, start, end);
            tiff.eraseGps();
            return true;
        } catch (UnreadableExif e) {
            return false;
        }
    }

    private static final class UnreadableExif extends Exception {
        UnreadableExif() {
            super(null, null, false, false);
        }
    }

    /** TIFF 머리와 IFD0. 오프셋은 모두 TIFF 머리(start) 기준이다. */
    private record Tiff(
            byte[] bytes,
            int start,
            int end,
            boolean littleEndian,
            int ifd0,
            int count,
            int gpsEntry,
            int gpsIfd) {

        private static final int GPS_INFO = 0x8825;
        private static final int ENTRY = 12;

        static Tiff read(byte[] bytes, int start, int end) throws UnreadableExif {
            require(start >= 0 && start + 8 <= end && end <= bytes.length);
            boolean little;
            if (bytes[start] == 'I' && bytes[start + 1] == 'I') {
                little = true;
            } else if (bytes[start] == 'M' && bytes[start + 1] == 'M') {
                little = false;
            } else {
                throw new UnreadableExif();
            }
            require(u16(bytes, start + 2, little) == 42);
            int ifd0 = offset(bytes, start, end, start + 4, little);
            require(ifd0 + 2 <= end);
            int count = u16(bytes, ifd0, little);
            require(ifd0 + 2 + (long) count * ENTRY + 4 <= end);
            int gpsEntry = -1;
            int gpsIfd = -1;
            for (int i = 0; i < count; i++) {
                int entry = ifd0 + 2 + i * ENTRY;
                if (u16(bytes, entry, little) == GPS_INFO) {
                    require(gpsEntry < 0);
                    gpsEntry = entry;
                    gpsIfd = offset(bytes, start, end, entry + 8, little);
                }
            }
            return new Tiff(bytes, start, end, little, ifd0, count, gpsEntry, gpsIfd);
        }

        void eraseGps() throws UnreadableExif {
            if (gpsEntry < 0) {
                return;
            }
            // 먼저 지울 범위를 모두 확인한다. 해석에 실패하면 아무것도 고치지 않는다
            List<int[]> zeroes = new ArrayList<>();
            require(gpsIfd + 2 <= end);
            int gpsCount = u16(bytes, gpsIfd, littleEndian);
            long gpsIfdEnd = gpsIfd + 2 + (long) gpsCount * ENTRY + 4;
            require(gpsIfdEnd <= end);
            zeroes.add(new int[] {gpsIfd, (int) gpsIfdEnd});
            for (int i = 0; i < gpsCount; i++) {
                int entry = gpsIfd + 2 + i * ENTRY;
                int type = u16(bytes, entry + 2, littleEndian);
                long valueBytes = typeSize(type) * u32(bytes, entry + 4, littleEndian);
                if (valueBytes > 4) {
                    int value = offset(bytes, start, end, entry + 8, littleEndian);
                    require(value + valueBytes <= end);
                    zeroes.add(new int[] {value, (int) (value + valueBytes)});
                }
            }
            for (int[] range : zeroes) {
                Arrays.fill(bytes, range[0], range[1], (byte) 0);
            }
            // IFD0에서 GPSInfo 항목을 빼고 뒤 항목과 다음 IFD 오프셋을 당긴다. 남는 마지막 12바이트는 0으로 둔다
            int tail = ifd0 + 2 + count * ENTRY + 4;
            System.arraycopy(bytes, gpsEntry + ENTRY, bytes, gpsEntry, tail - gpsEntry - ENTRY);
            Arrays.fill(bytes, tail - ENTRY, tail, (byte) 0);
            writeU16(bytes, ifd0, count - 1, littleEndian);
        }

        private static long typeSize(int type) throws UnreadableExif {
            return switch (type) {
                case 1, 2, 6, 7 -> 1;
                case 3, 8 -> 2;
                case 4, 9, 11, 13 -> 4;
                case 5, 10, 12 -> 8;
                default -> throw new UnreadableExif();
            };
        }

        private static int offset(byte[] bytes, int start, int end, int at, boolean little)
                throws UnreadableExif {
            long value = start + u32(bytes, at, little);
            require(value < end);
            return (int) value;
        }

        private static void require(boolean condition) throws UnreadableExif {
            if (!condition) {
                throw new UnreadableExif();
            }
        }
    }

    /** {@code drops} 구간을 빼고 {@code limit} 앞까지만 남긴다. 구간은 앞에서부터 차례로 있고 {@code limit} 안에 있다. */
    private static byte[] without(byte[] bytes, List<int[]> drops, int limit) {
        if (drops.isEmpty() && limit == bytes.length) {
            return bytes;
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream(limit);
        int pos = 0;
        for (int[] range : drops) {
            out.write(bytes, pos, range[0] - pos);
            pos = range[1];
        }
        out.write(bytes, pos, limit - pos);
        return out.toByteArray();
    }

    private static void writeCrc(byte[] bytes, int typeStart, int dataEnd) {
        CRC32 crc = new CRC32();
        crc.update(bytes, typeStart, dataEnd - typeStart);
        long value = crc.getValue();
        for (int i = 0; i < 4; i++) {
            bytes[dataEnd + i] = (byte) (value >>> (24 - 8 * i));
        }
    }

    private static boolean startsWith(byte[] bytes, int from, int end, byte[] prefix) {
        if (from + prefix.length > end) {
            return false;
        }
        return Arrays.equals(bytes, from, from + prefix.length, prefix, 0, prefix.length);
    }

    /** ASCII 대소문자를 구분하지 않고 찾는다. {@code needle}은 대문자 ASCII다. */
    private static boolean containsIgnoreCase(byte[] bytes, int from, int end, byte[] needle) {
        for (int i = from; i + needle.length <= end; i++) {
            int j = 0;
            while (j < needle.length && upper(bytes[i + j]) == needle[j]) {
                j++;
            }
            if (j == needle.length) {
                return true;
            }
        }
        return false;
    }

    private static byte upper(byte b) {
        return b >= 'a' && b <= 'z' ? (byte) (b - 32) : b;
    }

    private static int u16(byte[] bytes, int at, boolean little) {
        int a = bytes[at] & 0xFF;
        int b = bytes[at + 1] & 0xFF;
        return little ? (b << 8) | a : (a << 8) | b;
    }

    private static long u32(byte[] bytes, int at, boolean little) {
        long value = 0;
        for (int i = 0; i < 4; i++) {
            int index = little ? at + 3 - i : at + i;
            value = (value << 8) | (bytes[index] & 0xFF);
        }
        return value;
    }

    private static void writeU16(byte[] bytes, int at, int value, boolean little) {
        bytes[little ? at : at + 1] = (byte) value;
        bytes[little ? at + 1 : at] = (byte) (value >>> 8);
    }

    private static void writeU32LittleEndian(byte[] bytes, int at, long value) {
        for (int i = 0; i < 4; i++) {
            bytes[at + i] = (byte) (value >>> (8 * i));
        }
    }
}
