package com.example.own.video.service;

import com.example.own.global.storage.TestImages;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

/** 테스트에 쓰는 사진 파일 */
final class FrameFiles {

    private FrameFiles() {
    }

    /** 크기를 읽을 수 있는 진짜 사진 */
    static byte[] image(String format, int width, int height) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), format, out);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }

    static MockMultipartFile file(byte[] content) {
        return new MockMultipartFile("frames", "frame", "application/octet-stream", content);
    }

    static List<MultipartFile> files(int count) {
        List<MultipartFile> files = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            files.add(file(i % 2 == 0 ? image("jpg", 64, 32) : TestImages.png(200)));
        }
        return files;
    }

    static VideoFrames frames(int count) {
        return VideoFrames.from(files(count));
    }
}
