package com.example.own.global.storage;

import java.util.Arrays;
import java.util.Optional;

/**
 * 받을 수 있는 사진 형식: jpg, png (contracts/api/00-common.md).
 * 파일 이름이나 Content-Type은 보내는 쪽이 마음대로 정할 수 있어서, 파일 앞부분의 시그니처 바이트로 판단한다.
 */
public enum ImageType {
    JPEG("jpg", "image/jpeg", new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF}),
    PNG("png", "image/png", new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'});

    private final String extension;
    private final String contentType;
    private final byte[] signature;

    ImageType(String extension, String contentType, byte[] signature) {
        this.extension = extension;
        this.contentType = contentType;
        this.signature = signature;
    }

    /** 파일 앞부분이 jpg·png 시그니처와 맞으면 그 형식 */
    public static Optional<ImageType> detect(byte[] content) {
        return Arrays.stream(values()).filter(type -> type.matches(content)).findFirst();
    }

    private boolean matches(byte[] content) {
        if (content.length < signature.length) {
            return false;
        }
        return Arrays.equals(content, 0, signature.length, signature, 0, signature.length);
    }

    public String extension() {
        return extension;
    }

    public String contentType() {
        return contentType;
    }
}
