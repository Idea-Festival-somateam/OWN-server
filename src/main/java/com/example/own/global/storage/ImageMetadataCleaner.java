package com.example.own.global.storage;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Set;

/**
 * 사진은 누구나 보는 S3 주소에 올라가므로, 휴대폰이 넣어 둔 촬영 위치(GPS)를 지우고 저장한다.
 * 픽셀은 다시 압축하지 않고 메타데이터만 고친다. 회전 정보(EXIF Orientation)는 남겨서 사진이 눕지 않게 한다.
 *
 * <ul>
 *   <li>jpg: EXIF의 GPS 항목을 0으로 덮는다. GPS를 고칠 수 없게 깨진 EXIF는 통째로 뺀다.
 *       앱 정보 구간(APP0~15)은 그림을 그리는 데 필요한 것(JFIF, EXIF, 색 프로필, Adobe 색 변환)만 남긴다.
 *       그래서 XMP, IPTC(편집 앱이 장소 이름을 적는 곳), 카메라 전용 정보는 빠진다. 끝(EOI) 뒤에 붙은 데이터도 뺀다.
 *       구간 사이에 낀 값은 libjpeg·브라우저처럼 건너뛰고, 위치가 섞여 있을 수 있어서 저장하지 않는다.</li>
 *   <li>png: eXIf, tEXt, zTXt, iTXt 조각과 IEND 뒤 데이터를 뺀다.</li>
 * </ul>
 */
final class ImageMetadataCleaner {

    /** 뒤에 한 바이트가 더 있고 보통 0이다. 0이 아닌 카메라도 있어서 앞 5바이트만 본다. */
    private static final byte[] EXIF_ID = "Exif\0".getBytes(StandardCharsets.ISO_8859_1);
    private static final int EXIF_ID_LENGTH = 6;
    private static final byte[] ICC_ID = "ICC_PROFILE\0".getBytes(StandardCharsets.ISO_8859_1);

    private static final int APP0 = 0xE0;
    private static final int APP1 = 0xE1;
    private static final int APP2 = 0xE2;
    private static final int APP14 = 0xEE;
    private static final int APP15 = 0xEF;
    private static final int COM = 0xFE;
    private static final int SOS = 0xDA;
    private static final int DRI = 0xDD;
    private static final int EOI = 0xD9;
    private static final int GPS_IFD_TAG = 0x8825;

    private static final Set<String> PNG_DROPPED_CHUNKS = Set.of("eXIf", "tEXt", "zTXt", "iTXt");
    private static final int PNG_SIGNATURE_LENGTH = 8;

    private ImageMetadataCleaner() {
    }

    /** jpg·png 구조가 깨져서 읽을 수 없을 때 */
    static final class MalformedImageException extends Exception {
        MalformedImageException(String message) {
            super(message);
        }
    }

    static byte[] removeLocation(byte[] content, ImageType type) throws MalformedImageException {
        return switch (type) {
            case JPEG -> cleanJpeg(content);
            case PNG -> cleanPng(content);
        };
    }

    // ---------- jpg ----------

