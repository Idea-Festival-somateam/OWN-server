package com.example.own.video.service;

import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.global.storage.ImageType;
import com.example.own.global.storage.UploadedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.springframework.util.unit.DataSize;
import org.springframework.web.multipart.MultipartFile;

/**
 * 영상에서 뽑은 사진. 메모리에 두고 분석이 끝나면 {@link #wipe}로 지운다 (PRD v2 BR-101).
 * 기준은 영상으로 시험하면서 바뀔 수 있다. 앱은 GET /v1/ai/video-motions로 받는다 (BR-96).
 */
public final class VideoFrames {

    public static final int MIN_COUNT = 4;
    public static final int MAX_COUNT = 12;
    /** 긴 변 (px) */
    public static final int MAX_LONG_SIDE = 1024;
    public static final DataSize MAX_SIZE = DataSize.ofMegabytes(1);

    private final List<UploadedImage> images;

    private VideoFrames(List<UploadedImage> images) {
        this.images = images;
    }

    /**
     * @param files 영상에 나온 순서
     * @throws BusinessException INVALID_FRAME_COUNT: 수가 범위 밖, UNSUPPORTED_FILE_TYPE: jpg·png가 아님,
     *                           FILE_TOO_LARGE: 1MB 초과, INVALID_REQUEST: 빈 파일이거나 긴 변이 1024px 초과
     */
    static VideoFrames from(List<MultipartFile> files) {
        requireCount(files);
        List<UploadedImage> images = new ArrayList<>();
        VideoFrames frames = new VideoFrames(images);
        try {
            for (MultipartFile file : files) {
                // 형식을 크기보다 먼저 본다. 1MB가 넘는 영상 파일도 UNSUPPORTED_FILE_TYPE이다
                UploadedImage image = UploadedImage.from(file);
                images.add(image);
                if (file.getSize() > MAX_SIZE.toBytes()) {
                    throw new BusinessException(ErrorCode.FILE_TOO_LARGE);
                }
                if (longSide(image) > MAX_LONG_SIDE) {
                    throw new BusinessException(ErrorCode.INVALID_REQUEST);
                }
            }
            return frames;
        } catch (RuntimeException e) {
            frames.wipe();
            throw e;
        }
    }

    /** 사진을 메모리에 옮기지 않고 수만 본다. */
    static void requireCount(List<MultipartFile> files) {
        if (files == null || files.size() < MIN_COUNT || files.size() > MAX_COUNT) {
            // 사진 대신 영상 파일 하나를 보낸 것이면 수가 아니라 형식이 틀렸다고 알려 준다
            boolean notImage = files != null && files.stream().anyMatch(file -> !file.isEmpty() && !isImage(file));
            throw new BusinessException(notImage ? ErrorCode.UNSUPPORTED_FILE_TYPE : ErrorCode.INVALID_FRAME_COUNT);
        }
    }

    private static boolean isImage(MultipartFile file) {
        try (InputStream input = file.getInputStream()) {
            return ImageType.detect(input.readNBytes(16)).isPresent();
        } catch (IOException e) {
            throw new UncheckedIOException("업로드한 파일을 읽지 못했다", e);
        }
    }

    /** 사진 머리만 읽는다. ImageIO가 임시 파일을 만들지 않게 메모리 스트림을 직접 준다. */
    private static int longSide(UploadedImage image) {
        Iterator<ImageReader> readers = ImageIO.getImageReadersByFormatName(
                image.type() == ImageType.PNG ? "png" : "jpeg");
        ImageReader reader = readers.next();
        try (ImageInputStream input = new MemoryCacheImageInputStream(new ByteArrayInputStream(image.content()))) {
            reader.setInput(input, true, true);
            return Math.max(reader.getWidth(0), reader.getHeight(0));
        } catch (IOException | RuntimeException e) {
            // 앞부분만 jpg·png이고 크기를 읽을 수 없는 파일
            throw new BusinessException(ErrorCode.UNSUPPORTED_FILE_TYPE);
        } finally {
            reader.dispose();
        }
    }

    List<UploadedImage> images() {
        return images;
    }

    /** 들고 있는 사진을 0으로 덮고 놓아준다. 업로드 원본은 요청이 끝날 때 Spring이 지운다. 여러 번 불러도 된다. */
    void wipe() {
        images.forEach(image -> Arrays.fill(image.content(), (byte) 0));
        images.clear();
    }

    @Override
    public String toString() {
        return "VideoFrames[" + images.size() + "]";
    }
}
