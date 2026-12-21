package com.example.own.global.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

/** 사진 검사: jpg·png만, 5MB 이하 (contracts/api/00-common.md). */
class UploadedImageTest {

    static final int FIVE_MB = 5 * 1024 * 1024;

    @Test
    void jpg와_png는_내용으로_형식을_알아낸다() {
        assertThat(UploadedImage.from(file("a.jpg", "image/jpeg", TestImages.jpeg(100))).type())
                .isEqualTo(ImageType.JPEG);
        assertThat(UploadedImage.from(file("a.png", "image/png", TestImages.png(100))).type())
                .isEqualTo(ImageType.PNG);
    }

    @Test
    void 파일_이름이나_Content_Type이_달라도_내용이_png면_png다() {
        UploadedImage image = UploadedImage.from(file("photo.jpg", "image/jpeg", TestImages.png(100)));

        assertThat(image.type()).isEqualTo(ImageType.PNG);
        assertThat(image.type().extension()).isEqualTo("png");
        assertThat(image.type().contentType()).isEqualTo("image/png");
    }

    @Test
    void 이름만_jpg인_다른_파일은_UNSUPPORTED_FILE_TYPE() {
        byte[] text = "그냥 글자입니다".getBytes(StandardCharsets.UTF_8);

        expectError(file("photo.jpg", "image/jpeg", text), ErrorCode.UNSUPPORTED_FILE_TYPE);
    }

    @Test
    void gif는_UNSUPPORTED_FILE_TYPE() {
        expectError(file("a.gif", "image/gif", TestImages.gif(100)), ErrorCode.UNSUPPORTED_FILE_TYPE);
    }

    @Test
    void 시그니처보다_짧은_파일은_UNSUPPORTED_FILE_TYPE() {
        expectError(file("a.png", "image/png", new byte[] {(byte) 0x89, 'P'}), ErrorCode.UNSUPPORTED_FILE_TYPE);
    }

    @Test
    void 정확히_5MB까지는_된다() {
        assertThat(UploadedImage.from(file("a.jpg", "image/jpeg", TestImages.jpeg(FIVE_MB))).content())
                .hasSize(FIVE_MB);
    }

    @Test
    void 사진이_5MB를_1바이트라도_넘으면_FILE_TOO_LARGE() {
        expectError(file("a.jpg", "image/jpeg", TestImages.jpeg(FIVE_MB + 1)), ErrorCode.FILE_TOO_LARGE);
    }

    @Test
    void 파일이_없거나_비었으면_INVALID_REQUEST() {
        expectError(null, ErrorCode.INVALID_REQUEST);
        expectError(file("a.jpg", "image/jpeg", new byte[0]), ErrorCode.INVALID_REQUEST);
    }

    @Test
    void 받은_사진에서_촬영_위치를_지운다() throws Exception {
        byte[] withGps = ImageMetadataCleanerTest.insertAfterSoi(ImageMetadataCleanerTest.realJpeg(),
                ImageMetadataCleanerTest.app1(ImageMetadataCleanerTest.exifWithGps(java.nio.ByteOrder.BIG_ENDIAN)));

        UploadedImage image = UploadedImage.from(file("me.jpg", "image/jpeg", withGps));

        assertThat(ImageMetadataCleanerTest.indexOf(image.content(),
                ImageMetadataCleanerTest.latitudeBytes(java.nio.ByteOrder.BIG_ENDIAN))).isEqualTo(-1);
    }

    @Test
    void 앞부분만_jpg이고_구조가_깨졌으면_UNSUPPORTED_FILE_TYPE() {
        byte[] broken = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x20, 0x20, 0x20, 0x20};

        expectError(file("a.jpg", "image/jpeg", broken), ErrorCode.UNSUPPORTED_FILE_TYPE);
    }

    private static MockMultipartFile file(String name, String contentType, byte[] content) {
        return new MockMultipartFile("file", name, contentType, content);
    }

    private static void expectError(MockMultipartFile file, ErrorCode expected) {
        assertThatThrownBy(() -> UploadedImage.from(file))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).errorCode())
                .isEqualTo(expected);
    }
}