    private static byte[] cleanJpeg(byte[] in) throws MalformedImageException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(in.length);
        out.write(in, 0, 2); // SOI (FF D8). 시그니처는 ImageType에서 확인했다.
        boolean hasPicture = false;
        int pos = nextMarker(in, 2);
        while (pos < in.length) {
            int marker = in[pos + 1] & 0xFF;
            if (marker == EOI) {
                out.write(in, pos, 2); // 끝. 뒤에 붙은 데이터(다른 사진 등)는 버린다.
                break;
            }
            if (marker == 0x01 || (marker >= 0xD0 && marker <= 0xD7)) { // 길이 없는 마커
                out.write(in, pos, 2);
                pos = nextMarker(in, pos + 2);
                continue;
            }
            if (!hasLength(marker)) {
                // 낀 값 속의 FF xx이거나 두 번째 SOI. libjpeg·브라우저도 여기서 그리기를 포기한다.
                throw new MalformedImageException("jpg에 올 수 없는 마커다");
            }
            if (pos + 4 > in.length) {
                throw new MalformedImageException("jpg 구간 길이가 없다");
            }
            int segmentEnd = pos + 2 + readU16(in, pos + 2, true);
            if (segmentEnd < pos + 4 || segmentEnd > in.length) {
                throw new MalformedImageException("jpg 구간 길이가 파일 밖을 가리킨다");
            }
            if (marker == APP1 && startsWith(in, pos + 4, segmentEnd, EXIF_ID)) {
                byte[] segment = Arrays.copyOfRange(in, pos, segmentEnd);
                if (wipeGps(segment, 4 + EXIF_ID_LENGTH)) {
                    out.write(segment, 0, segment.length);
                }
                // 고치지 못한 EXIF는 위치가 남을 수 있어서 통째로 뺀다.
            } else if (marker < APP0 || marker > APP15 || marker == APP0 || marker == APP14
                    || (marker == APP2 && startsWith(in, pos + 4, segmentEnd, ICC_ID))) {
                out.write(in, pos, segmentEnd - pos);
            }
            // 나머지 앱 정보 구간은 위치가 들어 있을 수 있어서 뺀다.
            if (marker == SOS) {
                hasPicture = true;
                int scanEnd = endOfScanData(in, segmentEnd);
                out.write(in, segmentEnd, scanEnd - segmentEnd);
                segmentEnd = scanEnd;
            }
            pos = nextMarker(in, segmentEnd);
        }
        // 마커가 아닌 값을 건너뛰므로, jpg 시그니처만 있고 그림이 없는 파일은 여기서 거른다. EOI 없이 끝난 사진은 받는다.
        if (!hasPicture) {
            throw new MalformedImageException("jpg에 그림 데이터가 없다");
        }
        return out.toByteArray();
    }

    /** 뒤에 길이가 오는 마커인지. C0~CF(표와 그림 머리, C8은 예약), SOS·DQT·DNL·DRI(DA~DD), APP0~15, COM */
    private static boolean hasLength(int marker) {
        return (marker >= 0xC0 && marker <= 0xCF && marker != 0xC8)
                || (marker >= SOS && marker <= DRI)
                || (marker >= APP0 && marker <= APP15)
                || marker == COM;
    }

    /**
     * from부터 처음 나오는 마커(FF xx)의 위치. 그 앞의 채움 바이트(FF)나 구간 사이에 낀 값은 건너뛴다.
     * 일부 카메라와 편집 앱이 구간 뒤에 00을 더 붙이거나 구간 길이를 조금 짧게 적는다.
     *
     * @return 마커가 더 없으면 in.length
     */
    private static int nextMarker(byte[] in, int from) {
        for (int i = from; i + 1 < in.length; i++) {
            int next = in[i + 1] & 0xFF;
            if ((in[i] & 0xFF) == 0xFF && next != 0x00 && next != 0xFF) {
                return i;
            }
        }
        return in.length;
    }

    /** 압축된 픽셀 데이터가 끝나고 다음 마커가 시작하는 위치. 데이터 안의 FF는 뒤에 00이나 RST(D0~D7)가 온다. */
    private static int endOfScanData(byte[] in, int from) {
        int i = from;
        while (i + 1 < in.length) {
            if ((in[i] & 0xFF) == 0xFF) {
                int next = in[i + 1] & 0xFF;
                if (next == 0x00 || (next >= 0xD0 && next <= 0xD7)) {
                    i += 2;
                    continue;
                }
                if (next != 0xFF) {
                    return i;
                }
            }
            i++;
        }
        return in.length;
    }

    /**
     * EXIF(TIFF 구조) 안의 GPS 항목과 값을 모두 0으로 덮고 GPS 항목 수를 0으로 만든다. 위치가 바뀌지 않아 다른 항목은 그대로 읽힌다.
     *
     * @param segment APP1 구간 전체 (FF E1부터)
     * @param tiffStart segment 안에서 TIFF 헤더가 시작하는 위치
     * @return 고쳤거나 GPS가 없으면 true, 구조가 깨져서 고칠 수 없으면 false
     */
    private static boolean wipeGps(byte[] segment, int tiffStart) {
        try {
            Tiff tiff = new Tiff(segment, tiffStart);
            // GPS는 IFD0에서 가리킨다. 드물게 썸네일용 IFD1에 있는 경우도 지운다.
            int ifd0 = tiff.u32(4);
            int ifd1 = tiff.clearGpsPointedFrom(ifd0);
            if (ifd1 != 0) {
                tiff.clearGpsPointedFrom(ifd1);
            }
            return true;
        } catch (IndexOutOfBoundsException | IllegalArgumentException e) {
            return false;
        }
    }

    /** EXIF 안의 TIFF 구조를 읽고 쓴다. 범위를 벗어나면 IndexOutOfBoundsException */
    private static final class Tiff {
        private final byte[] data;
        private final int start;
        private final boolean bigEndian;

        Tiff(byte[] data, int start) {
            this.data = data;
            this.start = start;
            if (startsWith(data, start, data.length, new byte[] {'M', 'M', 0, 42})) {
                bigEndian = true;
            } else if (startsWith(data, start, data.length, new byte[] {'I', 'I', 42, 0})) {
                bigEndian = false;
            } else {
                throw new IllegalArgumentException("TIFF 헤더가 아니다");
            }
        }

        int u16(int offset) {
            check(offset, 2);
            return readU16(data, start + offset, bigEndian);
        }

        int u32(int offset) {
            check(offset, 4);
            long value = bigEndian
                    ? ((long) (data[start + offset] & 0xFF) << 24) | ((data[start + offset + 1] & 0xFF) << 16)
                    | ((data[start + offset + 2] & 0xFF) << 8) | (data[start + offset + 3] & 0xFF)
                    : ((long) (data[start + offset + 3] & 0xFF) << 24) | ((data[start + offset + 2] & 0xFF) << 16)
                    | ((data[start + offset + 1] & 0xFF) << 8) | (data[start + offset] & 0xFF);
            if (value > Integer.MAX_VALUE) {
                throw new IndexOutOfBoundsException("TIFF 위치가 너무 크다");
            }
            return (int) value;
        }

        /**
         * 이 IFD의 항목 중 GPS IFD를 가리키는 것이 있으면 그 GPS IFD를 비운다.
         *
         * @return 다음 IFD의 위치. 없으면 0
         */
        int clearGpsPointedFrom(int ifd) {
            int entries = u16(ifd);
            for (int i = 0; i < entries; i++) {
                int entry = ifd + 2 + i * 12;
                if (u16(entry) == GPS_IFD_TAG) {
                    clearIfd(u32(entry + 8));
                }
            }
            return u32(ifd + 2 + entries * 12);
        }

        /** IFD의 항목과 4바이트를 넘는 값을 0으로 덮고, 항목 수를 0으로 만든다. */
        void clearIfd(int ifd) {
            int entries = u16(ifd);
            check(ifd + 2, entries * 12L);
            for (int i = 0; i < entries; i++) {
                int entry = ifd + 2 + i * 12;
                long size = typeSize(u16(entry + 2)) * (long) u32(entry + 4);
                if (size > 4) {
                    int valueOffset = u32(entry + 8);
                    check(valueOffset, size);
                    zero(valueOffset, (int) size);
                }
            }
            zero(ifd, 2 + entries * 12);
        }

        private void zero(int offset, int length) {
            Arrays.fill(data, start + offset, start + offset + length, (byte) 0);
        }

        private void check(int offset, long length) {
            if (offset < 0 || length < 0 || start + (long) offset + length > data.length) {
                throw new IndexOutOfBoundsException("TIFF 범위를 벗어났다");
            }
        }

        private static int typeSize(int type) {
            return switch (type) {
                case 1, 2, 6, 7 -> 1;  // BYTE, ASCII, SBYTE, UNDEFINED
                case 3, 8 -> 2;        // SHORT, SSHORT
                case 4, 9, 11, 13 -> 4; // LONG, SLONG, FLOAT, IFD
                case 5, 10, 12 -> 8;   // RATIONAL, SRATIONAL, DOUBLE
                default -> throw new IllegalArgumentException("모르는 TIFF 형식: " + type);
            };
        }
    }

    // ---------- png ----------

    private static byte[] cleanPng(byte[] in) throws MalformedImageException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(in.length);
        out.write(in, 0, PNG_SIGNATURE_LENGTH);
        int pos = PNG_SIGNATURE_LENGTH;
        while (pos < in.length) {
            if (pos + 12 > in.length) {
                throw new MalformedImageException("png 조각 머리가 잘렸다");
            }
            long dataLength = ((long) (in[pos] & 0xFF) << 24) | ((in[pos + 1] & 0xFF) << 16)
                    | ((in[pos + 2] & 0xFF) << 8) | (in[pos + 3] & 0xFF);
            long chunkEnd = pos + 12 + dataLength; // 길이 4 + 종류 4 + 데이터 + CRC 4
            if (chunkEnd > in.length) {
                throw new MalformedImageException("png 조각 길이가 파일 밖을 가리킨다");
            }
            String chunkType = new String(in, pos + 4, 4, StandardCharsets.ISO_8859_1);
            if (!PNG_DROPPED_CHUNKS.contains(chunkType)) {
                out.write(in, pos, (int) (chunkEnd - pos));
            }
            pos = (int) chunkEnd;
            if (chunkType.equals("IEND")) {
                return out.toByteArray(); // IEND 뒤에 붙은 데이터는 버린다.
            }
        }
        throw new MalformedImageException("png에 IEND가 없다");
    }

    // ---------- 공통 ----------

    private static int readU16(byte[] data, int offset, boolean bigEndian) {
        int first = data[offset] & 0xFF;
        int second = data[offset + 1] & 0xFF;
        return bigEndian ? (first << 8) | second : (second << 8) | first;
    }

    private static boolean startsWith(byte[] data, int from, int limit, byte[] prefix) {
        return from >= 0 && from + prefix.length <= limit
                && Arrays.equals(data, from, from + prefix.length, prefix, 0, prefix.length);
    }
}
