package com.example.own.video.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.global.storage.TestImages;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.web.multipart.MultipartFile;

/** 사진 기준 (contracts/api/13-video-grade.md). */
class VideoFramesTest {

    @Test
    void 네_장부터_열두_장까지_받는다() {
        assertThat(FrameFiles.frames(4).images()).hasSize(4);
        assertThat(FrameFiles.frames(12).images()).hasSize(12);
        rejected(FrameFiles.files(3), ErrorCode.INVALID_FRAME_COUNT);
        rejected(FrameFiles.files(13), ErrorCode.INVALID_FRAME_COUNT);
        rejected(null, ErrorCode.INVALID_FRAME_COUNT);
    }

    @Test
    void 긴_변은_1024px까지다() {
        assertThat(VideoFrames.from(with(FrameFiles.image("jpg", 1024, 10))).images()).hasSize(4);
        assertThat(VideoFrames.from(with(FrameFiles.image("png", 10, 1024))).images()).hasSize(4);
        rejected(with(FrameFiles.image("jpg", 1025, 10)), ErrorCode.INVALID_REQUEST);
        rejected(with(FrameFiles.image("png", 10, 1025)), ErrorCode.INVALID_REQUEST);
    }

    @Test
    void 한_장은_1MB까지다() {
        int max = 1024 * 1024;
        assertThat(VideoFrames.from(with(TestImages.png(max))).images()).hasSize(4);
        rejected(with(TestImages.png(max + 1)), ErrorCode.FILE_TOO_LARGE);
    }

    @Test
    void 영상이나_깨진_사진은_크기와_상관없이_받지_않는다() {
        byte[] mp4 = new byte[2 * 1024 * 1024];
        System.arraycopy("\0\0\0\u0018ftypmp42".getBytes(StandardCharsets.ISO_8859_1), 0, mp4, 0, 12);
        rejected(with(mp4), ErrorCode.UNSUPPORTED_FILE_TYPE);
        rejected(List.of(FrameFiles.file(mp4)), ErrorCode.UNSUPPORTED_FILE_TYPE);
        rejected(with(TestImages.gif(100)), ErrorCode.UNSUPPORTED_FILE_TYPE);
        // 앞부분만 jpg이고 크기 정보가 없다
        rejected(with(TestImages.jpeg(100)), ErrorCode.UNSUPPORTED_FILE_TYPE);
        rejected(with(new byte[0]), ErrorCode.INVALID_REQUEST);
    }

    @Test
    void 지우면_사진_내용이_남지_않는다() {
        VideoFrames frames = FrameFiles.frames(4);
        List<byte[]> contents = frames.images().stream().map(image -> image.content()).toList();

        frames.wipe();

        assertThat(contents).allSatisfy(content -> assertThat(content).containsOnly(0));
        assertThat(frames.images()).isEmpty();
    }

    private static List<MultipartFile> with(byte[] last) {
        List<MultipartFile> files = FrameFiles.files(3);
        files.add(FrameFiles.file(last));
        return files;
    }

    private static void rejected(List<MultipartFile> files, ErrorCode code) {
        assertThatThrownBy(() -> VideoFrames.from(files)).isInstanceOfSatisfying(BusinessException.class,
                e -> assertThat(e.errorCode()).isEqualTo(code));
    }
}
