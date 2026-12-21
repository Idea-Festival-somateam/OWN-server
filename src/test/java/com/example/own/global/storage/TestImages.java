package com.example.own.global.storage;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.zip.CRC32;

/**
 * 테스트용 사진 바이트. jpg·png의 구조(마커, 조각)는 맞지만 픽셀은 채움 값이라 실제로 그려지지는 않는다.
 * 크기를 정확히 맞출 수 있어서 5MB 경계 테스트에 쓴다.
 */
public final class TestImages {

    private static final byte FILL = 0x20;

    private TestImages() {
    }

    /** SOI, SOS(머리 6바이트), 채움, EOI. 최소 14바이트 */
    public static byte[] jpeg(int size) {
        if (size < 14) {
            throw new IllegalArgumentException("jpeg는 14바이트 이상");
        }
        byte[] content = new byte[size];
        Arrays.fill(content, FILL);
        byte[] head = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xDA, 0x00, 0x08, 0x01, 0x01, 0x00, 0x00, 0x3F, 0x00};
        System.arraycopy(head, 0, content, 0, head.length);
        content[size - 2] = (byte) 0xFF;
        content[size - 1] = (byte) 0xD9;
        return content;
    }

    /** 시그니처, IHDR, 채움 IDAT, IEND. 최소 57바이트 */
    public static byte[] png(int size) {
        int idatLength = size - 8 - 25 - 12 - 12;
        if (idatLength < 0) {
            throw new IllegalArgumentException("png는 57바이트 이상");
        }
        byte[] idat = new byte[idatLength];
        Arrays.fill(idat, FILL);
        ByteArrayOutputStream out = new ByteArrayOutputStream(size);
        out.writeBytes(new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'});
        out.writeBytes(pngChunk("IHDR", new byte[] {0, 0, 0, 1, 0, 0, 0, 1, 8, 2, 0, 0, 0}));
        out.writeBytes(pngChunk("IDAT", idat));
        out.writeBytes(pngChunk("IEND", new byte[0]));
        return out.toByteArray();
    }

    /** GIF89a: 형식은 사진이지만 받지 않는 종류 */
    public static byte[] gif(int size) {
        byte[] content = new byte[size];
        Arrays.fill(content, FILL);
        byte[] head = "GIF89a".getBytes(StandardCharsets.ISO_8859_1);
        System.arraycopy(head, 0, content, 0, head.length);
        return content;
    }

    /** png 조각 하나: 길이, 종류, 데이터, CRC */
    public static byte[] pngChunk(String type, byte[] data) {
        byte[] typeBytes = type.getBytes(StandardCharsets.ISO_8859_1);
        CRC32 crc = new CRC32();
        crc.update(typeBytes);
        crc.update(data);
        ByteArrayOutputStream out = new ByteArrayOutputStream(12 + data.length);
        writeInt(out, data.length);
        out.writeBytes(typeBytes);
        out.writeBytes(data);
        writeInt(out, (int) crc.getValue());
        return out.toByteArray();
    }

    private static void writeInt(ByteArrayOutputStream out, int value) {
        out.write(value >>> 24);
        out.write(value >>> 16);
        out.write(value >>> 8);
        out.write(value);
    }
}
